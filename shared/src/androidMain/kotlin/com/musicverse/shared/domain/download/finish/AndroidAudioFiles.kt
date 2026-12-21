package com.musicverse.shared.domain.download.finish

import android.media.MediaMetadataRetriever
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Jalur relatif -> `File` di bawah [root], atau null bila tidak aman (`externalFile` legacy: tolak `..`, awalan `/`,
 * dan jalur kosong). Dipakai semua adaptor tahap akhir.
 */
internal fun resolveSafe(
    root: File,
    path: String?,
): File? {
    if (path.isNullOrEmpty() || path.contains("..") || path.startsWith("/")) return null
    return File(root, path)
}

/** [AudioFilePort] di atas `java.io` + `MediaMetadataRetriever` (`probeDuration` legacy). */
class AndroidAudioFiles(
    private val root: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AudioFilePort {
    override suspend fun sniff(path: String): AudioContainer? =
        withContext(io) {
            val file = resolveSafe(root, path)?.takeIf { it.isFile } ?: return@withContext null
            val header = ByteArray(SNIFF_HEADER_BYTES)
            val n =
                try {
                    FileInputStream(file).use { it.read(header) }
                } catch (e: IOException) {
                    return@withContext null
                }
            sniffAudioContainer(header, n)
        }

    override suspend fun sizeOf(path: String): Long =
        withContext(io) { resolveSafe(root, path)?.takeIf { it.isFile }?.length() ?: 0L }

    override suspend fun probeDurationSeconds(path: String): Double? =
        withContext(io) {
            val file = resolveSafe(root, path)?.takeIf { it.isFile } ?: return@withContext null
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(file.absolutePath)
                val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                if (ms == null || ms <= 0L) null else ms / 1000.0
            } catch (e: RuntimeException) {
                null
            } finally {
                try {
                    r.release()
                } catch (ignored: RuntimeException) {
                    // sudah lepas
                }
            }
        }

    override suspend fun deletePartFiles(path: String) {
        withContext(io) {
            val file = resolveSafe(root, path) ?: return@withContext
            for (f in listOf(file, File(file.path + ".meta"))) {
                if (f.exists() && !f.delete()) f.deleteOnExit()
            }
        }
    }
}
