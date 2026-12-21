package com.musicverse.app.playback

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import com.musicverse.app.MusicVerseApp
import com.musicverse.app.R
import com.musicverse.shared.domain.player.SystemEvent
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.domain.player.upcomingTracks
import com.musicverse.shared.domain.player.focus.NoisyOutputWatcher
import com.musicverse.shared.domain.player.service.IdleStop
import com.musicverse.shared.domain.player.service.NotificationExtra
import com.musicverse.shared.domain.player.service.NowPlaying
import com.musicverse.shared.domain.player.service.TaskRemovedAction
import com.musicverse.shared.domain.player.service.shouldKeepAfterSwipe
import com.musicverse.shared.domain.player.service.taskRemovedActionOf
import com.musicverse.shared.domain.playlist.trackIdentity
import com.musicverse.shared.domain.track.LOCAL_KEY_PREFIX
import com.musicverse.shared.domain.track.isValidLocalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Layanan foreground pemutaran (Fase 12, irisan 12.5; `foregroundServiceType = mediaPlayback`). TIDAK memegang
 * state dan tidak memutar audio: semuanya milik [PlaybackHost] (coordinator Fase 11 + mesin Media3). Layanan hanya
 * (1) menjaga proses tetap hidup di latar belakang, (2) menampilkan notifikasi + `MediaSession` dari
 * `PlaybackHost.nowPlaying()`, dan (3) meneruskan tombol (notifikasi, layar kunci, headset) sebagai `UserAction`.
 *
 * Umur hidup: dinyalakan `PlaybackHost` saat MEMUTAR; berhenti saat state `Idle` (tombol Tutup, geser,
 * `UserAction.Stop`, menyerah menunggu gangguan), setelah dijeda [IdleStop] (60 mnt, tidak berjalan selama menunggu
 * gangguan selesai), atau saat aplikasi digeser dari recent apps dalam keadaan dijeda ([onTaskRemoved], D12-15).
 * Pemulihan sesi setelah proses mati = `PlaybackHost.restoreSession` (12.6).
 *
 * Semua berjalan di thread utama (dispatcher coordinator, D12-5).
 */
class PlaybackService : Service() {
    private val host: PlaybackHost get() = (application as MusicVerseApp).playbackHost
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val covers by lazy { CoverLoader(applicationContext) }

    /** Batas 60 mnt dijeda (12.6; legacy `idleStop`). Diperiksa ticker 1 dtk. */
    private val idle = IdleStop()

    private lateinit var notifications: PlaybackNotifications
    private lateinit var loadingLive: LoadingLiveUpdate
    private var session: PlaybackMediaSession? = null
    private var noisy: NoisyOutputWatcher? = null
    private var coverJob: Job? = null
    private var coverKey = ""
    private var cover: Bitmap? = null
    private var lastRenderedPositionMs = -1L

    /** Pramuat sampul lagu berikutnya: sumber sampul per lagu (untuk [CoverLoader.peek] sinkron) + penanda antrean. */
    private var prefetchJob: Job? = null
    private var prefetchSignature: Triple<Int?, Int, Int>? = null
    private val coverSources = HashMap<String, String>()

    /** Tombol tambahan pilihan pengguna (Pengaturan > Pemutaran) dan identitas lagu di Lagu Disukai. */
    private var extras: List<NotificationExtra> = emptyList()
    private var likedKeys: Set<String> = emptySet()

    /** Terakhir terlihat terganggu (`elapsedRealtime`); dasar jendela geser 3 menit (`ACTION_SWIPED`). */
    private var lastInterruptedAt: Long? = null
    private var stopped = false

    /**
     * Pratinjau lirik (opt-in): baris tersinkron saat ini, hanya saat sakelar hidup DAN perangkat terkunci / layar mati.
     * Hanya mengganti teks notifikasi; `MediaSession` tidak disentuh (metadata TIDAK dibangun ulang per baris), dan
     * notifikasi sudah digambar ulang tiap detik oleh ticker, jadi tidak ada `notify` tambahan.
     */

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications = PlaybackNotifications(this)
        loadingLive = LoadingLiveUpdate(this, handler)
        notifications.ensureChannel()
        val mediaSession = PlaybackMediaSession(this, MediaControls())
        session = mediaSession
        extras = (application as MusicVerseApp).notificationExtrasModel.extras.value
        // Wajib: begitu startForegroundService() dipanggil, startForeground() harus menyusul segera.
        startInForeground(notifications.build(currentNow(), null, mediaSession.token, extras))
        noisy = NoisyOutputWatcher(this) { host.dispatch(SystemEvent.BecameNoisy) }.also { it.start() }
        scope.launch {
            host.snapshot.collect {
                render()
                prefetchUpcomingCovers()
            }
        }
        val app = application as MusicVerseApp
        scope.launch {
            app.notificationExtrasModel.extras.collect {
                extras = it
                render()
            }
        }
        scope.launch {
            // Hanya identitas lagu disukai yang dibutuhkan: pakai himpunan yang sudah disediakan repositori,
            // bukan seluruh playlist beserta semua lagunya.
            app.userPlaylistRepository.likedIdentities.distinctUntilChanged().collect { keys ->
                likedKeys = keys
                if (NotificationExtra.Like in extras) render()
            }
        }
        scope.launch {
            // ROM yang tidak menggerakkan bilah progres sendiri (ColorOS/MIUI) butuh pembaruan tiap detik **[K]**.
            while (isActive) {
                host.onTick()
                val now = host.nowPlaying()
                if (idle.update(SystemClock.elapsedRealtime(), now.playing, host.isWaitingForInterruption)) {
                    stopForIdle()
                    break
                }
                if (now.positionMs != lastRenderedPositionMs) render()
                delay(TICK_MS)
            }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when (intent?.action) {
            PlaybackActions.PLAY -> host.dispatch(UserAction.Resume)
            PlaybackActions.PAUSE -> host.dispatch(UserAction.Pause)
            PlaybackActions.NEXT -> host.dispatch(UserAction.Next)
            PlaybackActions.PREVIOUS -> host.dispatch(UserAction.Previous)
            PlaybackActions.REPEAT -> host.dispatch(UserAction.CycleRepeat)
            PlaybackActions.LIKE -> toggleLikeCurrent()
            PlaybackActions.SHUFFLE -> host.dispatch(UserAction.ToggleShuffle)
            PlaybackActions.DISMISS -> {
                host.dispatch(UserAction.Stop)
                shutdown()
                return START_NOT_STICKY
            }
            PlaybackActions.SWIPED -> if (!handleSwipe()) return START_NOT_STICKY
            else -> Unit
        }
        // Pemutaran ikut proses aplikasi; bila proses mati, layanan sendirian tidak berguna (pemulihan = 12.6).
        return START_NOT_STICKY
    }

    /**
     * Aplikasi digeser dari recent apps: selalu jeda lalu hentikan layanan, sesi tidak dihapus (D12-15 diubah jadi
     * perilaku legacy atas permintaan pemilik; sebelumnya yang sedang memutar dibiarkan lanjut).
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val now = host.nowPlaying()
        if (taskRemovedActionOf(now.playing, host.isWaitingForInterruption) == TaskRemovedAction.PauseAndStop) {
            host.dispatchSystem(UserAction.Pause)
            shutdown()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        // Dimatikan sistem tanpa lewat shutdown(): hentikan audio dengan JEDA (sesi tersimpan dipertahankan; Stop
        // akan menghapusnya). Legacy menyimpan sesi lalu melepas pemain di sini **[K]**.
        if (!stopped) host.dispatchSystem(UserAction.Pause)
        shutdown()
        super.onDestroy()
    }

    /**
     * Notifikasi disingkirkan. Terganggu atau baru saja terganggu = pasang ulang (dua kali: ROM kadang menyingkirkannya
     * dua kali) agar lagu bisa lanjut sendiri; selain itu = hentikan pemutar. Mengembalikan false bila berhenti.
     */
    private fun handleSwipe(): Boolean {
        val now = host.nowPlaying()
        val since = lastInterruptedAt?.let { SystemClock.elapsedRealtime() - it }
        if (!stopped && shouldKeepAfterSwipe(now.hasMedia, now.interrupted, host.isWaitingForInterruption, since)) {
            repost()
            handler.postDelayed({ if (!stopped) repost() }, REPOST_DELAY_MS)
            return true
        }
        host.dispatch(UserAction.Stop)
        shutdown()
        return false
    }

    /** Dijeda terlalu lama: hanya layanan yang berhenti; antrean dan posisi tetap (sesi tersimpan, Putar = lanjut). */
    private fun stopForIdle() {
        shutdown()
    }

    private fun repost() {
        val now = currentNow()
        if (!now.hasMedia) return
        startInForeground(notifications.build(now, cover, session?.token, extras))
    }

    /** [NowPlaying] dari mesin + status suka (mesin tidak tahu Lagu Disukai). */
    private fun currentNow(): NowPlaying {
        val now = host.nowPlaying()
        val track = host.state.playback.currentTrack ?: return now
        return now.copy(liked = trackIdentity(track) in likedKeys)
    }

    /** Suka / batal suka lagu aktif; notifikasi digambar ulang lewat aliran Lagu Disukai. */
    private fun toggleLikeCurrent() {
        val track = host.state.playback.currentTrack ?: return
        val repo = (application as MusicVerseApp).userPlaylistRepository
        scope.launch { repo.toggleLike(track) }
    }

    /** Perbarui sesi dan notifikasi dari state terbaru; tanpa lagu = berhenti. */
    private fun render() {
        if (stopped) return
        val now = currentNow()
        if (!now.hasMedia) {
            shutdown()
            return
        }
        if (now.interrupted) lastInterruptedAt = SystemClock.elapsedRealtime()
        if (now.trackKey != coverKey) {
            coverKey = now.trackKey
            cover = null
            loadCover(now)
        }
        lastRenderedPositionMs = now.positionMs
        // Sebelumnya selalu tampil supaya tombol tidak bergeser saat Acak menjadikan lagu ini urutan pertama
        // (tanpa lagu sebelumnya, tombolnya mengulang lagu dari awal).
        val shown = now.copy(hasPrevious = true)
        session?.update(shown, notifications.artistLine(shown), cover ?: notifications.defaultCover(), extras)
        notifications.notify(notifications.build(shown, cover, session?.token, extras))
        loadingLive.update(now)
    }

    private fun loadCover(now: NowPlaying) {
        coverJob?.cancel()
        val key = now.trackKey
        val url = now.coverUrl?.takeIf { it.isNotEmpty() }
        // Sudah dipramuat / pernah dimuat: tampil SEKETIKA di render yang sama dengan ganti lagu (tanpa menunggu jaringan).
        (coverSources[key] ?: url)?.let { covers.peek(it) }?.let {
            cover = it
            return
        }
        coverJob =
            scope.launch {
                // Urutan: sampul LOKAL (unduhan / folder Lokal) -> memo/disk -> jaringan (diulang sekali). Lokal dulu
                // karena tanpa jaringan; jaringan hanya cadangan.
                val bitmap =
                    withContext(Dispatchers.IO) {
                        localCoverSource(key)?.let { covers.load(it) }
                            ?: url?.let { covers.peekCached(it) ?: covers.load(it) }
                    } ?: return@launch
                if (stopped || key != coverKey) return@launch // sudah pindah lagu
                cover = bitmap
                render()
            }
    }

    /**
     * Unduh duluan sampul lagu aktif + 2 lagu berikutnya (urutan putar, acak ikut) selagi sinyal bagus, supaya saat
     * lagu berganti di sinyal lag sampulnya sudah ada di memo/disk. Hanya jalan saat antrean / posisi lagu berubah.
     */
    private fun prefetchUpcomingCovers() {
        if (stopped) return
        val pb = host.state.playback
        val signature = Triple(pb.currentIndex, pb.queue.size, System.identityHashCode(pb.queue))
        if (signature == prefetchSignature) return
        prefetchSignature = signature
        val targets =
            buildList {
                pb.currentTrack?.let { add(it) }
                upcomingTracks(pb.queue, pb.currentIndex, pb.shuffleOrder).take(PREFETCH_AHEAD).forEach { add(it.track) }
            }
        if (targets.isEmpty()) return
        prefetchJob?.cancel()
        prefetchJob =
            scope.launch {
                for (track in targets) {
                    val key = track.id.value
                    val source =
                        localCoverSource(key) ?: track.coverUrl?.takeIf { it.isNotEmpty() } ?: continue
                    coverSources[key] = source
                    withContext(Dispatchers.IO) { covers.prefetch(source) }
                }
                // Buang pemetaan lama agar tidak membengkak (memo sendiri sudah dibatasi 16).
                if (coverSources.size > MAX_COVER_SOURCES) {
                    val keep = targets.map { it.id.value }.toSet()
                    coverSources.keys.retainAll(keep)
                }
            }
    }

    /** `file://` sampul unduhan, atau jalur sampul lagu folder Lokal; null bila lagu bukan keduanya / tak punya sampul. */
    private suspend fun localCoverSource(key: String): String? {
        val app = application as MusicVerseApp
        if (key.startsWith(LOCAL_KEY_PREFIX)) {
            val id = key.removePrefix(LOCAL_KEY_PREFIX)
            return if (isValidLocalId(id)) app.localMusicLibrary.coverOf(id) else null
        }
        val download = app.downloadRepository.downloads().first().firstOrNull { it.key == key } ?: return null
        return app.downloadCoverUri(download)
    }

    private fun startInForeground(notification: Notification) {
        // HyperOS/MIUI (dan Android 12+ umumnya) bisa menolak foreground service dari latar belakang
        // (ForegroundServiceStartNotAllowedException) atau melempar SecurityException. Jangan sampai app crash:
        // audio tetap jalan selama proses hidup, hanya tanpa notifikasi foreground.
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    PlaybackNotifications.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(PlaybackNotifications.NOTIFICATION_ID, notification)
            }
        } catch (e: RuntimeException) {
            android.util.Log.w("PlaybackService", "startForeground rejected", e)
        }
    }

    /** Idempoten. Layanan berhenti; state pemutar TIDAK diubah di sini (pemanggil mengirim `Stop` bila perlu). */
    private fun shutdown() {
        if (stopped) return
        stopped = true
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        noisy?.stop()
        noisy = null
        session?.release()
        session = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        loadingLive.clear()
        notifications.cancel()
        host.onServiceStopped()
        stopSelf()
    }

    /** Tombol layar kunci / headset / Bluetooth -> `UserAction` (padanan callback `MediaSession` legacy). */
    private inner class MediaControls : PlaybackMediaSession.Controls {
        override fun play() = host.dispatch(UserAction.Resume)

        override fun pause() = host.dispatch(UserAction.Pause)

        override fun stop() = host.dispatch(UserAction.Stop)

        override fun next() = host.dispatch(UserAction.Next)

        override fun previous() = host.dispatch(UserAction.Previous)

        override fun repeat() = host.dispatch(UserAction.CycleRepeat)

        override fun like() = toggleLikeCurrent()

        override fun shuffle() = host.dispatch(UserAction.ToggleShuffle)

        override fun seekTo(positionMs: Long) = host.dispatch(UserAction.Seek(positionMs / MS_PER_SECOND))
    }

    private companion object {
        const val TICK_MS = 1_000L
        const val REPOST_DELAY_MS = 800L
        const val MS_PER_SECOND = 1000.0
        const val PREFETCH_AHEAD = 2
        const val MAX_COVER_SOURCES = 32
    }
}
