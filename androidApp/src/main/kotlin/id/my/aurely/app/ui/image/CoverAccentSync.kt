package id.my.aurely.app.ui.image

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
import id.my.aurely.shared.domain.track.isSafeHttpUrl
import id.my.aurely.shared.theme.CoverAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SAMPLE = 32
private const val CACHE_MAX = 60

private val accentCache =
    object : LinkedHashMap<String, String>(CACHE_MAX, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > CACHE_MAX
    }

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

fun cachedCoverAccent(coverUrl: String?): String? = coverUrl?.let { u -> synchronized(accentCache) { accentCache[u] } }
