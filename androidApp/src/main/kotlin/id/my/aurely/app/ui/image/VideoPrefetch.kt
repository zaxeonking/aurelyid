@file:OptIn(UnstableApi::class)

package id.my.aurely.app.ui.image

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

private const val CACHE_MAX_BYTES = 768L * 1024L * 1024L

internal const val PREFETCH_BLOCK_BYTES = 2L * 1024L * 1024L

private const val RETRIES = 3
private const val LENGTH_WAIT_MS = 5_000L

internal object VideoCache {
    @Volatile private var cache: SimpleCache? = null

    fun get(context: Context): SimpleCache =
        cache ?: synchronized(this) {
            cache ?: run {
                val app = context.applicationContext
                SimpleCache(File(app.cacheDir, "video-cache"), LeastRecentlyUsedCacheEvictor(CACHE_MAX_BYTES), StandaloneDatabaseProvider(app))
                    .also { cache = it }
            }
        }

    fun keyFor(url: String): String {
        val u = Uri.parse(url)
        val id = u.getQueryParameter("id")
        return if (!id.isNullOrEmpty()) "mvvideo:$id:${u.getQueryParameter("itag").orEmpty()}" else url
    }

    fun playerFactory(
        context: Context,
        upstream: DataSource.Factory,
    ): DataSource.Factory =
        CacheDataSource.Factory()
            .setCache(get(context))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
}

private fun contentLength(
    cache: SimpleCache,
    key: String,
): Long = cache.getContentMetadata(key).get(ContentMetadata.KEY_CONTENT_LENGTH, C.LENGTH_UNSET.toLong())

internal suspend fun prefetchWholeVideo(
    context: Context,
    url: String,
    upstream: DataSource.Factory,
    startFraction: Double?,
) = withContext(Dispatchers.IO) {
    val cache = VideoCache.get(context)
    val key = VideoCache.keyFor(url)
    val writerSource =
        CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_BLOCK_ON_CACHE or CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    var total = contentLength(cache, key)
    var waited = 0L
    while (total <= 0 && waited < LENGTH_WAIT_MS && isActive) {
        delay(250)
        waited += 250
        total = contentLength(cache, key)
    }
    val block = PREFETCH_BLOCK_BYTES
    val startByte =
        if (total > 0 && startFraction != null && startFraction > 0.0) {
            (((startFraction * total).toLong() - 4L * 1024L * 1024L).coerceAtLeast(0L) / block) * block
        } else {
            0L
        }

    var pos = startByte
    var wrapped = false
    while (isActive) {
        if (total > 0 && pos >= total) {
            if (startByte == 0L || wrapped) break
            pos = 0L
            wrapped = true
            continue
        }
        if (wrapped && pos >= startByte) break
        if (cache.cacheSpace > CACHE_MAX_BYTES / 100 * 95) break
        val len = if (total > 0) minOf(block, total - pos) else block
        if (len <= 0) break
        if (cache.isCached(key, pos, len)) {
            pos += len
            continue
        }
        val result = fetchBlock(writerSource, cache, url, key, pos, len)
        if (result == BlockResult.STOP) break
        if (total <= 0) {
            total = contentLength(cache, key)
            if (cache.getCachedBytes(key, pos, len) < len) break
        }
        pos += len
    }
}

private enum class BlockResult { OK, STOP }

private suspend fun fetchBlock(
    factory: CacheDataSource.Factory,
    cache: SimpleCache,
    url: String,
    key: String,
    pos: Long,
    len: Long,
): BlockResult {
    for (attempt in 1..RETRIES) {
        try {
            val spec = DataSpec.Builder().setUri(url).setKey(key).setPosition(pos).setLength(len).build()
            val writer = CacheWriter(factory.createDataSource(), spec, null, null)
            runInterruptible(Dispatchers.IO) { writer.cache() }
            return BlockResult.OK
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            coroutineContext.ensureActive()
            if (e.responseCode in setOf(401, 403, 410, 416)) return BlockResult.STOP
            if (attempt == RETRIES) return BlockResult.STOP
            delay(1_000L * attempt)
        } catch (e: IOException) {
            coroutineContext.ensureActive()
            if (attempt == RETRIES) return BlockResult.STOP
            delay(1_000L * attempt)
        }
    }
    return BlockResult.STOP
}
