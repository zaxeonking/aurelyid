package id.my.aurely.app.ui.image

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.shared.domain.track.isSafeHttpUrl
import id.my.aurely.shared.home.fallbackCover
import id.my.aurely.shared.sync.remote.CoverFallbackResolver

private const val CROSSFADE_MS = 220

val LocalCoverFallback = staticCompositionLocalOf<CoverFallbackResolver?> { null }

@Composable
fun CoverImage(
    url: String?,
    seed: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    allowLocal: Boolean = false,
    title: String? = null,
    artist: String? = null,
) {
    val cover = remember(seed) { fallbackCover(seed) }
    val resolver = LocalCoverFallback.current
    var failed by remember(url) { mutableStateOf(false) }
    var loaded by remember(url) { mutableStateOf(false) }
    var fallbackUrl by remember(url, title, artist) { mutableStateOf<String?>(null) }
    val usable = isSafeHttpUrl(url) || (allowLocal && isLocalCoverUri(url))
    val needFallback = resolver != null && !title.isNullOrBlank() && !artist.isNullOrBlank() && (!usable || failed)
    LaunchedEffect(needFallback, title, artist, url) {
        if (needFallback && fallbackUrl == null) fallbackUrl = resolver?.resolve(title.orEmpty(), artist.orEmpty())
    }
    val shown = if (needFallback) fallbackUrl else url
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .clipToBounds()
                .background(
                    Brush.linearGradient(listOf(cover.from.toComposeColor(), cover.to.toComposeColor())),
                )
                .clearAndSetSemantics { },
    ) {
        if (!loaded) Canvas(Modifier.fillMaxSize()) { drawCoverMotif(cover.shape) }
        RemoteImage(
            shown,
            Modifier.fillMaxSize(),
            contentScale,
            allowLocal && !needFallback,
            onError = { if (!needFallback) failed = true },
            onSuccess = { loaded = true },
        )
    }
}

@Composable
fun RemoteImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    allowLocal: Boolean = false,
    onError: (() -> Unit)? = null,
    onSuccess: (() -> Unit)? = null,
) {
    if (!isSafeHttpUrl(url) && !(allowLocal && isLocalCoverUri(url))) return
    val fade = MvTheme.motion.ms(CROSSFADE_MS)
    val context = LocalPlatformContext.current
    val request =
        remember(url, fade) {
            ImageRequest.Builder(context).data(url).crossfade(fade).build()
        }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = contentScale,
        modifier = modifier,
        onError = { onError?.invoke() },
        onSuccess = { onSuccess?.invoke() },
    )
}

fun isLocalCoverUri(url: String?): Boolean = url != null && (url.startsWith("file://") || url.startsWith("content://"))

fun firstSafeCover(covers: List<String>): String? = covers.firstOrNull { isSafeHttpUrl(it) }

fun firstCoverOf(tracks: List<id.my.aurely.shared.domain.track.Track>): String? =
    tracks.firstNotNullOfOrNull { t -> t.coverUrl?.takeIf { isSafeHttpUrl(it) } }

@Composable
fun SoftBackdrop(
    url: String?,
    modifier: Modifier = Modifier,
) {
    if (!id.my.aurely.shared.domain.track.isSafeHttpUrl(url)) return
    val context = coil3.compose.LocalPlatformContext.current
    val request =
        remember(url) {
            coil3.request.ImageRequest.Builder(context).data(url).size(32, 32).build()
        }
    coil3.compose.AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = modifier,
    )
}
