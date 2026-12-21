package com.musicverse.shared.domain.player.engine

import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.player.EngineEvent
import com.musicverse.shared.domain.player.MachineState
import com.musicverse.shared.domain.player.PlaybackCoordinator
import com.musicverse.shared.domain.player.PlaybackEffect
import com.musicverse.shared.domain.player.PlaybackEffectRunner
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.player.PlayerEvent
import com.musicverse.shared.domain.player.RepeatMode
import com.musicverse.shared.domain.player.ResolverEvent
import com.musicverse.shared.domain.player.TimerFired
import com.musicverse.shared.domain.player.TimerKind
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.domain.player.isValidIndex
import com.musicverse.shared.domain.player.nextIndex
import com.musicverse.shared.domain.player.toPrefs
import com.musicverse.shared.domain.repository.PlayerSessionRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.playerui.fadeLengthS
import com.musicverse.shared.playerui.shouldStartSwitch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.musicverse.shared.playerui.CROSSFADE_MIN_REMAINING_S
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Pelaksana efek nyata (Fase 12, irisan 12.2). Menerjemahkan [PlaybackEffect] menjadi panggilan ke
 * [PlaybackEngine], [AudioSourceResolver], timer coroutine, [PlayerSessionRepository], dan [RecentPlayRecorder].
 *
 * Threading (D12-5): [scope] harus berjalan di dispatcher yang SAMA dengan pemanggil `PlaybackCoordinator.dispatch`
 * (`Dispatchers.Main.immediate` di produksi). Pekerjaan I/O dilakukan oleh repository sendiri (`suspend`).
 *
 * Konstruksi: runner dibuat dulu (coordinator butuh runner), lalu [bind] dipanggil dengan coordinator yang
 * memakainya; [bind] juga memasang [PlaybackEngine.sink] ke `dispatch`. Panggil [start] untuk menyalakan
 * penyimpanan posisi berkala dan [close] saat selesai.
 */
class CoroutinePlaybackEffectRunner(
    private val scope: CoroutineScope,
    private val engine: PlaybackEngine,
    private val resolver: AudioSourceResolver,
    private val sessions: PlayerSessionRepository,
    private val recorder: RecentPlayRecorder,
    private val clock: Clock,
    /** False bila perangkat tidak bisa crossfade (`crossfadeSupported`): pergantian lagu = stop + load biasa. */
    private val crossfadeAllowed: () -> Boolean = { true },
    /** Crossfade 0 tetap tumpang-tindih singkat bila lagu berikutnya sudah siap (`GAPLESS_FADE_S`, perilaku legacy). */
    private val gaplessOverlap: Boolean = true,
) : PlaybackEffectRunner {
    private var dispatchFn: ((PlayerEvent) -> Unit)? = null
    private var stateFn: (() -> MachineState)? = null

    private val timers = mutableMapOf<TimerKind, Job>()
    private var resolveJob: Job? = null
    private var tickerJob: Job? = null

    /** Penyimpanan diserialisasi (FIFO) supaya urutan tulis = urutan efek. */
    private val storeLock = Mutex()

    private class Cached(
        val audio: ResolvedAudio,
        val atMs: Long,
    )

    /** Audio lagu yang sedang termuat (id lagu, audio) dan riwayat lagu yang ditinggalkan (cache Previous). */
    private var loaded: Pair<String, ResolvedAudio>? = null
    private val history = LinkedHashMap<String, Cached>()

    /** Lagu berikutnya yang sudah di-resolve dan diserahkan ke pemain kedua mesin ([PlaybackEffect.Preload]). */
    private class Preloaded(
        val trackId: String,
        val audio: ResolvedAudio,
        val atMs: Long,
    )

    private var preloaded: Preloaded? = null
    private var preloadJob: Job? = null
    private var preloadingTrackId: String? = null

    /** `playId` yang peralihannya sudah dipicu: satu lagu memicu crossfade paling banyak sekali. */
    private var switchedPlayId: Long = -1

    fun bind(coordinator: PlaybackCoordinator) {
        dispatchFn = coordinator::dispatch
        stateFn = { coordinator.state }
        engine.sink =
            EngineEventSink { event ->
                coordinator.dispatch(event)
                if (event is EngineEvent.Time) maybeStartSwitch(event)
            }
    }

    /** Mulai menyimpan posisi tiap [POSITION_SAVE_MS] selama `Playing`. */
    fun start() {
        if (tickerJob != null) return
        tickerJob =
            scope.launch {
                while (true) {
                    delay(POSITION_SAVE_MS)
                    val s = stateFn?.invoke() ?: continue
                    if (s.status == PlaybackStatus.Playing && s.engineLoaded) savePosition(s)
                }
            }
    }

    fun close() {
        tickerJob?.cancel()
        tickerJob = null
        resolveJob?.cancel()
        resolveJob = null
        dropPreload()
        timers.values.forEach { it.cancel() }
        timers.clear()
    }

    override fun run(
        effect: PlaybackEffect,
        state: MachineState,
    ) {
        when (effect) {
            is PlaybackEffect.Resolve -> resolve(effect, state)
            is PlaybackEffect.Load -> {
                remember(state, effect.audio)
                engine.load(effect.loadId, effect.audio, effect.startAtSeconds, effect.autoplay, cacheKeyFor(state, effect.audio))
                // Persiapan sudah dipakai (atau dibuang) mesin oleh `load`; jangan dipakai dua kali.
                preloaded = null
            }
            PlaybackEffect.EnginePlay -> engine.play()
            PlaybackEffect.EnginePause -> engine.pause()
            PlaybackEffect.EngineStop -> engine.stop()
            is PlaybackEffect.EngineSeek -> engine.seekTo(effect.seconds)
            is PlaybackEffect.StartTimer -> startTimer(effect)
            is PlaybackEffect.CancelTimer -> timers.remove(effect.kind)?.cancel()
            is PlaybackEffect.Preload -> preload(effect.track)
            is PlaybackEffect.RecordRecentPlay -> {
                val track = effect.track
                scope.launch { guarded { recorder.record(track) } }
            }
            PlaybackEffect.PersistSession -> persist(state)
            PlaybackEffect.ClearSession -> {
                dropPreload()
                loaded = null
                history.clear()
                scope.launch { storeLock.withLock { guarded { sessions.clear() } } }
            }
        }
    }

    /** Kunci cache disk = lagu + sumber (legacy `cacheKey`); null bila lagu tidak diketahui. */
    private fun cacheKeyFor(
        s: MachineState,
        audio: ResolvedAudio,
    ): String? = s.playback.currentTrack?.let { cacheKeyOf(it, audio) }

    private fun cacheKeyOf(
        track: Track,
        audio: ResolvedAudio,
    ): String =
        // Format + bitrate ikut kunci: lagu yang sama bisa di-resolve ke format/bitrate lain (klien berbeda). Tanpa ini
        // data cache setengah jadi dari format lama dicampur dengan sisa dari stream baru = berkas rusak: lagu berhenti
        // di tengah dan tidak bisa diputar lagi sampai cache lagu itu dibuang.
        "${track.id.value}|${audio.source?.value.orEmpty()}|${audio.handoff?.videoId.orEmpty()}|${songOf(track)}" +
            "|${audio.formatMime.orEmpty()}|${audio.bitrate}"

    /** Pembeda lagu selain id: data lama bisa punya id sama (`0-track`) untuk lagu yang berbeda. */
    private fun songOf(track: Track): String = "${track.title}|${track.artistText}".lowercase()

    private fun keyOf(track: Track): String = "${track.id.value}|${songOf(track)}"

    // ---------------------------------------------------------------- preload + crossfade

    /**
     * Resolve lagu berikutnya lebih awal dan serahkan ke pemain kedua mesin. Dua gunanya: (1) `resolve` berikutnya
     * untuk lagu itu langsung terjawab (tanpa jaringan), (2) mesin bisa memulai lagu itu tanpa buffering dan
     * menumpuknya dengan akhir lagu aktif. Gagal = diam-diam tanpa persiapan; pergantian lagu biasa tetap jalan.
     */
    private fun preload(track: Track) {
        if (!engine.supportsCrossfade || !crossfadeAllowed()) return
        val id = keyOf(track)
        if (preloaded?.trackId == id || preloadingTrackId == id) return
        dropPreload()
        preloadingTrackId = id
        preloadJob =
            scope.launch {
                val audio =
                    try {
                        (resolver.resolve(track, emptySet()) as? AudioResolution.Resolved)?.audio
                    } catch (c: CancellationException) {
                        throw c
                    } catch (ignored: Exception) {
                        null
                    }
                if (preloadingTrackId != id) return@launch
                preloadingTrackId = null
                if (audio != null) {
                    preloaded = Preloaded(id, audio, clock.nowMs())
                    engine.preloadNext(audio, cacheKeyOf(track, audio))
                }
            }
    }

    /**
     * Skip mulus: siapkan [track] di pemain kedua lebih dulu, baru jalankan [then]. `true` = siap; gagal atau lewat
     * [timeoutMs] = `false`, pemanggil tetap berpindah dengan cara biasa.
     */
    suspend fun prepareFor(track: Track, timeoutMs: Long): Boolean {
        preload(track)
        val job = preloadJob
        withTimeoutOrNull(timeoutMs) { job?.join() }
        return preloaded?.trackId == keyOf(track)
    }

    /** `true` bila [track] sudah di-resolve dan diserahkan ke pemain kedua (dan belum basi): bisa dimulai tanpa menunggu. */
    fun isPrepared(track: Track): Boolean {
        val p = preloaded ?: return false
        return p.trackId == keyOf(track) && clock.nowMs() - p.atMs <= PRELOAD_TTL_MS
    }

    private fun dropPreload() {
        preloadJob?.cancel()
        preloadJob = null
        preloadingTrackId = null
        preloaded = null
    }

    /** Ambil dan HAPUS persiapan untuk [trackId] bila masih berlaku. Persiapan untuk lagu lain dibiarkan. */
    private fun takePreloaded(trackId: String): ResolvedAudio? {
        val p = preloaded ?: return null
        if (p.trackId != trackId) return null
        preloaded = null
        return if (clock.nowMs() - p.atMs <= PRELOAD_TTL_MS) p.audio else null
    }

    /**
     * Dipanggil sesudah tiap [EngineEvent.Time] diteruskan ke coordinator. Bila lagu aktif masuk jendela peralihan
     * dan lagu berikutnya yang SAMA dengan pilihan state machine sudah siap, minta mesin memudarkan lagu lama, lalu
     * kirim `Next` (alur biasa: resolve terjawab dari persiapan, `Load`, mesin memakai pemain kedua).
     *
     * Tidak dipicu bila akhir lagu bukan sekadar "lanjut ke berikutnya": berhenti setelah lagu ini, ulang satu lagu,
     * ulang sekali, atau ujung antrean.
     */
    private fun maybeStartSwitch(e: EngineEvent.Time) {
        if (!engine.supportsCrossfade || !crossfadeAllowed()) return
        val ready = preloaded ?: return
        if (e.loadId != engine.activeLoadId) return
        val s = stateFn?.invoke() ?: return
        if (s.status != PlaybackStatus.Playing || !s.engineLoaded) return
        if (s.stopAfterTrack || s.repeat == RepeatMode.One) return
        if (s.repeat == RepeatMode.Once && !s.repeatingOnce) return
        if (switchedPlayId == s.playId) return
        val duration = e.durationSeconds ?: return
        val p = s.playback
        val next = nextIndex(p.queue.size, p.currentIndex, p.shuffleOrder) ?: return
        if (keyOf(p.queue[next]) != ready.trackId) return
        val setting = if (s.crossfadeSeconds > 0) s.crossfadeSeconds else if (gaplessOverlap) 0 else return
        val remaining = duration - e.positionSeconds
        // Crossfade menyala + lagu sudah dianalisis: titik mulai dan panjang mengikuti akhir lagu.
        val plan = if (s.crossfadeSeconds > 0) engine.autoPlan() else null
        val length =
            if (plan != null) {
                if (remaining > duration - plan.startS || remaining <= CROSSFADE_MIN_REMAINING_S) return
                minOf(plan.lengthS, remaining)
            } else {
                if (!shouldStartSwitch(remaining, setting, duration)) return
                fadeLengthS(setting, duration)
            }
        switchedPlayId = s.playId
        engine.armCrossfade((length * 1000.0).toLong())
        plan?.let { engine.armCurve(it.curve) }
        dispatchFn?.invoke(UserAction.Next)
    }

    // ---------------------------------------------------------------- timer

    private fun startTimer(e: PlaybackEffect.StartTimer) {
        timers[e.kind]?.cancel()
        timers[e.kind] =
            scope.launch {
                delay(e.delayMs)
                dispatchFn?.invoke(TimerFired(e.kind, e.token))
            }
    }

    // ---------------------------------------------------------------- resolver + cache Previous

    private fun resolve(
        e: PlaybackEffect.Resolve,
        s: MachineState,
    ) {
        resolveJob?.cancel()
        resolveJob = null
        // Cache hanya untuk permintaan BARU. Coba ulang (resolve gagal, muat ulang stream, sumber ditolak) wajib
        // meminta tautan baru: memakai cache = URL kedaluwarsa yang sama (T3, D12-6).
        val fresh =
            s.resolveFailures == 0 &&
                s.linkRetries == 0 &&
                s.trackRetries == 0 &&
                s.mismatchRetries == 0 &&
                e.avoid.isEmpty()
        if (fresh) {
            val ahead = takePreloaded(keyOf(e.track))
            if (ahead != null) {
                dispatchFn?.invoke(ResolverEvent.Resolved(e.requestId, ahead))
                return
            }
            val hit = takeFromHistory(keyOf(e.track))
            if (hit != null) {
                dispatchFn?.invoke(ResolverEvent.Resolved(e.requestId, hit))
                return
            }
        }
        // Persiapan lagu LAIN yang masih berjalan (mis. lagu berikutnya) tidak lagi berguna dan berebut jaringan/CPU
        // dengan permintaan ini: batalkan.
        val inFlight = preloadingTrackId
        if (inFlight != null && inFlight != keyOf(e.track)) dropPreload()
        resolveJob =
            scope.launch {
                val event =
                    try {
                        when (val r = resolver.resolve(e.track, e.avoid)) {
                            is AudioResolution.Resolved -> ResolverEvent.Resolved(e.requestId, r.audio)
                            is AudioResolution.Rejected -> ResolverEvent.Rejected(e.requestId, r.source, r.code)
                            is AudioResolution.Failed -> ResolverEvent.Failed(e.requestId, r.code)
                        }
                    } catch (c: CancellationException) {
                        throw c
                    } catch (ignored: Exception) {
                        ResolverEvent.Failed(e.requestId, PlayerErrorCode.ResolveFailed)
                    }
                dispatchFn?.invoke(event)
            }
    }

    private fun remember(
        s: MachineState,
        audio: ResolvedAudio,
    ) {
        val id = s.playback.currentTrack?.let { keyOf(it) } ?: return
        val prev = loaded
        if (prev != null && prev.first != id) {
            history.remove(prev.first)
            history[prev.first] = Cached(prev.second, clock.nowMs())
            while (history.size > HISTORY_MAX) history.remove(history.keys.first())
        }
        loaded = id to audio
    }

    /** Ambil dan HAPUS entri yang masih berlaku; entri kedaluwarsa dibuang. */
    private fun takeFromHistory(trackId: String): ResolvedAudio? {
        val c = history.remove(trackId) ?: return null
        return if (clock.nowMs() - c.atMs <= PREVIOUS_CACHE_MS) c.audio else null
    }

    // ---------------------------------------------------------------- penyimpanan

    private fun persist(s: MachineState) {
        val pb = s.playback
        val prefs = s.toPrefs()
        val queue = pb.queue
        val index = pb.currentIndex
        val order = pb.shuffleOrder
        val trackId = pb.currentTrack?.id?.value
        val pos = positionToSave(s)
        scope.launch {
            storeLock.withLock {
                guarded { sessions.setPrefs(prefs) }
                if (index != null && queue.isNotEmpty() && isValidIndex(queue.size, index)) {
                    guarded { sessions.save(queue, index, order) }
                    if (trackId != null) guarded { sessions.savePosition(trackId, pos) }
                }
            }
        }
    }

    private fun savePosition(s: MachineState) {
        val trackId = s.playback.currentTrack?.id?.value ?: return
        val pos = positionToSave(s)
        scope.launch { storeLock.withLock { guarded { sessions.savePosition(trackId, pos) } } }
    }

    /** Mesin memegang audio: posisi hidup; selain itu (sesi dipulihkan / baru dimuat) posisi mulai berikutnya. */
    private fun positionToSave(s: MachineState): Double = if (s.engineLoaded) s.positionSeconds else s.startAtSeconds

    /** Kegagalan simpan/catat tidak boleh menjatuhkan pemutaran; pembatalan tetap merambat. */
    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (c: CancellationException) {
            throw c
        } catch (ignored: Exception) {
            // Tidak ada logger di tahap ini; `PlaybackHost` (12.5) menambah log yang diredaksi.
        }
    }

    companion object {
        /** Simpan posisi tiap 5 dtk (Fase 11; legacy ~10 dtk). */
        const val POSITION_SAVE_MS: Long = 5_000L

        /** Cache audio lagu yang ditinggalkan untuk Previous: 20 menit (legacy native) **[I]**. */
        const val PREVIOUS_CACHE_MS: Long = 20 * 60_000L

        const val HISTORY_MAX: Int = 20

        /** Tautan yang di-resolve lebih awal dianggap basi setelah 5 menit (jauh di atas jendela preload 20 dtk). */
        const val PRELOAD_TTL_MS: Long = 5 * 60_000L
    }
}
