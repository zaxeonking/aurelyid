package com.musicverse.shared.domain.download.finish

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val COVER_TIMEOUT_MS = 15_000
private const val COVER_MAX_BYTES = 8 * 1024 * 1024
private const val COVER_MIN_BYTES = 64

/** [CoverPort] di atas `HttpURLConnection` (`DownloadQueue.downloadCover` **[K]**): 15 dtk, maks. 8 MB, JPEG/PNG. */
class AndroidCoverStore(
    private val root: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : CoverPort {
    override suspend fun save(
        url: String,
        path: String,
    ): Boolean =
        withContext(io) {
            val dest = resolveSafe(root, path) ?: return@withContext false
            val tmp = File(dest.path + ".tmp")
            var c: HttpURLConnection? = null
            try {
                dest.parentFile?.mkdirs()
                c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = COVER_TIMEOUT_MS
                c.readTimeout = COVER_TIMEOUT_MS
                c.instanceFollowRedirects = true
                if (c.responseCode != 200) return@withContext false
                val buf = ByteArrayOutputStream()
                c.inputStream.use { input ->
                    val chunk = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(chunk)
                        if (n <= 0) break
                        buf.write(chunk, 0, n)
                        if (buf.size() > COVER_MAX_BYTES) return@withContext false
                    }
                }
                val bytes = buf.toByteArray()
                if (bytes.size < COVER_MIN_BYTES || sniffImageMime(bytes) == null) return@withContext false
                FileOutputStream(tmp).use { it.write(bytes) }
                moveReplace(tmp, dest)
                true
            } catch (e: Exception) {
                false
            } finally {
                c?.disconnect()
                if (tmp.exists() && !tmp.delete()) tmp.deleteOnExit()
            }
        }
}
