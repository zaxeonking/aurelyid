package com.musicverse.app.ui.image

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.musicverse.shared.domain.track.isSafeHttpUrl
import com.musicverse.shared.theme.CoverAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SAMPLE = 32
private const val CACHE_MAX = 60

/** Cache per URL (legacy `useCoverGlow`): hasil null (sampul tak terbaca) tidak disimpan, supaya dicoba lagi. */
private val accentCache =
    object : LinkedHashMap<String, String>(CACHE_MAX, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > CACHE_MAX
    }

/**
 * "Aksen ikut sampul": membaca warna dominan sampul lagu aktif lalu memberikannya ke [onAccent] (hex `#RRGGBB`).
 * [enabled] mati, tidak ada lagu, atau sampul gagal dibaca = [onAccent] menerima null (aksen tema yang dipakai).
 * Pasang sekali di akar; padanan `ThemeAccentSync.tsx` legacy.
 */
@Composable
fun CoverAccentSync(
    coverUrl: String?,
    enabled: Boolean,
    onAccent: (String?) -> Unit,
) {
    val context = LocalContext.current
    val report by rememberUpdatedState(onAccent)
    LaunchedEffect(coverUrl, enabled) {
        if (!enabled || !isSafeHttpUrl(coverUrl)) return@LaunchedEffect report(null)
        val url = coverUrl ?: return@LaunchedEffect report(null)
        synchronized(accentCache) { accentCache[url] }?.let { return@LaunchedEffect report(it) }
        val hex =
            withContext(Dispatchers.Default) {
                runCatching {
                    val request = ImageRequest.Builder(context).data(url).size(SAMPLE, SAMPLE).allowHardware(false).build()
                    val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                    val bmp = result?.image?.toBitmap(SAMPLE, SAMPLE)
                    bmp?.let {
                        val px = IntArray(it.width * it.height)
                        it.getPixels(px, 0, it.width, 0, 0, it.width, it.height)
                        CoverAccent.accentHex(px)
                    }
                }.getOrNull()
            }
        if (hex != null) synchronized(accentCache) { accentCache[url] = hex }
        report(hex)
    }
}

/**
 * Warna aksen sampul yang SUDAH ada di cache (tanpa memuat apa pun), atau null. Dibaca langsung saat komposisi pertama supaya
 * kartu/lapisan yang baru dibuat ulang (mini player sesudah pemutar penuh menutup) tidak mulai dari warna bawaan tema lalu
 * berpindah ke warna sampul satu frame kemudian (itu yang tampak sebagai kedip aksen).
 */
fun cachedCoverAccent(coverUrl: String?): String? = coverUrl?.let { u -> synchronized(accentCache) { accentCache[u] } }
