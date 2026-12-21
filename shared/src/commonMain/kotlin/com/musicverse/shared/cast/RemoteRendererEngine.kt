package com.musicverse.shared.cast

import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.player.EngineEvent
import com.musicverse.shared.domain.player.engine.EngineEventSink
import com.musicverse.shared.domain.player.engine.PlaybackEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * URL yang bisa dibuka pemutar LAIN di jaringan: http(s) yang bukan loopback. `handoff.directUrl` (URL asli sumber)
 * diutamakan seperti di mesin lokal; `streamUrl` bisa berupa alamat proxy 127.0.0.1 atau berkas lokal, yang tak
 * terjangkau dari luar ponsel. Null = lagu ini tak bisa dikirim.
 */
fun castableUrl(audio: ResolvedAudio): String? {
    val url = audio.handoff?.directUrl?.takeIf { it.isNotBlank() } ?: audio.streamUrl
    val parsed = UpnpUrls.parse(url) ?: return null
    return if (UpnpUrls.isLoopback(parsed.host)) null else url
}

/**
 * [PlaybackEngine] yang memutar di pemutar UPnP/DLNA (TV, speaker) lewat AVTransport. Pemutar mengambil audio
 * SENDIRI dari URL sumber; ponsel hanya mengirim perintah dan menanyakan posisi tiap [pollMs]. Aturan kontrak
 * mesin (loadId, jeda sendiri tidak dilaporkan, satu thread) sama dengan Media3: [scope] harus berdispatcher utama.
 *
 * Batasan: ducking/volume dan kecepatan tidak diteruskan; lompat posisi awal memakai Play-Seek-(Pause) karena
 * banyak pemutar hanya menerima Seek setelah mulai; status dibaca dengan polling jadi tertunda sampai [pollMs].
 */
class RemoteRendererEngine(
    private val scope: CoroutineScope,
    private val http: UpnpHttp,
    private val nowMs: () -> Long,
    private val metaProvider: () -> UpnpTrackMeta? = { null },
    private val pollMs: Long = POLL_MS,
    /**
     * Perantara LAN: ([audio], host perangkat) -> URL http yang dilayani ponsel sendiri, atau null. Dicoba lebih dulu;
     * pemutar DLNA biasanya tak bisa membuka https googlevideo / URL yang menuntut User-Agent tertentu.
     */
    private val relayUrl: (ResolvedAudio, String) -> String? = { _, _ -> null },
) : PlaybackEngine {
    override var sink: EngineEventSink? = null

    override var activeLoadId: Long? = null
        private set

    override val audioSessionId: Int? get() = null

    private var renderer: UpnpRenderer? = null
    private var job: Job? = null
    private var generation = 0L
    private var lastUrl: String? = null

    private var posSeconds = 0.0
    private var posAt = 0L
    private var durSeconds: Double? = null
    private var playing = false
    private var expectPause = false

    /** Pilih pemutar tujuan; null = tak ada. Tidak menyentuh pemutaran yang sedang jalan (pemanggil yang menghentikan). */
    fun setDevice(device: RendererDevice?) {
        renderer = device?.let { UpnpRenderer(it, http) }
    }

    /** Posisi terkini untuk UI/ganti mesin: posisi terakhir dari pemutar ditambah waktu berjalan bila sedang memutar. */
    fun livePositionSeconds(): Double? {
        if (activeLoadId == null) return null
        val drift = if (playing && !expectPause) (nowMs() - posAt) / 1000.0 else 0.0
        val p = posSeconds + drift
        return durSeconds?.let { minOf(p, it) } ?: p
    }

    override fun load(
        loadId: Long,
        audio: ResolvedAudio,
        startAtSeconds: Double,
        autoplay: Boolean,
        cacheKey: String?,
    ) {
        cancelJob()
        activeLoadId = loadId
        val gen = ++generation
        resetClock(startAtSeconds)
        val r = renderer
        val deviceHost = r?.device?.location?.let { UpnpUrls.parse(it)?.host }
        val url = (if (deviceHost != null) relayUrl(audio, deviceHost) else null) ?: castableUrl(audio)
        if (r == null || url == null) {
            job = scope.launch { fail(gen, PlayerErrorCode.Unsupported) }
            return
        }
        lastUrl = url
        start(gen, r, url, startAtSeconds, autoplay)
    }

    override fun play() {
        val r = renderer ?: return
        if (activeLoadId == null) return
        expectPause = false
        if (job?.isActive != true) {
            // Lagu sudah selesai atau gagal: mulai lagi dari awal dengan muatan yang sama.
            val url = lastUrl ?: return
            val gen = ++generation
            resetClock(0.0)
            start(gen, r, url, 0.0, true)
            return
        }
        scope.launch { r.play() }
    }

    override fun pause() {
        val r = renderer ?: return
        if (activeLoadId == null) return
        posSeconds = livePositionSeconds() ?: posSeconds
        posAt = nowMs()
        if (playing) expectPause = true
        scope.launch { r.pause() }
    }

    override fun seekTo(seconds: Double) {
        val r = renderer ?: return
        if (activeLoadId == null) return
        val target = if (seconds < 0.0 || seconds.isNaN()) 0.0 else seconds
        posSeconds = target
        posAt = nowMs()
        val gen = generation
        scope.launch {
            r.seek(target)
            emitTime(gen)
        }
    }

    override fun stop() {
        val r = renderer
        val had = activeLoadId != null
        cancelJob()
        generation++
        activeLoadId = null
        playing = false
        expectPause = false
        if (had && r != null) scope.launch { r.stop() }
    }

    /** Ducking/volume tidak diteruskan ke pemutar jauh (volumenya dikendalikan di perangkat itu). */
    override fun setVolume(fraction: Float) = Unit

    override fun setSpeed(speed: Float) = Unit

    override fun release() {
        cancelJob()
        generation++
        activeLoadId = null
        playing = false
    }

    // ---------------------------------------------------------------- dalam

    private fun cancelJob() {
        job?.cancel()
        job = null
    }

    private fun resetClock(startAt: Double) {
        posSeconds = startAt
        posAt = nowMs()
        durSeconds = null
        playing = false
        expectPause = false
    }

    private fun current(gen: Long): Boolean = gen == generation && activeLoadId != null

    private fun emit(
        gen: Long,
        make: (Long) -> EngineEvent,
    ) {
        if (gen != generation) return
        val id = activeLoadId ?: return
        sink?.onEvent(make(id))
    }

    private fun fail(
        gen: Long,
        code: PlayerErrorCode,
    ) = emit(gen) { EngineEvent.Failed(it, code) }

    private fun emitTime(gen: Long) = emit(gen) { EngineEvent.Time(it, posSeconds, durSeconds, true) }

    private fun start(
        gen: Long,
        r: UpnpRenderer,
        url: String,
        startAt: Double,
        autoplay: Boolean,
    ) {
        job = scope.launch { session(gen, r, url, startAt, autoplay) }
    }

    private suspend fun session(
        gen: Long,
        r: UpnpRenderer,
        url: String,
        startAt: Double,
        autoplay: Boolean,
    ) {
        // Sebagian TV/speaker menolak DIDL-Lite kita (kode 402/714): coba lagi tanpa metadata sebelum menyerah.
        val mime = UpnpSoap.guessMime(url)
        if (!r.setUri(url, metaProvider(), mime) && !r.setUri(url, null, mime)) {
            fail(gen, PlayerErrorCode.Network)
            return
        }
        if (!current(gen)) return
        var pendingSeek: Double? = if (startAt >= MIN_SEEK_SECONDS) startAt else null
        // Mulai dalam keadaan jeda di posisi tertentu: Play dulu, Seek, lalu Pause (Seek ditolak saat STOPPED).
        var pauseAfterSeek = !autoplay && pendingSeek != null
        if (autoplay || pauseAfterSeek) {
            if (!r.play()) {
                fail(gen, PlayerErrorCode.Network)
                return
            }
        }
        val startedAt = nowMs()
        var everPlayed = false
        var lastState: UpnpTransportState? = null
        var failures = 0
        var first = true
        while (true) {
            delay(if (first) FIRST_POLL_MS else pollMs)
            first = false
            if (!current(gen)) return
            val state = r.transportState()
            val pos = r.position()
            if (!current(gen)) return
            if (state == null && pos == null) {
                failures++
                if (failures >= MAX_POLL_FAILURES) {
                    fail(gen, PlayerErrorCode.Network)
                    return
                }
                continue
            }
            failures = 0
            val previous = lastState
            lastState = state
            when (state) {
                UpnpTransportState.Playing -> {
                    everPlayed = true
                    if (pauseAfterSeek) {
                        pauseAfterSeek = false
                        pendingSeek?.let { target ->
                            r.seek(target)
                            posSeconds = target
                            posAt = nowMs()
                        }
                        pendingSeek = null
                        r.pause()
                        continue
                    }
                    applyPosition(pos)
                    if (!playing) {
                        playing = true
                        expectPause = false
                        emit(gen) { EngineEvent.Playing(it) }
                    }
                    pendingSeek?.let { target ->
                        pendingSeek = null
                        if (r.seek(target)) {
                            posSeconds = target
                            posAt = nowMs()
                        }
                    }
                    emitTime(gen)
                }
                UpnpTransportState.Paused -> {
                    if (!pauseAfterSeek) applyPosition(pos)
                    if (playing) {
                        playing = false
                        if (expectPause) expectPause = false else emit(gen) { EngineEvent.Paused(it) }
                    }
                    if (everPlayed) emitTime(gen)
                }
                UpnpTransportState.Transitioning -> {
                    if (previous != UpnpTransportState.Transitioning && !pauseAfterSeek) emit(gen) { EngineEvent.Waiting(it) }
                }
                UpnpTransportState.Stopped, UpnpTransportState.NoMedia -> {
                    // Posisi saat STOPPED tidak dipakai: banyak pemutar mengembalikannya ke 0.
                    if (everPlayed) {
                        val dur = durSeconds
                        if (dur == null || posSeconds >= dur - END_SLACK_SECONDS) {
                            playing = false
                            emit(gen) { EngineEvent.Ended(it) }
                            return
                        }
                        // Dihentikan dari pemutarnya (remote TV) di tengah lagu: laporkan sebagai jeda dari luar.
                        if (playing) {
                            playing = false
                            if (expectPause) expectPause = false else emit(gen) { EngineEvent.Paused(it) }
                        }
                    } else if (autoplay && nowMs() - startedAt > START_TIMEOUT_MS) {
                        fail(gen, PlayerErrorCode.Unsupported)
                        return
                    }
                }
                else -> Unit
            }
        }
    }

    private fun applyPosition(info: UpnpPosition?) {
        info?.positionSeconds?.let {
            posSeconds = it
            posAt = nowMs()
        }
        info?.durationSeconds?.let { durSeconds = it }
    }

    companion object {
        const val POLL_MS = 1000L
        const val FIRST_POLL_MS = 500L
        const val MAX_POLL_FAILURES = 5
        const val END_SLACK_SECONDS = 3.0
        const val MIN_SEEK_SECONDS = 1.0
        const val START_TIMEOUT_MS = 25_000L
    }
}
