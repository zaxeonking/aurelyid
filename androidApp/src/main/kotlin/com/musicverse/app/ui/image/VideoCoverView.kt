@file:OptIn(UnstableApi::class)

package com.musicverse.app.ui.image

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.data.dto.VIDEO_STEP_DOWN_MIN_HEIGHT
import com.musicverse.shared.data.dto.YoutubeVideoStreamDto
import com.musicverse.shared.domain.player.proxy.PlaybackBandwidthMeter
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max

/*
 * Penanganan video ala Mochy (`YouTubeVideoSession.kt` + `YouTubeVideoSurface.kt`), disesuaikan dengan sumber MusicVerse
 * (satu URL progresif lewat cache disk + prefetch, bukan manifes DASH):
 *  - pemutar hidup di THREAD KHUSUS: membangun, memuat, mencari posisi, dan melepasnya tidak pernah jatuh di satu frame;
 *  - tampilan hanya meminjamkan SurfaceTexture ([VideoCoverPlayer.attach]/[VideoCoverPlayer.detach]); beberapa tampilan
 *    (panggung tegak, layar penuh miring) boleh dipasang bersamaan, yang terbaru mendapat gambar dan bila ia pergi yang
 *    sebelumnya mengambil alih, tanpa muat ulang;
 *  - SINKRON: posisi lagu dari thread utama dikirim bersama waktu pengambilannya, jadi keterlambatan antrean tidak
 *    dihitung sebagai selisih. Selisih kecil ditutup dengan mengubah kecepatan sedikit sebanding dengan selisihnya (tanpa
 *    seek, tanpa muat ulang); seek keras hanya untuk selisih besar, diarahkan sedikit ke depan sepanjang waktu seek
 *    terakhir (dipelajari per koneksi), dan tidak pernah saat video sendiri sedang menyangga (itu yang membuat gambar beku);
 *  - dekoder perangkat keras yang tak mau mulai diserahkan ke dekoder berikutnya (setEnableDecoderFallback);
 *  - SESI BERSAMA ([VideoCoverSessions]): satu pemutar per video, dihitung pemakainya dan ditahan sebentar setelah
 *    pemakai terakhir pergi, jadi pemilik yang diganti/dibuat ulang (stream berganti, mode jalan ke layar penuh)
 *    mengambil pemutar yang sama tanpa muat ulang;
 *  - PENURUNAN KUALITAS OTOMATIS: MusicVerse tak punya manifes DASH, tetapi [YoutubeVideoStreamDto.lowerSteps] memuat
 *    resolusi yang lebih kecil dari video yang sama. Dekoder yang galat/menjatuhkan banyak bingkai, atau video yang
 *    berulang kali menyangga, memuat resolusi satu tingkat di bawahnya tepat di posisi gambar sekarang.
 */

/** Selisih lebih jauh dari ini = gambar lompat ke lagu, bukan mengejar. */
private const val HARD_SYNC_MS = 1_500L

/** Selisih sedekat ini dianggap sejalan; gambar diputar pada kecepatan lagu sendiri. */
private const val SETTLED_MS = 40L

/** Selisih sebesar ini ditutup dengan memutar kira-kira sepersekian lebih cepat/lambat. */
private const val CATCH_UP_MS = 2_500f
private const val MAX_NUDGE = 0.12f

/** Data di belakang posisi putar yang ditahan (mulai dari keyframe) supaya seek ke posisi sekarang instan. */
private const val BACK_BUFFER_MS = 12_000

/** Nudge pertama sesudah panggung terpasang (cepat), nudge berikutnya (bila belum ada bingkai), dan lama menunggu seek yang memuat. */
private const val FIRST_NUDGE_MS = 350L
private const val NEXT_NUDGE_MS = 900L
private const val NUDGE_WAIT_MS = 4_000L

/** Seek yang belum selesai memuat setelah ini dilupakan, supaya tik berikutnya boleh mencoba lagi. */
private const val SEEK_GIVE_UP_MS = 9_000L

/** Seek keras boleh diarahkan sejauh ini ke depan untuk menutup waktu gambar memuat. */
private const val MAX_LEAD_MS = 3_000L

/** Seek di stream HTTP = muat ulang = macet, jadi seek keras dibatasi jaraknya (kecuali selisih sangat besar). */
private const val MIN_SEEK_GAP_MS = 3_000L
private const val HARD_SEEK_ALWAYS_MS = 8_000L

/** Satu klien OkHttp untuk semua permintaan video sampul (koneksi dipakai bersama). */
private object VideoHttp {
    val client: okhttp3.OkHttpClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
}

/** Jeda antar pengiriman posisi lagu ke pemutar video. */
private const val SYNC_POLL_MS = 250L

/** Posisi lagu melompat lebih jauh dari perkiraan geraknya = seek bar (atau lagu mengulang): bukan selisih biasa. */
private const val SONG_JUMP_MS = 1_000L

/** Seek ikut-seek-bar hanya bila gambar berselisih sebanyak ini dari posisi baru lagu. */
private const val JUMP_MIN_GAP_MS = 600L

/** Tidak ada tampilan sebentar (tegak -> layar penuh memasang yang baru dulu, tetapi urutannya tak dijamin) tidak menjeda video. */
private const val SURFACE_GRACE_MS = 1_500L

/** Pemutar ditahan segini lama setelah pemakai terakhirnya pergi, menunggu pemilik baru mengambilnya. */
private const val LINGER_MS = 1_500L

/** Turun satu resolusi bila dekoder menjatuhkan sebanyak ini bingkai dalam jendelanya (bawaan Mochy). */
private const val DROPPED_FRAMES_TO_STEP_DOWN = 45
private const val DROPPED_WINDOW_MS = 10_000L

/** Atau bila video menyangga sebanyak ini dalam jendelanya (tanpa seek yang dimulai kita sendiri). */
private const val STALLS_TO_STEP_DOWN = 3
private const val STALL_WINDOW_MS = 30_000L

/**
 * Resolusi terbesar yang terbukti sanggup dikejar dekoder perangkat ini; diturunkan saat dekoder galat/menjatuhkan
 * bingkai, supaya video berikutnya langsung mulai dari sana. Menyangga karena jaringan TIDAK menurunkannya (sementara).
 */
internal object VideoDeviceCap {
    @Volatile var maxHeight: Int = Int.MAX_VALUE
        private set

    fun lower(to: Int) {
        if (to < maxHeight) maxHeight = to
    }
}

/** Resolusi terbesar yang muat batas [cap]; bila semuanya lebih besar, yang terkecil yang ada. */
internal fun YoutubeVideoStreamDto.pickUnder(cap: Int): YoutubeVideoStreamDto =
    if (height <= cap) this else lowerSteps.firstOrNull { it.height <= cap } ?: lowerSteps.lastOrNull() ?: this

/** Cara sinkron mengikuti posisi lagu pada satu tik. */
internal enum class SyncMode {
    /** Biasa: kejar dengan kecepatan, seek hanya bila jauh. */
    Follow,

    /** Posisi lagu baru melompat (seek bar sedang digeser): jangan seek dulu, tunggu tangan lepas. */
    Hold,

    /** Posisi lagu sudah tenang setelah lompatan: seek sekali ke posisi barunya, juga di tengah menyangga. */
    Jump,
}

// Thread pemutar video: membangun dan melepas pemutar tidak menahan thread utama.
private object VideoCoverThread {
    val handler: Handler by lazy { Handler(HandlerThread("MvVideoCover").apply { start() }.looper) }
}

/**
 * Mode Video pemutar penuh: video yang DIBISUKAN menggantikan sampul diam, mengikuti posisi + status putar mesin
 * audio (suara tetap dari mesin utama, bukan dari sini). Pemutar video terpisah, jadi mesin audio, notifikasi, layar
 * kunci, dan fokus audio tidak tersentuh. Video mengisi kotak dengan pemangkasan tengah (seperti sampul).
 *
 *  - [positionMs]/[isPlaying] dibaca lewat lambda (bukan nilai) supaya pergantian tiap 250 ms tidak mengomposisi ulang.
 *  - Tanpa fokus audio, tanpa trek audio (hemat data bila stream gabungan), jeda saat aplikasi ke latar.
 *  - [onFirstFrame] dipanggil saat bingkai pertama tergambar (pil menghentikan putaran muat); [onError] saat galat
 *    pemutaran (mis. URL ditolak/kedaluwarsa) dan pemanggil kembali ke mode Audio. Keduanya tiba di thread utama.
 */
@Composable
fun rememberVideoCoverPlayer(
    stream: YoutubeVideoStreamDto,
    positionMs: () -> Long,
    isPlaying: () -> Boolean,
    speed: () -> Float,
    onFirstFrame: () -> Unit,
    onError: () -> Unit,
    /** Jalur polos: tanpa potongan Range dan tanpa cache/prefetch (cara lama yang terbukti jalan). Dipakai bila jalur baru galat. */
    plain: Boolean = false,
    onErrorDetail: (String) -> Unit = {},
): VideoCoverPlayer {
    val context = LocalContext.current
    val view = LocalView.current
    var foreground by remember { mutableStateOf(true) }
    val currentPosition by rememberUpdatedState(positionMs)
    val currentPlaying by rememberUpdatedState(isPlaying)
    val currentSpeed by rememberUpdatedState(speed)
    val frameCallback by rememberUpdatedState(onFirstFrame)
    val errorCallback by rememberUpdatedState(onError)
    val errorDetail by rememberUpdatedState(onErrorDetail)

    val isHttp = stream.url.startsWith("http")
    // Sumber HTTP berpotongan (Range 2 MB, tidak ditahan server) dipakai pemutar DAN prefetch; mode [plain] = HTTP biasa.
    val upstream: DataSource.Factory =
        remember(stream.url, plain) {
            // OkHttp (bukan HttpURLConnection): tumpukan jaringan yang sama dengan mesin audio dan Mochy, yang URL
            // googlevideo-nya terbukti diterima. User-Agent harus sama dengan klien yang meminta URL itu.
            val http =
                OkHttpDataSource.Factory(VideoHttp.client)
                    .setUserAgent(stream.userAgent)
                    .setDefaultRequestProperties(mapOf("Accept" to "*/*"))
            if (plain) http else ChunkedDataSource.Factory(http)
        }
    // Pemutar dibuat di thread video; dilepas otomatis saat dilupakan komposisi ([RememberObserver]).
    // Sesi bersama: pemutar yang sama dipakai selama masih ada pemakainya (atau sebentar sesudahnya), lihat [VideoCoverSessions].
    val lease =
        remember(stream.url, plain) {
            VideoCoverLease("${stream.url}|$plain") {
                VideoCoverPlayer(
                    context = context,
                    stream = stream,
                    plain = plain,
                    upstream = upstream,
                    startMs = currentPosition().coerceAtLeast(0L),
                    firstFrame = {},
                    failed = {},
                )
            }
        }
    val holder = lease.player
    // Pemilik terbaru yang menerima kabar bingkai pertama dan galat.
    SideEffect {
        holder.onFirstFrame = { frameCallback() }
        holder.onError = { detail ->
            errorDetail(detail)
            errorCallback()
        }
    }
    // Pemutar yang dipinjam dari pemilik sebelumnya mungkin sudah menggambar bingkai: kabari pemilik baru.
    LaunchedEffect(holder) { if (holder.shown) frameCallback() }

    // Prefetch: unduh seluruh video ke cache disk blok 2 MB demi blok tanpa jeda (lihat VideoPrefetch.kt). Mulai dari
    // perkiraan posisi putar begitu pemutar siap; batal otomatis saat pemutar ditutup/ganti video.
    // Dikunci juga pada tautan yang sedang diputar: setelah turun resolusi, yang diunduh ikut resolusi baru (yang lama dibatalkan).
    val playingUrl = holder.playingUrl
    LaunchedEffect(holder, playingUrl) {
        if (!isHttp || plain) return@LaunchedEffect
        var fraction: Double? = null
        var tries = 0
        while (tries < 40 && fraction == null) {
            fraction = holder.readyFraction
            if (fraction == null) delay(250)
            tries++
        }
        prefetchWholeVideo(context, playingUrl, upstream, fraction)
    }

    // Jeda saat aplikasi ke latar (hemat baterai dan data), lanjut saat kembali.
    DisposableEffect(holder) {
        val owner: LifecycleOwner? = view.findViewTreeLifecycleOwner()
        val observer =
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    foreground = true
                }

                override fun onStop(owner: LifecycleOwner) {
                    foreground = false
                }
            }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }

    // Sinkron: kirim posisi + status putar mesin audio ke thread video. Tidak ada tampilan yang memasang video
    // (mis. panel lirik terbuka) = jeda, supaya tidak boros baterai.
    // Tiga hal dijaga di sini:
    //  - seek bar: posisi lagu yang melompat bukan "selisih" untuk dikejar. Selama masih bergeser ([SyncMode.Hold]) video
    //    dibiarkan; begitu tenang, satu seek ke posisi barunya ([SyncMode.Jump]) yang juga memotong penantian seek lama;
    //  - tegak <-> layar penuh: tak ada tampilan sesaat tidak menjeda video ([SURFACE_GRACE_MS]), supaya tak ada henti-lanjut
    //    yang membuat gambar tertinggal;
    //  - posisi dibaca bersama waktunya, jadi keterlambatan antrean tidak terhitung (lihat [VideoCoverPlayer.sync]).
    LaunchedEffect(holder) {
        var lastTarget = Long.MIN_VALUE
        var lastAt = 0L
        var lastSongPlaying = false
        var holding = false
        var emptySince = 0L
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val target = currentPosition()
            val songSpeed = currentSpeed()
            val songPlaying = currentPlaying()

            val moved = if (lastSongPlaying) ((now - lastAt) * songSpeed).toLong() else 0L
            val jumped = lastTarget != Long.MIN_VALUE && abs(target - (lastTarget + moved)) > SONG_JUMP_MS
            val mode =
                when {
                    jumped -> {
                        holding = true
                        SyncMode.Hold
                    }
                    holding -> {
                        holding = false
                        SyncMode.Jump
                    }
                    else -> SyncMode.Follow
                }

            if (holder.surfaces > 0) {
                emptySince = 0L
            } else if (emptySince == 0L) {
                emptySince = now
            }
            val attached = holder.surfaces > 0 || (emptySince != 0L && now - emptySince < SURFACE_GRACE_MS)

            holder.sync(target, songSpeed, foreground && attached && songPlaying, mode)
            lastTarget = target
            lastAt = now
            lastSongPlaying = songPlaying
            delay(SYNC_POLL_MS)
        }
    }

    return holder
}

/**
 * Pemutar video yang hidup di luar tampilan: layar tegak dan layar miring memakai objek yang sama, tanpa muat ulang.
 * Semua yang menyentuh [ExoPlayer] terjadi di thread video; thread utama hanya mengirim perintah dan membaca status.
 */
@Stable
class VideoCoverPlayer internal constructor(
    context: Context,
    internal val stream: YoutubeVideoStreamDto,
    private val plain: Boolean,
    private val upstream: DataSource.Factory,
    startMs: Long,
    firstFrame: () -> Unit,
    failed: (String) -> Unit,
) {
    /** Penerima kabar bingkai pertama dan galat: diganti pemilik terbaru yang meminjam pemutar ini. Tiba di thread utama. */
    @Volatile internal var onFirstFrame: () -> Unit = firstFrame

    @Volatile internal var onError: (String) -> Unit = failed

    /** Bingkai pertama sudah tergambar, jadi tampilan boleh memudar masuk. */
    internal var shown by mutableStateOf(false)

    /** Tautan yang sedang diputar (berubah saat turun resolusi); prefetch mengikutinya. */
    internal var playingUrl by mutableStateOf(stream.pickUnder(VideoDeviceCap.maxHeight).url)
        private set

    /** Tinggi gambar yang sedang diputar (mis. untuk label "Otomatis · 360p"). */
    var playingHeight by mutableIntStateOf(stream.pickUnder(VideoDeviceCap.maxHeight).height)
        private set

    /** Seharusnya berputar tetapi menunggu jaringan (penyangga habis): pemanggil boleh menampilkan pemuat. */
    var isStalled by mutableStateOf(false)
        private set

    /** Jumlah tampilan yang sedang memasang video; 0 = tidak ada yang melihat, jadi video dijeda. */
    internal var surfaces by mutableIntStateOf(0)

    /** Kira-kira di bagian mana (0..1) video mulai diputar; dibaca prefetch untuk memulai dari sana. null = belum siap. */
    @Volatile internal var readyFraction: Double? = null
        private set

    private val appContext = context.applicationContext
    private val handler = VideoCoverThread.handler
    private val main = Handler(Looper.getMainLooper())

    // Mulai dari sini hanya disentuh di thread video.
    private var player: ExoPlayer? = null

    // Semua tampilan yang memasang video, yang tertua dulu; yang terbaru mendapat gambar.
    private val textures = ArrayList<SurfaceTexture>()
    private val surfaceOf = HashMap<SurfaceTexture, Surface>()
    private var owner: SurfaceTexture? = null
    private var seekStartedAt = 0L
    private var seekLatencyMs = 600.0
    private var lastHardSeekAt = 0L
    private var speed = 1f

    // Resolusi yang sedang dimuat, dan tangga ke bawahnya (tinggi menurun) dari stream asli.
    private var current: YoutubeVideoStreamDto = stream.pickUnder(VideoDeviceCap.maxHeight)
    private val ladder: List<YoutubeVideoStreamDto> = stream.lowerSteps
    private var wasReady = false
    private val stalls = ArrayList<Long>()

    @Volatile private var released = false

    @Volatile private var hasFrame = false

    private val listener =
        object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_BUFFERING && wasReady && seekStartedAt == 0L && player?.playWhenReady == true) {
                    // Menyangga di tengah putar yang BUKAN karena seek kita: jaringan tak kuat mengejar resolusi ini.
                    wasReady = false
                    noteStall()
                }
                if (playbackState == Player.STATE_READY) {
                    wasReady = true
                    if (seekStartedAt != 0L) {
                        // Pelajari berapa lama seek di koneksi ini, supaya seek berikutnya mengarah sejauh itu ke depan.
                        val took = SystemClock.elapsedRealtime() - seekStartedAt
                        seekLatencyMs = seekLatencyMs * 0.6 + took * 0.4
                        seekStartedAt = 0L
                    }
                    val p = player
                    if (p != null && readyFraction == null && p.duration > 0L) readyFraction = p.currentPosition.toDouble() / p.duration
                }
                publishStall()
            }

            override fun onPlayWhenReadyChanged(
                playWhenReady: Boolean,
                reason: Int,
            ) = publishStall()

            override fun onRenderedFirstFrame() {
                hasFrame = true
                main.post {
                    if (released) return@post
                    shown = true
                    onFirstFrame()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                // Dekoder yang tak sanggup resolusi ini: resolusi di bawahnya biasanya jalan; baru menyerah bila tak ada lagi.
                if (isDecoderError(error) && stepDown(byDecoder = true)) return
                val cause = error.cause
                val detail = "${error.errorCodeName} ${cause?.javaClass?.simpleName}: ${cause?.message?.take(80)}"
                main.post { if (!released) onError(detail) }
            }
        }

    // media3 melapor bingkai terjatuh berkelompok beserta lamanya menumpuk: kelompok sebesar ini secepat ini = dekoder kewalahan.
    private val frameWatch =
        object : AnalyticsListener {
            override fun onDroppedVideoFrames(
                eventTime: AnalyticsListener.EventTime,
                droppedFrames: Int,
                elapsedMs: Long,
            ) {
                if (droppedFrames >= DROPPED_FRAMES_TO_STEP_DOWN && elapsedMs in 1..DROPPED_WINDOW_MS) stepDown(byDecoder = true)
            }
        }

    init {
        handler.post {
            if (released) return@post
            player = buildPlayer(startMs)
        }
    }

    private fun isDecoderError(error: PlaybackException) =
        error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED

    private fun noteStall() {
        val now = SystemClock.elapsedRealtime()
        stalls.removeAll { now - it > STALL_WINDOW_MS }
        stalls.add(now)
        if (stalls.size >= STALLS_TO_STEP_DOWN) {
            stalls.clear()
            stepDown(byDecoder = false)
        }
    }

    /**
     * Muat resolusi satu tingkat di bawah yang sedang diputar, tepat di posisi gambar sekarang; false bila tak ada yang
     * lebih kecil. Karena dekoder -> batas perangkat ikut turun (video berikutnya langsung mulai dari sana); karena
     * jaringan -> hanya video ini (jaringan bisa pulih). Hanya dipanggil di thread video.
     */
    private fun stepDown(byDecoder: Boolean): Boolean {
        val p = player ?: return false
        val next = ladder.firstOrNull { it.height < current.height && it.height >= VIDEO_STEP_DOWN_MIN_HEIGHT } ?: return false
        if (byDecoder) VideoDeviceCap.lower(next.height)
        current = next
        val position = p.currentPosition.coerceAtLeast(0L)
        // Dibaca sebelum muat ulang: sesudahnya durasi belum diketahui.
        val duration = p.duration
        seekStartedAt = SystemClock.elapsedRealtime()
        wasReady = false
        stalls.clear()
        p.setMediaItem(itemFor(next), position)
        p.prepare()
        if (duration > 0L) readyFraction = position.toDouble() / duration
        main.post {
            if (released) return@post
            playingHeight = next.height
            playingUrl = next.url
        }
        return true
    }

    private fun itemFor(s: YoutubeVideoStreamDto): MediaItem {
        val cached = s.url.startsWith("http") && !plain
        return MediaItem.Builder()
            .setUri(s.url)
            .apply { if (cached) setCustomCacheKey(VideoCache.keyFor(s.url)) }
            .build()
    }

    private fun buildPlayer(startMs: Long): ExoPlayer {
        // Http(s) lewat cache disk (prefetch mengisinya sampai penuh); file:// offline ditangani DefaultDataSource langsung.
        val cached = current.url.startsWith("http") && !plain
        val base = if (cached) VideoCache.playerFactory(appContext, upstream) else upstream
        val item = itemFor(current)
        // Dekoder perangkat keras yang tak mau mulai (sibuk, atau tak sanggup stream ini) diserahkan ke yang berikutnya.
        return ExoPlayer.Builder(appContext, DefaultRenderersFactory(appContext).setEnableDecoderFallback(true))
            .setLooper(handler.looper)
            // Penyangga lebih lega daripada bawaan, tetapi MULAI cepat: video ini bisu (suara dari mesin audio), jadi cukup 1 dtk data
            // untuk bingkai pertama (4 dtk setelah macet); sisanya diisi prefetch dan penyangga 15-50 dtk di depan.
            // Jaringan lemah (diukur dari unduhan audio nyata): dibuat lebih tebal, sama dengan pemutar audio, supaya
            // gambar tidak macet-main-macet saat sinyal lag.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .apply {
                        if (PlaybackBandwidthMeter.isCautious()) {
                            setBufferDurationsMs(30_000, 90_000, 1_500, 6_000)
                        } else {
                            setBufferDurationsMs(15_000, 50_000, 500, 4_000)
                        }
                    }
                    .setPrioritizeTimeOverSizeThresholds(true)
                    // Simpan data di BELAKANG posisi putar mulai dari keyframe terakhir. Tiap kali panggung video baru dipasang
                    // (buka pemutar penuh dari mini player), dekoder pindah permukaan dan harus mengulang dari keyframe lewat seek ke
                    // posisi sekarang. Tanpa back buffer (bawaan 0) seek itu mengunduh ulang dari keyframe: gambar baru muncul
                    // beberapa detik kemudian. Dengan ini seek dilayani dari memori dan bingkai muncul seketika.
                    .setBackBuffer(BACK_BUFFER_MS, true)
                    .build(),
            )
            .setMediaSourceFactory(DefaultMediaSourceFactory(appContext).setDataSourceFactory(DefaultDataSource.Factory(appContext, base)))
            .build()
            .apply {
                volume = 0f
                trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
                // Video yang lebih pendek daripada lagu mengulang dari awal, bukan membeku di bingkai terakhir.
                repeatMode = Player.REPEAT_MODE_ONE
                addListener(listener)
                addAnalyticsListener(frameWatch)
                owner?.let { surfaceOf[it] }?.let(::setVideoSurface)
                setMediaItem(item, startMs)
                prepare()
                playWhenReady = false
            }
    }

    /** Posisi lagu menurut mesin audio (dibaca di thread utama barusan), kecepatannya, dan apakah video harus berputar. */
    internal fun sync(
        targetMs: Long,
        songSpeed: Float,
        playing: Boolean,
        mode: SyncMode = SyncMode.Follow,
    ) {
        val sampledAt = SystemClock.elapsedRealtime()
        handler.post { syncNow(targetMs, songSpeed, playing, sampledAt, mode) }
    }

    internal fun attach(texture: SurfaceTexture) =
        handler.post {
            if (released || texture in textures) return@post
            textures.add(texture)
            surfaceOf[texture] = Surface(texture)
            showOn(texture)
        }

    // Menunggu di sini, di luar thread utama, sampai dekoder melepas texture, baru mengembalikannya untuk dibebaskan.
    internal fun detach(
        texture: SurfaceTexture,
        onFreed: () -> Unit,
    ) = handler.post {
        textures.remove(texture)
        val surface = surfaceOf.remove(texture)
        if (owner === texture) {
            val next = textures.lastOrNull()
            if (next != null) {
                showOn(next)
            } else {
                surface?.let { player?.clearVideoSurface(it) }
                owner = null
            }
        }
        surface?.release()
        main.post(onFreed)
    }

    private fun showOn(texture: SurfaceTexture) {
        owner = texture
        val p = player
        surfaceOf[texture]?.let { p?.setVideoSurface(it) }
        // Pindah permukaan SESUDAH ada bingkai (mis. panggung besar baru dipasang saat bingkai pertama sudah tergambar di sampul
        // mini): minta bingkai saat ini digambar ulang ke permukaan baru, juga saat sedang diputar. Tanpa ini dekoder yang
        // dikonfigurasi ulang untuk permukaan baru baru bisa menggambar di kunci bingkai (keyframe) berikutnya, jadi panggung
        // kosong beberapa detik (layar biru) padahal video berputar. Ditandai sebagai seek kita sendiri supaya jeda memuatnya
        // tidak dihitung sebagai menyangga jaringan.
        if (p != null && hasFrame) {
            seekStartedAt = SystemClock.elapsedRealtime()
            p.seekTo(p.currentPosition)
        }
    }

    /**
     * Minta bingkai saat ini digambar ulang ke permukaan terbaru. Dipakai panggung video yang sudah terpasang tetapi belum
     * menerima bingkai apa pun (video berputar tetapi layar kosong, baru pulih setelah keluar-masuk pemutar penuh karena
     * tampilan dibuat ulang): dekoder yang baru pindah permukaan baru menggambar di keyframe berikutnya, yang pada video
     * podcast bisa berjarak beberapa detik. Seek ke posisi sekarang memaksa bingkai itu keluar segera.
     */
    internal fun nudgeFrame() =
        handler.post {
            val p = player
            if (released || p == null || owner == null) return@post
            val now = SystemClock.elapsedRealtime()
            // Seek sebelumnya (dari [showOn] atau nudge lalu) masih memuat: seek lagi hanya membuang muatannya dan memulai dari nol,
            // sehingga bingkai tak pernah sampai (dulu tiap 0,9 dtk). Tunggu sampai ia selesai.
            if (seekStartedAt != 0L && now - seekStartedAt < NUDGE_WAIT_MS && p.playbackState == Player.STATE_BUFFERING) return@post
            seekStartedAt = now
            p.seekTo(p.currentPosition)
        }

    private fun syncNow(
        targetMs: Long,
        songSpeed: Float,
        playing: Boolean,
        sampledAt: Long,
        mode: SyncMode,
    ) {
        val p = player ?: return
        if (p.playWhenReady != playing) p.playWhenReady = playing
        val duration = p.duration
        if (duration <= 0L) {
            setSpeed(p, songSpeed)
            return
        }
        val now = SystemClock.elapsedRealtime()
        // Posisi lagu saat pesan ini sampai, bukan saat diambil: antrean yang telat tidak dihitung sebagai selisih.
        val expected = targetMs + if (playing) ((now - sampledAt) * songSpeed).toLong() else 0L
        // Intro/outro lagu di luar ujung video: video jalan terus saja.
        if (expected < 0L || expected > duration) {
            setSpeed(p, songSpeed)
            return
        }
        // Seek bar sedang digeser: tunggu tangan lepas, jangan seek tiap tik.
        if (mode == SyncMode.Hold) return
        // Seek bar baru dilepas: tujuan seek yang masih memuat sudah basi, jadi seek lagi ke posisi baru (satu kali) adalah
        // yang benar di sini, bukan menunggu seperti pada menyangga biasa.
        if (mode == SyncMode.Jump && abs(p.currentPosition - expected) > JUMP_MIN_GAP_MS) {
            val lead = if (playing) (seekLatencyMs * songSpeed).toLong().coerceIn(0L, MAX_LEAD_MS) else 0L
            seekStartedAt = now
            lastHardSeekAt = now
            p.seekTo((expected + lead).coerceAtMost(duration - 1L))
            setSpeed(p, songSpeed)
            return
        }
        // Menunggu data setelah seek/macet: seek lagi sekarang membuang yang sedang datang, dan itu yang membekukan gambar.
        if (p.playbackState == Player.STATE_BUFFERING) {
            if (seekStartedAt != 0L && now - seekStartedAt > SEEK_GIVE_UP_MS) seekStartedAt = 0L
            return
        }
        val drift = p.currentPosition - expected // positif = video di depan
        val gap = abs(drift)
        val hard = gap > HARD_SEEK_ALWAYS_MS || (gap > HARD_SYNC_MS && now - lastHardSeekAt > MIN_SEEK_GAP_MS)
        if (hard) {
            // Diarahkan ke depan sepanjang seek-seek terakhir memuat, supaya mendarat sejalan, bukan tertinggal.
            val lead = if (playing) (seekLatencyMs * songSpeed).toLong().coerceIn(0L, MAX_LEAD_MS) else 0L
            seekStartedAt = now
            lastHardSeekAt = now
            p.seekTo((expected + lead).coerceAtMost(duration - 1L))
            setSpeed(p, songSpeed)
            return
        }
        // Selisih kecil menutup sendiri dengan memutar sedikit lebih cepat/lambat: tanpa seek, tanpa macet.
        val nudge = if (!playing || gap < SETTLED_MS) 0f else (-drift / CATCH_UP_MS).coerceIn(-MAX_NUDGE, MAX_NUDGE)
        setSpeed(p, songSpeed * (1f + nudge))
    }

    private fun setSpeed(
        p: ExoPlayer,
        value: Float,
    ) {
        if (abs(value - speed) < 0.004f) return
        speed = value
        p.setPlaybackSpeed(value)
    }

    private fun publishStall() {
        val p = player ?: return
        val stalled = p.playWhenReady && p.playbackState == Player.STATE_BUFFERING
        main.post { if (!released) isStalled = stalled }
    }

    /** Jeda gambar selagi menunggu pemilik baru (tik sinkron pemilik berikutnya menyalakannya lagi). */
    internal fun park() = handler.post { player?.playWhenReady = false }

    internal fun release() {
        if (released) return
        released = true
        handler.post {
            player?.removeAnalyticsListener(frameWatch)
            player?.removeListener(listener)
            player?.release()
            player = null
            surfaceOf.values.forEach { it.release() }
            surfaceOf.clear()
            textures.clear()
            owner = null
        }
    }

}

/**
 * Pegangan satu pemilik atas pemutar bersama: mengambilnya saat dibuat dan melepasnya saat komposisi melupakan/membatalkannya
 * (tepat sekali), jadi hitungan pemakai tetap seimbang walau komposisi dibatalkan sebelum sempat dipasang.
 */
@Stable
internal class VideoCoverLease(
    private val key: String,
    create: () -> VideoCoverPlayer,
) : RememberObserver {
    val player: VideoCoverPlayer = VideoCoverSessions.acquire(key, create)
    private var released = false

    private fun drop() {
        if (released) return
        released = true
        VideoCoverSessions.release(key, player)
    }

    override fun onRemembered() = Unit

    override fun onForgotten() = drop()

    override fun onAbandoned() = drop()
}

/**
 * Satu pemutar per video, dibagi antar pemilik dan ditahan [LINGER_MS] setelah pemakai terakhir pergi. Pemilik yang dibuat
 * ulang (stream/mode berganti) mengambil yang sama, tanpa muat ulang dan tanpa bingkai kosong. Hanya satu video berputar
 * sekaligus: yang menganggur untuk video lain dilepas saat yang baru diambil. Hanya dipakai di thread utama.
 */
internal object VideoCoverSessions {
    private class Entry(val player: VideoCoverPlayer) {
        var users = 0
        var pendingRelease: Runnable? = null
    }

    private val entries = HashMap<String, Entry>()
    private val main = Handler(Looper.getMainLooper())

    fun acquire(
        key: String,
        create: () -> VideoCoverPlayer,
    ): VideoCoverPlayer {
        entries.entries.removeAll { (otherKey, other) ->
            val idle = otherKey != key && other.users == 0
            if (idle) {
                other.pendingRelease?.let(main::removeCallbacks)
                other.player.release()
            }
            idle
        }
        val entry = entries.getOrPut(key) { Entry(create()) }
        entry.pendingRelease?.let(main::removeCallbacks)
        entry.pendingRelease = null
        entry.users += 1
        return entry.player
    }

    fun release(
        key: String,
        player: VideoCoverPlayer,
    ) {
        val entry = entries[key]?.takeIf { it.player === player } ?: return
        entry.users -= 1
        if (entry.users > 0) return
        player.park()
        val drop =
            Runnable {
                if (entry.users == 0 && entries[key] === entry) {
                    entries.remove(key)
                    player.release()
                }
            }
        entry.pendingRelease = drop
        main.postDelayed(drop, LINGER_MS)
    }
}

/**
 * Hanya tampilannya: meminjamkan SurfaceTexture ke [VideoCoverPlayer]; buffer dan posisinya tetap di pemutar.
 *
 * Tampilan memudar masuk bukan saat pemutar melapor bingkai pertama (itu bisa tergambar di permukaan LAIN, mis. sampul
 * mini, selagi panggung ini baru dipasang sehingga kosong beberapa detik), melainkan saat TEXTURE INI sendiri menerima
 * bingkai ([TextureView.SurfaceTextureListener.onSurfaceTextureUpdated]). [onDrawn] dipanggil sekali pada saat itu.
 */
@Composable
fun VideoCoverSurface(
    holder: VideoCoverPlayer,
    modifier: Modifier = Modifier,
    onDrawn: (() -> Unit)? = null,
) {
    val stream = holder.stream
    DisposableEffect(holder) {
        holder.surfaces++
        onDispose { holder.surfaces-- }
    }
    var drawn by remember(holder) { mutableStateOf(false) }
    // Panggung terpasang tetapi texture ini belum menerima bingkai: picu gambar ulang tiap ~0,9 dtk (maks 6x) sampai tergambar.
    LaunchedEffect(holder) {
        var tries = 0
        delay(FIRST_NUDGE_MS)
        while (!drawn && tries < 8) {
            holder.nudgeFrame()
            tries++
            delay(NEXT_NUDGE_MS)
        }
    }
    val onDrawnNow by rememberUpdatedState(onDrawn)
    val alpha by animateFloatAsState(if (drawn) 1f else 0f, tween(MvTheme.motion.ms(220), easing = MvTheme.motion.standard), label = "videoCoverAlpha")
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        // TextureView meregangkan video ke ukurannya, jadi ukurannya dibuat seukuran video yang menutupi kotak.
        val scale = max(maxWidth.value / stream.width, maxHeight.value / stream.height)
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    surfaceTextureListener =
                        VideoTexture(
                            holder,
                            onAvailable = { drawn = false },
                            onFrame = {
                                if (!drawn) {
                                    drawn = true
                                    onDrawnNow?.invoke()
                                }
                            },
                        )
                }
            },
            // JANGAN alpha 0 persis: TextureView hanya dibuatkan SurfaceTexture saat pertama DIGAMBAR, dan simpul beralpha 0 tidak
            // digambar. Akibatnya surface tak pernah tersedia, bingkai pertama tak pernah tergambar, [drawn] tak pernah true,
            // dan alpha tetap 0 (video tampak kosong padahal berputar).
            // Alpha minimum ~2% tak terlihat (tekstur masih kosong) tetapi cukup supaya view tetap digambar.
            modifier = Modifier.requiredSize((stream.width * scale).dp, (stream.height * scale).dp).alpha(alpha.coerceAtLeast(MIN_TEXTURE_ALPHA)),
        )
    }
}

/** Menyerahkan texture tampilan ke pemutar, dan baru membebaskannya setelah dekoder melepasnya. */
private class VideoTexture(
    private val holder: VideoCoverPlayer,
    private val onAvailable: () -> Unit,
    private val onFrame: () -> Unit,
) : TextureView.SurfaceTextureListener {
    override fun onSurfaceTextureAvailable(
        texture: SurfaceTexture,
        width: Int,
        height: Int,
    ) {
        onAvailable()
        holder.attach(texture)
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        holder.detach(texture) { texture.release() }
        // false: texture dibebaskan setelah dekoder melepasnya, bukan selagi masih menggambar ke sana.
        return false
    }

    override fun onSurfaceTextureSizeChanged(
        texture: SurfaceTexture,
        width: Int,
        height: Int,
    ) = Unit

    // Dipanggil di thread utama tiap bingkai baru sampai di texture ini; [onFrame] murah (hanya menyalakan penanda sekali).
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = onFrame()
}

/** Lihat komentar di [VideoCoverSurface]: alpha 0 mencegah TextureView mendapat surface. */
private const val MIN_TEXTURE_ALPHA = 0.02f
