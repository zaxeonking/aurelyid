package com.musicverse.app.ui.image

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.gif.repeatCount
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size
import coil3.toUri
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.shared.domain.track.isSafeHttpUrl
import androidx.compose.ui.res.stringResource
import com.musicverse.app.R

/**
 * Alamat foto profil Google yang pas untuk avatar. Foto akun Google biasanya `...=s96-c`; ukuran diganti ke
 * [px] persegi supaya tidak mengunduh gambar besar. URL lain dikembalikan apa adanya.
 */
internal fun avatarThumbUrl(
    url: String?,
    px: Int,
    animated: Boolean = false,
): String? {
    val raw = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    // `rwa` = minta WebP animasi bila foto aslinya bergerak (parameter CDN Google tak resmi; foto diam tetap diam).
    val suffix = if (animated) "-rwa" else ""
    return AVATAR_GOOGLE_SIZED.matchEntire(raw)?.let { "${it.groupValues[1]}=s$px-c$suffix" } ?: raw
}

/** WebP animasi hanya bisa didekode ImageDecoder sistem (API 28+). */
private val AnimatedAvatarSupported = android.os.Build.VERSION.SDK_INT >= 28

private val AVATAR_GOOGLE_SIZED =
    Regex("""^(https://[a-z0-9-]+\.googleusercontent\.com/[^?=]+)=s\d+(?:-[a-z0-9]+)*$""")

private fun avatarRequest(
    context: PlatformContext,
    url: String,
    px: Int,
    fadeMs: Int = 0,
    reduceMotion: Boolean = false,
): ImageRequest =
    ImageRequest
        .Builder(context)
        // coil3.Uri, bukan String: melewati OfflineCoverInterceptor (khusus sampul, unduh 544px + simpan offline).
        .data(url.toUri())
        .size(Size(px, px))
        .memoryCacheKey(url)
        .diskCacheKey(url)
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.ENABLED)
        .crossfade(fadeMs)
        .apply { if (reduceMotion) repeatCount(0) }
        .build()

/**
 * Foto kustom dari berkas lokal (bisa GIF/WebP bergerak). Tanpa cache jaringan; ukuran target dibatasi supaya
 * dekoder animasi tidak membuat frame sebesar aslinya. [reduceMotion] = animasi diputar sekali lalu berhenti.
 */
private fun localAvatarRequest(
    context: PlatformContext,
    fileUri: String,
    px: Int,
    fadeMs: Int,
    reduceMotion: Boolean,
): ImageRequest =
    ImageRequest
        .Builder(context)
        .data(fileUri.toUri())
        .size(Size(px, px))
        .memoryCacheKey(fileUri)
        .crossfade(fadeMs)
        .apply { if (reduceMotion) repeatCount(0) }
        .build()

/** Panaskan cache avatar di latar belakang (aman dipanggil berulang; URL tak sah diabaikan). */
fun prefetchProfileAvatar(
    context: PlatformContext,
    photoUrl: String?,
    sizePx: Int = 288,
) {
    val url = avatarThumbUrl(photoUrl, sizePx, AnimatedAvatarSupported)?.takeIf { isSafeHttpUrl(it) } ?: return
    SingletonImageLoader.get(context).enqueue(avatarRequest(context, url, sizePx))
}

/**
 * Avatar akun: inisial langsung tampil (tanpa menunggu jaringan), foto memudar masuk di atasnya setelah dimuat
 * di latar belakang. Gagal dimuat = inisial tetap terlihat. Cache mengikuti URL, jadi foto baru otomatis
 * menggantikan yang lama.
 */
@Composable
fun ProfileAvatar(
    photoUrl: String?,
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 88.dp,
    description: String = stringResource(R.string.acct_profile_photo),
    /** `file://` foto kustom pilihan pengguna (GIF/WebP animasi didukung); bila ada, menggantikan [photoUrl]. */
    localUri: String? = null,
    shape: Shape = CircleShape,
) {
    val c = MvTheme.colors
    val px = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(1)
    // Bucket 96/192/288/384 agar variasi densitas tidak membuat URL berbeda-beda.
    val bucket = ((px + 95) / 96 * 96).coerceIn(96, 384)
    // Foto Google bergerak: minta varian animasi dulu; bila gagal (CDN menolak / tak terdekode), ulangi dengan foto diam.
    var animFailed by remember(photoUrl) { mutableStateOf(false) }
    val wantAnimated = AnimatedAvatarSupported && !animFailed
    val plainUrl = remember(photoUrl, bucket) { avatarThumbUrl(photoUrl, bucket)?.takeIf { isSafeHttpUrl(it) } }
    val url = remember(photoUrl, bucket, wantAnimated) { avatarThumbUrl(photoUrl, bucket, wantAnimated)?.takeIf { isSafeHttpUrl(it) } }
    var failed by remember(url) { mutableStateOf(false) }
    val context = LocalPlatformContext.current
    val fade = MvTheme.motion.ms(200)
    val reduce = MvTheme.motion.ms(1) == 0
    var localFailed by remember(localUri) { mutableStateOf(false) }
    val useLocal = !localUri.isNullOrBlank() && !localFailed
    val request =
        remember(url, bucket, fade, localUri, useLocal, reduce) {
            if (useLocal) {
                localAvatarRequest(context, localUri.orEmpty(), bucket, fade, reduce)
            } else {
                url?.let { avatarRequest(context, it, bucket, fade, reduce) }
            }
        }

    Box(
        modifier =
            modifier
                .size(size)
                .clip(shape)
                .mvSurface(MvSurfaceRole.Raised, shape)
                .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            name.trim().firstOrNull()?.uppercase() ?: "M",
            style = MvTheme.type.pageTitle.copy(color = c.accent),
        )
        if (request != null && !failed) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
                onError = {
                    when {
                        useLocal -> localFailed = true
                        url != plainUrl -> animFailed = true
                        else -> failed = true
                    }
                },
            )
        }
    }
}
