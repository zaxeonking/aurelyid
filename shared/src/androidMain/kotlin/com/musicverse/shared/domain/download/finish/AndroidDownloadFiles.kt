package com.musicverse.shared.domain.download.finish

import com.musicverse.shared.domain.download.audioFileBaseName
import com.musicverse.shared.domain.download.index.DownloadFilesPort
import com.musicverse.shared.domain.download.transfer.DownloadLayout
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [DownloadFilesPort] di atas `java.io`; [root] = `getExternalFilesDir(null)`. Hanya berkas biasa yang namanya audio
 * polos yang dilaporkan. Folder `download/` tak ada atau tak terbaca = null (entri dipertahankan, seperti `readdir`
 * yang melempar di legacy). Jurnal ditulis lewat `.tmp` lalu diganti atomik, sama dengan penyelesai 16.5.
 */
class AndroidDownloadFiles(
    private val root: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : DownloadFilesPort {
    override suspend fun listAudioFiles(): Map<String, Long?>? =
        withContext(io) {
            val dir = File(root, DownloadLayout.DOWNLOAD_DIR)
            if (!dir.isDirectory) return@withContext null
            val listed = dir.listFiles() ?: return@withContext null
            listed
                .filter { it.isFile && audioFileBaseName(it.name) != null }
                .associate { it.name to (it.length() as Long?) }
        }

    override suspend fun readMeta(key: String): String? =
        withContext(io) {
            val file = DownloadLayout.metaPath(key)?.let { resolveSafe(root, it) }?.takeIf { it.isFile }
            try {
                file?.readText(Charsets.UTF_8)
            } catch (e: IOException) {
                null
            }
        }

    override suspend fun writeMeta(
        key: String,
        json: String,
    ): Boolean =
        withContext(io) {
            val file = DownloadLayout.metaPath(key)?.let { resolveSafe(root, it) } ?: return@withContext false
            try {
                file.parentFile?.mkdirs()
                val tmp = File(file.path + ".tmp")
                FileOutputStream(tmp).use { it.write(json.toByteArray(Charsets.UTF_8)) }
                moveReplace(tmp, file)
                true
            } catch (e: IOException) {
                false // jurnal hanya cadangan; indeks utama tetap ada
            }
        }
}
