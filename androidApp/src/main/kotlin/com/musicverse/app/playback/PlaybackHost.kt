package com.musicverse.app.playback

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.network.AndroidNetworkWatcher
import com.musicverse.shared.core.network.DistinctOnline
import com.musicverse.shared.core.network.NetworkStatus
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.data.stored.ENGINE_SETTINGS_KEY
import com.musicverse.shared.data.stored.RADIO_SETTINGS_KEY
import com.musicverse.shared.data.stored.SMART_SHUFFLE_KEY
import com.musicverse.shared.data.stored.readAutoResume
import com.musicverse.shared.data.stored.readRadioAuto
import com.musicverse.shared.data.stored.readSmartShuffle
import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.player.MachineState
import com.musicverse.shared.domain.player.PlaybackCoordinator
import com.musicverse.shared.domain.player.PlaybackMachine
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.player.upcomingTracks
import com.musicverse.shared.domain.player.PodcastQueueKnowledge
import com.musicverse.shared.domain.player.PlayerEvent
import com.musicverse.shared.domain.player.PlaybackSpeedController
import com.musicverse.shared.domain.player.SPEED_MAX
import com.musicverse.shared.domain.player.PlayerSnapshot
import com.musicverse.shared.domain.player.RadioController
import com.musicverse.shared.domain.player.RadioFinder
import com.musicverse.shared.domain.player.SimilarTrackSource
import com.musicverse.shared.domain.player.SmartShuffle
import com.musicverse.shared.domain.player.SwitchableShuffle
import com.musicverse.shared.domain.player.SystemEvent
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.playerui.MiniModeController
import com.musicverse.shared.playerui.MiniSide
import com.musicverse.shared.domain.player.clampSpeed
import com.musicverse.shared.domain.player.playCountsOf
import com.musicverse.shared.domain.player.engine.AudioSourceResolver
import com.musicverse.shared.domain.player.engine.CoroutinePlaybackEffectRunner
import com.musicverse.shared.domain.player.engine.EngineGain
import com.musicverse.shared.domain.player.engine.GainFader
import com.musicverse.shared.domain.player.engine.Media3PlaybackEngine
import com.musicverse.shared.domain.player.engine.RecentPlayRecorder
import com.musicverse.shared.domain.player.focus.AndroidAudioActivityProbe
import com.musicverse.shared.domain.player.focus.AndroidAudioFocusPort
import com.musicverse.shared.domain.player.focus.AudioFocusController
import com.musicverse.shared.domain.player.focus.FocusGuardedEffectRunner
import com.musicverse.shared.domain.player.lifecycle.AppForegroundTracker
import com.musicverse.shared.domain.player.proxy.LocalStreamProxy
import com.musicverse.shared.domain.player.sleep.SleepTimerController
import com.musicverse.shared.domain.player.service.NowPlaying
import com.musicverse.shared.domain.player.service.WakeLockHolder
import com.musicverse.shared.domain.player.service.nowPlayingOf
import com.musicverse.shared.domain.player.service.restoreSavedSession
import com.musicverse.shared.domain.player.service.shouldStartService
import com.musicverse.shared.domain.repository.LibraryRepository
import com.musicverse.shared.domain.repository.PlayLogRepository
import com.musicverse.shared.domain.repository.PlayerSessionRepository
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.ListenSignalStore
import com.musicverse.shared.home.ListenTracker
import com.musicverse.shared.together.isGuestLockedAction
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Perakit playback tingkat aplikasi (Fase 12, irisan 12.5; D12-5): SATU instance per proses, dipegang
 * `MusicVerseApp`. Merakit mesin Media3 (12.3), pelaksana efek (12.2), fokus audio (12.4), coordinator Fase 11,
 * dan wake lock; menyalakan [PlaybackService] saat ada lagu aktif. UI, notifikasi, dan layar kunci hanya memakai
 * [dispatch] / [snapshot] / [nowPlaying]; tidak ada yang menulis state langsung.
 *
 * Threading: HARUS dibuat dan dipakai dari thread utama (`Dispatchers.Main.immediate`): itu dispatcher
 * coordinator, mesin ExoPlayer, dan pengelola fokus (D12-5). `MusicVerseApp.playbackHost` dibuat malas pada akses
 * pertama (dari UI atau layanan, keduanya thread utama).
 *
 * Urutan perakitan (sambungan 12.4 §12.5): `FocusGuardedEffectRunner(CoroutinePlaybackEffectRunner)` menjadi
 * `runner` coordinator; `bind` dipanggil pada runner dalam (memasang `engine.sink` ke `dispatch`).
 */
class PlaybackHost(
    context: Context,
    resolver: AudioSourceResolver,
    private val sessions: PlayerSessionRepository,
    library: LibraryRepository,
    playLog: PlayLogRepository,
    private val networkStatus: NetworkStatus,
    /** Satu proxy untuk mesin pemutar DAN resolver (token yang sama dipakai ulang); dimiliki `MusicVerseApp`. */
    private val streamProxy: LocalStreamProxy,
    /** Radio online (Deezer); null = hanya Riwayat. */
    similarSource: SimilarTrackSource?,
    /** Server video menolak URL langsung dari audio ini (401/403/410); dipanggil di thread utama. */
    onSourceRejected: (ResolvedAudio) -> Unit,
    private val settings: KeyValueStore,
    private val clock: Clock,
    private val logger: Logger,
    /** Identitas episode podcast yang id-nya sudah berganti (mis. setelah diunduh); dipakai memisahkan antrean musik/podcast. */
    private val episodeIdentities: suspend () -> Set<String> = { emptySet() },
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val localEngine =
        Media3PlaybackEngine(
            app,
            scope,
            proxyUrlFor = streamProxy::proxyUrlFor,
            onSourceRejected = onSourceRejected,
            // Mode ulang: lagu yang selesai akan diputar lagi, jadi datanya dipertahankan di cache pemutaran.
            keepCacheOnEnd = {
                val state = coordinator.state
                state.repeat == com.musicverse.shared.domain.player.RepeatMode.One ||
                    (state.repeat == com.musicverse.shared.domain.player.RepeatMode.Once && !state.repeatingOnce)
            },
        )

    /** Putar di perangkat lain (DLNA/UPnP): HTTP soket mentah dipakai bersama mesin jauh dan pemindai. */
    private val upnpHttp = com.musicverse.app.cast.SocketUpnpHttp()
    private val remoteEngine =
        com.musicverse.shared.cast.RemoteRendererEngine(
            scope = scope,
            http = upnpHttp,
            nowMs = { SystemClock.elapsedRealtime() },
            relayUrl = { audio, host -> streamProxy.lanUrlFor(audio, host) },
            metaProvider = {
                coordinator.state.playback.currentTrack?.let {
                    com.musicverse.shared.cast.UpnpTrackMeta(it.title, it.artistText, it.album, it.coverUrl)
                }
            },
        )

    /** Satu mesin untuk coordinator: ponsel atau perangkat jauh (lihat [castSettingsModel]). */
    private val engine =
        com.musicverse.shared.cast.SwitchablePlaybackEngine(
            local = localEngine,
            remote = remoteEngine,
            localPosition = localEngine::livePositionSeconds,
        )

    val castSettingsModel: com.musicverse.app.cast.CastSettingsModel =
        com.musicverse.app.cast.CastSettingsModel(
            scope = scope,
            engine = engine,
            saved = com.musicverse.shared.cast.SavedRendererStore(settings),
            scan = { com.musicverse.app.cast.UpnpScanner(app, upnpHttp).scan() },
        )
    private val wake = WakeLockHolder(PowerManagerWakeLockPort(app)) { SystemClock.elapsedRealtime() }

    /** Acak cerdas (Fase 15): saklar dan jumlah putar disimpan di sini; dibaca mesin di thread utama. */
    private var smartShuffleOn = false
    private var playCounts: Map<String, Int> = emptyMap()

    /** Radio otomatis (Fase 15): bawaan menyala; sumber daring (Deezer) dari [similarSource], cadangan Riwayat. */
    private var radioAuto = true
    private val radioNothingFoundFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Radio mulai-manual tidak menemukan lagu mirip; UI yang sedang tampil menayangkan toast-nya. */
    val radioNothingFound: SharedFlow<Unit> = radioNothingFoundFlow

    /** Lagu "tidak suka" (fitur baru, `mv2:dislikes:v1`): disaring dari radio otomatis dan Mulai radio. */
    val dislikes = com.musicverse.shared.domain.player.DislikedTracks(settings)

    /** Penanda waktu episode podcast (fitur baru, `mv2:pod-bookmarks:v1:*`). */
    val podcastBookmarks = com.musicverse.shared.domain.player.PodcastBookmarks(settings)

    /** Tandai posisi sekarang bila [track] memang yang sedang diputar; mengembalikan detik yang ditandai, atau null. */
    suspend fun bookmarkHere(track: Track): Int? {
        if (coordinator.state.playback.currentTrack?.id != track.id) return null
        val at = livePositionSeconds().toInt().coerceAtLeast(0)
        podcastBookmarks.add(track, at, "", clock.nowMs())
        return at
    }

    private val radio =
        RadioController(
            scope = scope,
            finder =
                RadioFinder(
                    online = similarSource,
                    keepOnlineOrder = true,
                    history = { playLog.entries().first().map { it.track } },
                    blocked = { dislikes.keySet() },
                ),
            dispatch = { coordinator.dispatch(it) },
            autoEnabled = { radioAuto },
            onNothingFound = { radioNothingFoundFlow.tryEmit(Unit) },
        )

    /** Volume mesin = ducking fokus x pemudaran sleep timer (23.1); keduanya lewat satu pintu agar tak saling menimpa. */
    private val gain = EngineGain(engine::setVolume)
    private val fader = GainFader(scope, gain, clock)

    /**
     * Sleep timer (23.1): hidup di host, jadi tetap jalan saat layar pemutar ditutup. Habis waktu = jeda (bukan
     * berhenti), volume kembali penuh. Mode "akhir lagu" = `SetStopAfterTrack` di mesin.
     */
    val sleepTimer =
        SleepTimerController(
            scope = scope,
            clock = clock,
            pause = { coordinator.dispatch(UserAction.Pause) },
            startFade = fader::fadeOut,
            cancelFade = fader::cancel,
            setStopAfterTrack = { coordinator.dispatch(UserAction.SetStopAfterTrack(it)) },
            onEvent = ::recordSleepEvent,
            trackRemainingMs = {
                val st = coordinator.state
                val duration = st.durationSeconds
                if (duration == null || duration <= 0.0) null else ((duration - st.positionSeconds).coerceAtLeast(0.0) * 1000).toLong()
            },
        )

    /** Riwayat sleep timer untuk pelacak jam tidur (fitur baru, kunci `mv2:sleep-log:v1`). */
    val sleepLog = com.musicverse.shared.domain.player.sleep.SleepLog(settings)

    private fun recordSleepEvent(event: com.musicverse.shared.domain.player.sleep.SleepTimerEvent) {
        val track = coordinator.state.playback.currentTrack
        val now = clock.nowMs()
        scope.launch {
            when (event) {
                is com.musicverse.shared.domain.player.sleep.SleepTimerEvent.Started ->
                    sleepLog.started(event.minutes, track, now, expectedEndMs = event.trackEndsInMs?.let { now + it })
                is com.musicverse.shared.domain.player.sleep.SleepTimerEvent.Extended -> sleepLog.extended(event.minutes)
                com.musicverse.shared.domain.player.sleep.SleepTimerEvent.Fired -> sleepLog.fired(track, now)
                com.musicverse.shared.domain.player.sleep.SleepTimerEvent.Cancelled -> sleepLog.cancelled()
            }
        }
    }

    /** Goyang HP saat sleep timer menit berjalan = tambah waktu (fitur baru; sensor hanya aktif selama timer jalan). */
    private val sleepShake =
        SleepShakeListener(app, nowMs = { clock.nowMs() }) {
            sleepTimer.extend(com.musicverse.shared.domain.player.sleep.SLEEP_SHAKE_EXTEND_MIN)
        }

    /** Kecepatan putar global (23.1), dimuat di `init`, diteruskan ke Media3. */
    val speed = PlaybackSpeedController(settings, engine::setSpeed)

    /** Lewati bagian hening (fitur baru, kunci `mv2:skip-silence:v1`), diteruskan ke Media3. */
    val skipSilence = com.musicverse.shared.domain.player.SkipSilenceController(settings, engine::setSkipSilence)

    /** Volume boost (LoudnessEnhancer) pada sesi audio mesin; satu sumber untuk pemutar penuh dan mode ambient. */
    val volumeBoost = VolumeBoostController(scope, settings, VolumeBoostEngine()) { engine.audioSessionId }

    /** Mode mini player (kartu/gelembung + sisi), 23.2; kunci legacy yang sama, jadi hasil impor terbaca. */
    val miniMode = MiniModeController(settings)

    fun setMiniCollapsed(collapsed: Boolean) {
        scope.launch { miniMode.setCollapsed(collapsed) }
    }

    fun setMiniSide(side: MiniSide) {
        scope.launch { miniMode.setSide(side) }
    }

    /** Dirakit di `init` (coordinator butuh runner, runner butuh fokus, fokus butuh coordinator lewat lambda). */
    private lateinit var coordinator: PlaybackCoordinator

    private val focus =
        AudioFocusController(
            scope = scope,
            port = AndroidAudioFocusPort(app),
            probe = AndroidAudioActivityProbe(app),
            dispatch = { coordinator.dispatch(it) },
            isInterrupted = { coordinator.state.interruption != null },
            setEngineVolume = gain::setDuck,
            elapsedMs = { SystemClock.elapsedRealtime() },
            onHoldWake = wake::holdFor,
            onGaveUp = ::giveUp,
        )

    /**
     * Adaptor `RecentPlayRecorder` -> `LibraryRepository.addRecent` + `PlayLogRepository.record`. Playlist asal belum
     * diketahui di sini (butir terbuka 12.2): `null` = repository mewarisi dari entri sebelumnya **[I]**.
     */
    private val listenTracker = ListenTracker()
    private val listenSignals = ListenSignalStore(settings)
    private val playTimeLog = com.musicverse.shared.home.PlayTimeLog(settings)

    private val recorder =
        object : RecentPlayRecorder {
            override suspend fun record(track: Track) {
                // Nilai lagu SEBELUMNYA (dilewati / selesai) untuk selera Beranda; jam diambil sebelum menulis DB.
                listenTracker.onStartTimed(track, clock.nowMs())?.let { done ->
                    // Dua penyimpan ini membaca lalu menulis ulang JSON besar (playtime sampai 3000 entri). `record` jalan di
                    // thread utama (scope host = Main.immediate) tepat saat lagu mulai, jadi dulu terasa sebagai macet
                    // sepersekian detik waktu menekan lagu / Next. Kini diurai dan ditulis di thread latar.
                    withContext(Dispatchers.Default) {
                        if (done.outcome != com.musicverse.shared.home.ListenOutcome.Unknown) listenSignals.add(done.track, done.outcome)
                        // Lama dengar sungguhan untuk Quick picks / Favorit terlupakan (padanan `event.playTime` Metrolist).
                        playTimeLog.add(
                            com.musicverse.shared.home.PlayTimeEntry(done.startedAt, com.musicverse.shared.domain.history.recentKey(done.track), done.listenedMs),
                        )
                    }
                }
                library.addRecent(track, null, null)
                playLog.record(PlayLogEntry(track, clock.nowMs(), false))
            }
        }

    private val runner = CoroutinePlaybackEffectRunner(scope, engine, resolver, sessions, recorder, clock)

    /** True sejak [PlaybackService] diminta hidup sampai ia berhenti ([onServiceStopped]). */
    private var serviceRequested = false

    /** `restoreSession()` sudah diminta pada proses ini (sekali saja). */
    private var restoreRequested = false

    /** Latar depan/belakang dari hitungan Activity (12.6); `AppBackgrounded` memicu simpan sesi di mesin. */
    private val foreground = AppForegroundTracker(scope, { coordinator.dispatch(it) })

    /** Menyaring callback jaringan ganda; dipanggil di thread utama. Awal = daring (bawaan `MachineState`). */
    private val onlineEdges = DistinctOnline(initial = true) { coordinator.dispatch(SystemEvent.NetworkChanged(it)) }

    /** Callback datang di thread lain: dialihkan ke dispatcher coordinator (D12-5) sebelum menyentuh state. */
    private val networkWatcher =
        AndroidNetworkWatcher(app, networkStatus) { online -> scope.launch { onlineEdges.report(online) } }

    init {
        coordinator =
            PlaybackCoordinator(
                machine =
                    PlaybackMachine(
                        shuffle = SwitchableShuffle({ smartShuffleOn }, SmartShuffle({ playCounts })),
                    ),
                clock = clock,
                initial = MachineState(),
                runner = FocusGuardedEffectRunner(runner, focus),
            )
        runner.bind(coordinator)
        runner.start()
        scope.launch { coordinator.snapshot.collect { onSnapshot() } }
        // Mode "akhir lagu": `stopAfterTrack` padam + status Ended = lagu habis (timer berbunyi); padam tanpa itu = dibatalkan.
        scope.launch {
            var wasArmed = false
            coordinator.snapshot.collect { snap ->
                val armed = snap.queueState.stopAfterTrack
                if (wasArmed && !armed) {
                    if (snap.state.status == com.musicverse.shared.domain.player.PlaybackStatus.Ended) {
                        sleepTimer.trackEndReached()
                    } else {
                        sleepTimer.trackEndAbandoned()
                    }
                }
                wasArmed = armed
            }
        }
        networkWatcher.start()
        onlineEdges.report(networkStatus.isOnline()) // keadaan awal (luring saat peluncuran)
        scope.launch { setAutoResumeEnabled(readAutoResume(settings.get(ENGINE_SETTINGS_KEY))) }
        scope.launch { smartShuffleOn = readSmartShuffle(settings.get(SMART_SHUFFLE_KEY)) }
        // Daftar log ikut dibaca ulang tiap lagu dicatat (sampai 1500 baris); menghitung jumlah putar di thread utama ikut
        // menambah macet saat lagu mulai. Hitung di latar, hasilnya saja yang ditulis di thread utama.
        scope.launch {
            playLog.entries().collect { entries ->
                val counts = withContext(Dispatchers.Default) { playCountsOf(entries) }
                playCounts = counts
            }
        }
        scope.launch { radioAuto = readRadioAuto(settings.get(RADIO_SETTINGS_KEY)) }
        scope.launch { sleepTimer.endsAtMs.collect { sleepShake.setActive(it != null) } }
        scope.launch { speed.restore() }
        scope.launch { skipSilence.restore() }
        scope.launch { dislikes.restore() }
        scope.launch { miniMode.restore() }
        scope.launch { coordinator.snapshot.collect { radio.onSnapshot(it) } }
        // Antrean musik dan podcast dipisah (QueueKind): perbarui daftar episode yang dikenal saat mulai dan tiap lagu berganti.
        scope.launch {
            var lastId: String? = "\u0000" // sentinel: muat sekali saat start
            coordinator.snapshot.collect { snap ->
                val id = snap.state.currentTrack?.id?.value
                if (id != lastId) {
                    lastId = id
                    PodcastQueueKnowledge.identities =
                        try {
                            episodeIdentities()
                        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            PodcastQueueKnowledge.identities
                        }
                }
            }
        }
    }

    /** Yang dibaca UI. */
    val snapshot: StateFlow<PlayerSnapshot> get() = coordinator.snapshot

    /** State penuh (posisi, gangguan); hanya untuk dibaca di thread utama. */
    val state: MachineState get() = coordinator.state

    /**
     * Posisi audio hidup (detik) untuk animasi per frame (sapuan lirik). `state.positionSeconds` hanya berubah tiap
     * 250 ms (tick mesin), jadi sapuan yang membacanya patah-patah; ini membaca pemain langsung. Jatuh ke
     * `state.positionSeconds` bila mesin belum memegang audio. Thread utama.
     */
    fun livePositionSeconds(): Double {
        val s = coordinator.state
        return (if (s.engineLoaded) engine.livePositionSeconds() else null) ?: s.positionSeconds
    }

    /**
     * Listen Together: kecepatan mesin sementara = kecepatan pilihan pengguna x [factor], tidak disimpan. `1f` memulihkan
     * kecepatan pilihan pengguna. Bila pengguna mengubah kecepatan sendiri, `speed.set` menimpa nilai ini dan koreksi berikutnya
     * menghitung ulang dari kecepatan baru itu.
     */
    fun nudgeSpeed(factor: Float) = engine.setSpeed(clampSpeed(speed.speed.value * factor))

    private var holdingFast = false

    /** Tahan lama di video podcast: 2x sementara (tidak disimpan); `false` memulihkan kecepatan pilihan pengguna. */
    fun holdFast(on: Boolean) {
        if (on && transportLocked) return
        holdingFast = on
        if (on) engine.setSpeed(SPEED_MAX) else nudgeSpeed(1f)
    }

    /** Kecepatan yang sedang berlaku, supaya video bisu mengikuti audio. */
    fun effectiveSpeed(): Float = if (holdingFast) SPEED_MAX else speed.speed.value

    /** Maju/mundur dari posisi audio hidup. Tamu Dengar bareng ditolak oleh [dispatch]. */
    fun skipBy(seconds: Int) {
        var target = (livePositionSeconds() + seconds).coerceAtLeast(0.0)
        val duration = coordinator.state.durationSeconds
        if (duration != null && duration > 0.0) target = target.coerceAtMost(duration)
        dispatch(UserAction.Seek(target))
    }

    /** True bila pemutaran sedang dikirim ke perangkat lain (DLNA). Listen Together v1 menolak berjalan bersamanya. */
    fun castActive(): Boolean = engine.castState.value.device != null

    /**
     * Listen Together, tamu: kontrol pemutar dikunci (jeda/lanjut, berikutnya/sebelumnya, geser, acak, ulang, pindah lagu
     * di antrean). Dipasang `TogetherModel` selama kita tamu di room. Thread utama.
     */
    private var transportLocked = false

    private var guestControlSink: ((PlayerEvent) -> Unit)? = null

    /** Listen Together, tamu: penerima aksi terkunci (jeda/berikutnya/geser, ...) untuk diteruskan ke host. Null = dibuang. */
    fun setGuestControlSink(sink: ((PlayerEvent) -> Unit)?) {
        guestControlSink = sink
    }

    fun setTransportLocked(locked: Boolean) {
        transportLocked = locked
        // Keluar dari peran tamu = bisukan dilepas, supaya tidak tertinggal senyap tanpa tombol untuk membunyikannya.
        if (!locked) setGuestMuted(false)
    }

    /**
     * Listen Together, tamu: pengganti tombol putar/jeda = tombol speaker yang membisukan audio di HP ini saja.
     * Lagu tetap berjalan (posisi tetap sinkron dengan host); volume perangkat dan slider tidak disentuh.
     */
    private val userPlayTickState = MutableStateFlow(0)

    /** Bertambah tiap pengguna meminta memutar sesuatu ([UserAction.PlayQueue]); bukan karena lagu otomatis berganti. */
    val userPlayTick: StateFlow<Int> = userPlayTickState.asStateFlow()

    private val guestMutedState = MutableStateFlow(false)
    val guestMuted: StateFlow<Boolean> = guestMutedState.asStateFlow()

    fun toggleGuestMute() {
        if (transportLocked) setGuestMuted(!guestMutedState.value)
    }

    private fun setGuestMuted(muted: Boolean) {
        guestMutedState.value = muted
        gain.setMuted(muted)
    }

    /**
     * Pintu masuk tunggal ke state machine untuk AKSI PENGGUNA (UI, notifikasi, sesi media, headset; thread utama).
     * Selama [transportLocked], aksi yang dikunci ([isGuestLockedAction]) dibuang diam-diam.
     */
    fun dispatch(event: PlayerEvent) {
        // Pengguna memilih lagu/daftar untuk diputar: shell memakainya supaya mini player tampil sebagai kartu dulu
        // (bukan disc-gulir) walau halaman sedang digulir.
        if (event is UserAction.PlayQueue) userPlayTickState.value += 1
        // Tamu memutar lagu sendiri (Cari/Pustaka) = keluar dari room: minta konfirmasi dulu, jangan langsung diputar.
        if (transportLocked && event is UserAction.PlayQueue) {
            requestGuestExit { coordinator.dispatch(event) }
            return
        }
        if (transportLocked && isGuestLockedAction(event)) {
            // Room mengizinkan tamu mengontrol musik: aksi diteruskan ke host (tidak dijalankan di sini).
            guestControlSink?.invoke(event)
            return
        }
        if (event is UserAction.TogglePlayPause || event is UserAction.Pause || event is UserAction.Resume) {
            localEngine.armTransportFade()
        }
        if (event is UserAction.Next) armSkipBlend()
        // Pilih lagu / Previous: SELALU langsung dijalankan (status memuat tampil seketika). Dulu aksi ini menunggu lagu
        // tujuan di-resolve dulu (sampai 4 dtk, tanpa tanda apa pun, lagu lama masih berbunyi) supaya bisa crossfade;
        // itu yang membuat ketuk lagu terasa tertunda. Kini pudar-silang hanya dipakai bila lagunya SUDAH siap.
        val target = skipTarget(event)
        if (target != null && runner.isPrepared(target)) armSkipBlend()
        coordinator.dispatch(event)
    }

    /** Lagu tujuan Prev/pilih lagu yang layak disiapkan dulu; null = langsung jalankan aksinya. */
    private fun skipTarget(event: PlayerEvent): com.musicverse.shared.domain.track.Track? {
        val state = coordinator.state
        if (state.crossfadeSeconds <= 0 || state.playback.status != com.musicverse.shared.domain.player.PlaybackStatus.Playing) return null
        val p = state.playback
        val target =
            when (event) {
                is UserAction.PlayQueue -> event.queue.getOrNull(event.index).takeIf { event.startAtSeconds <= 0.0 }
                is UserAction.PlayQueueItem -> p.queue.getOrNull(event.index)
                UserAction.Previous ->
                    com.musicverse.shared.domain.player
                        .previousIndex(p.queue.size, p.currentIndex, p.shuffleOrder)
                        ?.let { p.queue.getOrNull(it) }
                else -> null
            }
        return target?.takeIf { it.id != p.currentTrack?.id }
    }

    /**
     * Skip blend (ala Mochy): Next dari tombol/notifikasi saat crossfade menyala = lagu lama memudar singkat (maks. 1,5 dtk,
     * seperti `SkipOutMaxMs` Mochy) sambil lagu berikutnya yang sudah disiapkan memudar masuk, bukan potong langsung.
     * Mesin hanya memakainya bila lagu berikutnya benar-benar sudah dipersiapkan dan lagu aktif sedang berbunyi; selain itu
     * tidak ada efeknya (tetap pindah biasa). Peralihan otomatis di ujung lagu tidak lewat sini.
     */
    private fun armSkipBlend() {
        val seconds = coordinator.state.crossfadeSeconds
        if (seconds <= 0) return
        localEngine.armCrossfade(minOf(seconds * 1000L, SKIP_BLEND_MAX_MS))
    }

    /** Permintaan konfirmasi keluar room (tamu): [proceed] dijalankan UI SETELAH keluar room bila pengguna setuju. */
    class GuestExitRequest(
        val proceed: () -> Unit,
    )

    private val guestExitRequestState = MutableStateFlow<GuestExitRequest?>(null)
    val guestExitRequest: StateFlow<GuestExitRequest?> = guestExitRequestState.asStateFlow()

    fun requestGuestExit(proceed: () -> Unit) {
        guestExitRequestState.value = GuestExitRequest(proceed)
    }

    fun clearGuestExitRequest() {
        guestExitRequestState.value = null
    }

    /**
     * Tutup pemutar dari UI (mini player diseret ke bawah). Tamu di room: tanya dulu, karena menutup pemutar = keluar room.
     * Lainnya langsung berhenti.
     */
    fun requestStop() {
        if (transportLocked) requestGuestExit { coordinator.dispatch(UserAction.Stop) } else dispatch(UserAction.Stop)
    }

    /** Jalur yang TIDAK dikunci: perintah dari room (Listen Together) dan jeda siklus hidup layanan. */
    fun dispatchSystem(event: PlayerEvent) = coordinator.dispatch(event)

    /**
     * "Mulai radio dari lagu ini" (menu lagu): radio dinyalakan LEBIH DULU, baru lagu benar-benar diputar sebagai
     * antrean satu lagu; `RadioController` lalu mengisi antrean dengan lagu mirip. Radio berhenti sendiri bila
     * pengguna pindah ke lagu di luar radio. Berjalan walau "Radio otomatis" mati (permintaan eksplisit).
     */
    /** Tandai/batalkan "tidak suka". Menandai lagu yang sedang diputar langsung melompat ke berikutnya. */
    fun setDisliked(
        track: Track,
        disliked: Boolean,
    ) {
        scope.launch {
            dislikes.set(track, disliked)
            if (disliked && coordinator.state.playback.currentTrack?.id == track.id) coordinator.dispatch(UserAction.Next)
            radio.refresh()
        }
    }

    fun startRadio(seed: Track) {
        if (transportLocked) {
            requestGuestExit { beginRadioNow(seed) }
            return
        }
        beginRadioNow(seed)
    }

    private fun beginRadioNow(seed: Track) {
        radio.beginRadio(seed)
        val playback = coordinator.state.playback
        if (playback.currentTrack?.id != seed.id) {
            coordinator.dispatch(UserAction.PlayQueue(listOf(seed), 0))
            return
        }
        // Lagu benih sedang diputar: jangan muat ulang. Cukup kosongkan antrean berikutnya, radio yang mengisinya.
        repeat(upcomingTracks(playback.queue, playback.currentIndex, playback.shuffleOrder).size) {
            coordinator.dispatch(UserAction.RemoveUpcoming(0))
        }
        if (coordinator.state.playback.status == PlaybackStatus.Paused) coordinator.dispatch(UserAction.Resume)
        scope.launch { radio.refresh() }
    }

    /** Tampilan "sedang diputar" saat ini untuk notifikasi/sesi. */
    fun nowPlaying(): NowPlaying = nowPlayingOf(coordinator.state, coordinator.snapshot.value.queueState)

    /** True selama menunggu gangguan selesai (layanan tidak boleh berhenti sendiri; 12.6). */
    val isWaitingForInterruption: Boolean get() = focus.isWaitingForInterruption

    /** Setelan "Putar otomatis setelah gangguan" (Fase 19, PAR-SET-02). */
    fun setAutoResumeEnabled(enabled: Boolean) = focus.setAutoResumeEnabled(enabled)

    /** Pengaturan > Pemutaran: berlaku langsung (tanpa buka ulang aplikasi); radio membacanya pada snapshot berikutnya. */
    fun setRadioAutoEnabled(enabled: Boolean) {
        radioAuto = enabled
        scope.launch { radio.refresh() } // legacy: `auto` ada di dependensi efek, jadi menyalakan langsung memeriksa antrean
    }

    /** Pengaturan > Pemutaran: berlaku untuk urutan acak berikutnya (padanan legacy). */
    fun setSmartShuffleEnabled(enabled: Boolean) {
        smartShuffleOn = enabled
    }

    /** Titik sambung EQ (D12-7); null bila belum ada muatan. */
    val audioSessionId: Int? get() = engine.audioSessionId

    /**
     * Pulihkan sesi tersimpan (antrean + posisi + prefs) sebagai `Paused` tanpa memuat audio; sekali per proses, dari
     * thread utama (MainActivity). Mesin mengabaikannya bila sudah tidak `Idle`. Tidak menyalakan layanan: notifikasi
     * baru muncul saat pengguna menekan putar (D12-16).
     */
    fun restoreSession() {
        if (restoreRequested) return
        restoreRequested = true
        scope.launch { restoreSavedSession(sessions) { coordinator.dispatch(it) } }
    }

    /** Diteruskan dari `Application.ActivityLifecycleCallbacks` (lihat `ActivityForegroundCallbacks`). */
    fun activityStarted() = foreground.activityStarted()

    fun activityStopped() = foreground.activityStopped()

    /** Dipanggil ticker layanan: memperbarui batas wake lock. */
    fun onTick() = wake.refresh()

    /** Layanan berhenti (apa pun sebabnya): lepas fokus dan wake lock; izinkan layanan dinyalakan lagi. */
    fun onServiceStopped() {
        serviceRequested = false
        focus.release()
        wake.releaseAll()
    }

    private fun onSnapshot() {
        val now = nowPlaying()
        wake.setPlaying(now.playing)
        if (shouldStartService(now.hasMedia, now.playing)) ensureService()
    }

    /**
     * Penantian gangguan menyerah (batas 24 jam, 12.4): padanan `shutdown()` legacy. Menghentikan pemutar; layanan
     * berhenti sendiri karena state kembali `Idle`.
     */
    private fun giveUp() {
        coordinator.dispatch(UserAction.Stop)
    }

    private fun ensureService() {
        if (serviceRequested) return
        serviceRequested = true
        val intent = Intent(app, PlaybackService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(intent)
            } else {
                app.startService(intent)
            }
        } catch (e: RuntimeException) {
            // Android 12+ menolak memulai layanan foreground dari latar belakang (R12-7); audio tetap berjalan
            // selama proses hidup, tetapi tanpa notifikasi.
            serviceRequested = false
            logger.warn("PlaybackService could not be started", e)
        }
    }
}

/** Lama pudar maksimum saat Next ditekan (skip blend): lagu lama tidak boleh membuat pengguna menunggu. */
private const val SKIP_BLEND_MAX_MS = 1_500L

