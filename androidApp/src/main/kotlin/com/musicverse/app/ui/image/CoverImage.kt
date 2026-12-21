package com.musicverse.app.ui.image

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
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.domain.track.isSafeHttpUrl
import com.musicverse.shared.home.fallbackCover
import com.musicverse.shared.sync.remote.CoverFallbackResolver

/** Lama pudar-silang sampul (sebelumnya 500 ms; 220 ms seperti `CrossfadeArtwork` Metrolist); 0 bila kurangi-gerakan aktif. */
private const val CROSSFADE_MS = 220

/**
 * Rantai sampul cadangan (iTunes lalu Deezer). Diberikan sekali di akar aplikasi lewat `CompositionLocalProvider`;
 * null = tanpa cadangan (perilaku lama).
 */
val LocalCoverFallback = staticCompositionLocalOf<CoverFallbackResolver?> { null }

/**
 * Isi sampul yang memenuhi kotak induknya (legacy `CoverArt.tsx`): gradien + hiasan cadangan dari [seed] selalu
 * digambar di bawah, gambar jaringan (Coil, D21-15) memudar masuk di atasnya. [url] kosong, bukan http(s), atau gagal
 * dimuat = hanya gradien yang terlihat.
 *
 * Bila [title] dan [artist] diberikan dan [LocalCoverFallback] tersedia, sampul kosong/gagal dicari lewat iTunes lalu
 * Deezer (cara Auralys menambal sampul yang hilang). Dekoratif untuk TalkBack (baris/kartu sudah punya teks).
 *
 * Dipakai sebagai slot `image` di `MvCoverArt`/`MvShelfCard`/`MvHeroPlaylistCard`.
 */
@Composable
fun CoverImage(
    url: String?,
    seed: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    /** True hanya untuk alamat buatan aplikasi sendiri (`file://` sampul unduhan, `content://` folder Lokal); data jaringan tetap http(s) saja. */
    allowLocal: Boolean = false,
    title: String? = null,
    artist: String? = null,
) {
    val cover = remember(seed) { fallbackCover(seed) }
    val resolver = LocalCoverFallback.current
    var failed by remember(url) { mutableStateOf(false) }
    // Motif cadangan hanya perlu selama gambar belum tampil; setelah dimuat dibuang supaya tidak ada overdraw di tiap baris daftar.
    var loaded by remember(url) { mutableStateOf(false) }
    var fallbackUrl by remember(url, title, artist) { mutableStateOf<String?>(null) }
    val usable = isSafeHttpUrl(url) || (allowLocal && isLocalCoverUri(url))
    // Cadangan dicari bila sampul kosong/bukan alamat yang sah, atau gagal dimuat.
    val needFallback = resolver != null && !title.isNullOrBlank() && !artist.isNullOrBlank() && (!usable || failed)
    LaunchedEffect(needFallback, title, artist, url) {
        if (needFallback && fallbackUrl == null) fallbackUrl = resolver?.resolve(title.orEmpty(), artist.orEmpty())
    }
    val shown = if (needFallback) fallbackUrl else url
    Box(
        modifier =
            modifier
                .fillMaxSize()
                // Motif cadangan (mis. "Sun": lingkaran radius 42 di pusat y=66 dari kotak 100) meluber ke luar kotak;
                // tanpa klip, lengkungannya tampak menggantung di bawah sampul/hero.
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

/**
 * Hanya gambar jaringan (tanpa gradien cadangan): tidak menggambar apa pun bila [url] bukan http(s). Untuk lapisan
 * yang punya latar sendiri (latar buram banner). Dekoratif untuk TalkBack.
 */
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

/** Alamat sampul lokal buatan aplikasi: `file://` (sampul unduhan) atau `content://` (MediaStore/folder Lokal). */
fun isLocalCoverUri(url: String?): Boolean = url != null && (url.startsWith("file://") || url.startsWith("content://"))

/**
 * Sampul sebuah daftar lagu = sampul lagu PERTAMA yang punya gambar http(s) (bukan sekadar lagu pertama): bila lagu
 * pertama tanpa sampul, lagu berikutnya dipakai, supaya kartu/kepala playlist tidak jatuh ke ikon/gradien cadangan
 * padahal ada lagu bersampul. Semua kosong = null (gradien cadangan).
 */
fun firstSafeCover(covers: List<String>): String? = covers.firstOrNull { isSafeHttpUrl(it) }

fun firstCoverOf(tracks: List<com.musicverse.shared.domain.track.Track>): String? =
    tracks.firstNotNullOfOrNull { t -> t.coverUrl?.takeIf { isSafeHttpUrl(it) } }

/** Gambar buram murah: minta Coil memuat ukuran mini lalu rentangkan (interpolasi bilinear = kabut halus, tanpa RenderEffect). */
@Composable
fun SoftBackdrop(
    url: String?,
    modifier: Modifier = Modifier,
) {
    if (!com.musicverse.shared.domain.track.isSafeHttpUrl(url)) return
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
