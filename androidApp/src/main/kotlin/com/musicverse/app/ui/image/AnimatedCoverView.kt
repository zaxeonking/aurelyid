package com.musicverse.app.ui.image

import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.animatedcover.AnimatedCover
import com.musicverse.shared.animatedcover.AnimatedCoverRepository
import com.musicverse.shared.animatedcover.MusicVideoFinder
import kotlinx.coroutines.delay

/** Pencari sampul bergerak; null = fitur tidak tersedia. Diberikan sekali di akar. */
val LocalAnimatedCovers = staticCompositionLocalOf<AnimatedCoverRepository?> { null }

/** Pencari video klip resmi untuk lagu biasa (mode Video di pemutar penuh); null = tidak tersedia. Diberikan sekali di akar. */
val LocalMusicVideoFinder = staticCompositionLocalOf<MusicVideoFinder?> { null }

/** Canvas baru dibuatkan dekoder setelah menetap selama ini, supaya canvas yang cuma terlihat sekilas tidak membuang dekoder. */
internal const val CANVAS_SETTLE_MS = 700L

/**
 * Lapisan sampul bergerak di atas [CoverImage]: tidak menggambar apa pun sampai video punya bingkai pertama, jadi
 * sampul diam tetap terlihat saat mencari/memuat atau bila lagu tidak punya sampul bergerak. Hanya satu pemutar
 * (pasang di pemutar penuh, bukan di mini/disc). Mati bila saklar mati, "kurangi gerakan" aktif, atau hasil kosong.
 */
@Composable
fun AnimatedCoverLayer(
    title: String,
    artist: String,
    album: String,
    modifier: Modifier = Modifier.fillMaxSize(),
    durationSec: Int? = null,
    spotifyUrl: String? = null,
    /** Canvas ikut berhenti bersama lagu (hemat baterai); dibaca sebagai lambda supaya jeda/putar tidak mengomposisi ulang. */
    isPlaying: () -> Boolean = { true },
) {
    val cover = rememberAnimatedCover(title, artist, album, durationSec, spotifyUrl) ?: return
    LoopingVideo(cover.videoUrl, cover.fallbackUrl, isPlaying, modifier, fit = false)
}

/**
 * Sampul bergerak (Canvas Spotify / Apple Music) untuk lagu ini, atau null (belum ketemu, tidak ada, fitur mati, atau
 * "kurangi gerakan" aktif). Hasil disimpan di HP ([AnimatedCoverLookupStore]): lagu yang pernah dilihat tidak menanyai
 * sumber lagi setiap aplikasi dibuka.
 */
@Composable
fun rememberAnimatedCover(
    title: String,
    artist: String,
    album: String,
    durationSec: Int? = null,
    spotifyUrl: String? = null,
    repository: AnimatedCoverRepository? = null,
): AnimatedCover? {
    // Pemutar penuh meminta URL sebelum CompositionLocalProvider di AppRoot; injeksi eksplisit memastikan repo tidak null.
    val repo = repository ?: LocalAnimatedCovers.current
    val enabled = !MvTheme.motion.reduce && com.musicverse.app.designsystem.MvPerf.movingCovers
    val context = LocalContext.current.applicationContext
    // Hasil dicap dengan kunci lagunya: begitu lagu berganti, produceState baru menimpa nilai lama SETELAH satu frame, dan
    // dalam frame itu Canvas lagu SEBELUMNYA terbaca sebagai milik lagu baru (sampul baru sempat memakai klip lama). Cap
    // ini membuang hasil yang bukan milik lagu sekarang.
    val lookupKey = remember(title, artist, album, durationSec) { AnimatedCoverLookupStore.keyFor(title, artist, album, durationSec) }
    val found by produceState<Pair<String, AnimatedCover?>?>(null, title, artist, album, repo, enabled) {
        value = null
        if (!enabled || repo == null || title.isBlank()) return@produceState
        val known = AnimatedCoverLookupStore.find(context, lookupKey)
        if (known != null) {
            value = lookupKey to known.cover
            return@produceState
        }
        val result = repo.find(title, artist, album, durationSec, spotifyUrl)
        AnimatedCoverLookupStore.keep(context, lookupKey, result)
        value = lookupKey to result
    }
    return found?.takeIf { it.first == lookupKey }?.second
}

/**
 * URL sampul bergerak untuk lagu ini, atau null. Diangkat ke atas supaya pemutar penuh bisa menggelar klipnya
 * selebar layar ([AnimatedCoverStage]).
 */
@Composable
fun rememberAnimatedCoverUrl(
    title: String,
    artist: String,
    album: String,
    durationSec: Int? = null,
    spotifyUrl: String? = null,
    repository: AnimatedCoverRepository? = null,
): String? = rememberAnimatedCover(title, artist, album, durationSec, spotifyUrl, repository)?.videoUrl

/**
 * Klip sampul bergerak mengisi kotak ([modifier]) tanpa pangkas bentuk; [onFirstFrame] dipanggil saat bingkai pertama tampil.
 * [fallbackUrl] dicoba bila [url] galat; [isPlaying] menghentikan klip saat lagu dijeda; [fit] menampilkan seluruh gambar
 * dengan ruang di sekelilingnya, bukan memangkas tengah.
 */
@Composable
fun AnimatedCoverStage(
    url: String,
    modifier: Modifier = Modifier.fillMaxSize(),
    onFirstFrame: () -> Unit = {},
    fallbackUrl: String? = null,
    isPlaying: () -> Boolean = { true },
    fit: Boolean = false,
    settleMs: Long = CANVAS_SETTLE_MS,
) = LoopingVideo(url, fallbackUrl, isPlaying, modifier, fit, onFirstFrame, settleMs)

@Composable
private fun LoopingVideo(
    url: String,
    fallbackUrl: String?,
    isPlaying: () -> Boolean,
    modifier: Modifier,
    fit: Boolean,
    onFirstFrame: () -> Unit = {},
    settleMs: Long = CANVAS_SETTLE_MS,
) {
    // Jangan buat dekoder untuk Canvas yang hanya terlihat sesaat saat transisi/scroll.
    val settled by produceState(initialValue = false, url) {
        value = false
        if (settleMs > 0L) delay(settleMs)
        value = true
    }
    // Dekoder dan texture dilepas selama aplikasi di latar, supaya codec dan buffer GL kembali nol.
    val started = rememberAppStarted()
    if (settled && started) LoopingVideoPlayer(url, fallbackUrl, isPlaying, modifier, fit, onFirstFrame)
}

@Composable
private fun LoopingVideoPlayer(
    url: String,
    fallbackUrl: String?,
    isPlaying: () -> Boolean,
    modifier: Modifier,
    fit: Boolean,
    onFirstFrame: () -> Unit,
) {
    val context = LocalContext.current
    val firstFrame by rememberUpdatedState(onFirstFrame)
    val playing by rememberUpdatedState(isPlaying)
    val fallback = fallbackUrl?.takeIf { it.isNotBlank() && it != url }
    var currentUrl by remember(url) { mutableStateOf(url) }
    var shown by remember(url) { mutableStateOf(false) }
    var videoW by remember(url) { mutableFloatStateOf(0f) }
    var videoH by remember(url) { mutableFloatStateOf(0f) }
    // Penghemat data menahan canvas di versi ringan walau yang paling tajam tersedia.
    val bestQuality = remember { !isDataSaverActive(context) }

    // Kejadian dari thread canvas tiba di thread utama; galat pada tautan utama berpindah ke tautan cadangan.
    val events =
        remember(url) {
            object : CanvasEvents {
                override fun onFirstFrame() {
                    shown = true
                    firstFrame()
                }

                override fun onVideoSize(
                    width: Int,
                    height: Int,
                    pixelRatio: Float,
                ) {
                    videoW = width * pixelRatio
                    videoH = height.toFloat()
                }

                override fun onError() {
                    val next = if (currentUrl == url) fallback else null
                    if (next != null) {
                        shown = false
                        currentUrl = next
                    }
                }
            }
        }

    // Texture hidup lebih lama daripada sesi: tautan cadangan menggambar ke tampilan yang sama.
    val texture = remember { CanvasTexture() }
    val session =
        remember(url) {
            CanvasVideoSession(context, CanvasVideoCache.mediaSourceFactory(context), playing = true, bestQuality = bestQuality, events = events)
                .also { texture.session = it }
        }
    DisposableEffect(session) { onDispose { session.release() } }

    LaunchedEffect(currentUrl, session) { session.load(currentUrl) }
    // Lagu dijeda = klip berhenti. snapshotFlow membaca lambda tanpa mengomposisi ulang.
    LaunchedEffect(session) { snapshotFlow { playing() }.collect { session.setPlaying(it) } }

    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(MvTheme.motion.ms(220), easing = MvTheme.motion.standard), label = "animatedCoverAlpha")
    // TextureView meregangkan video ke ukurannya, jadi ukurannya dibuat seukuran video yang MENUTUPI kotak (pangkas
    // tengah): Canvas Spotify tegak 9:16 mengisi sampul persegi tanpa gepeng; video persegi Apple tetap pas.
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        val sized = videoW > 0f && videoH > 0f
        val scale =
            if (sized) {
                val sx = maxWidth.value / videoW
                val sy = maxHeight.value / videoH
                if (fit) minOf(sx, sy) else maxOf(sx, sy)
            } else {
                1f
            }
        val sizeModifier = if (sized) Modifier.requiredSize((videoW * scale).dp, (videoH * scale).dp) else Modifier.fillMaxSize()
        AndroidView(
            factory = { ctx -> TextureView(ctx).apply { surfaceTextureListener = texture } },
            modifier = sizeModifier.alpha(alpha),
        )
    }
}

/** Apakah aplikasi sedang terlihat (STARTED); false = di latar. */
@Composable
internal fun rememberAppStarted(): Boolean {
    val view = LocalView.current
    var started by remember { mutableStateOf(true) }
    DisposableEffect(view) {
        val owner: LifecycleOwner? = view.findViewTreeLifecycleOwner()
        started = owner?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) ?: true
        val observer =
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    started = true
                }

                override fun onStop(owner: LifecycleOwner) {
                    started = false
                }
            }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    return started
}
