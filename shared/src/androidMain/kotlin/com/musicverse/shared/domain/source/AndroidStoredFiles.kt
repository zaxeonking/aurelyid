package com.musicverse.shared.domain.source

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import com.musicverse.shared.data.source.DeviceFiles
import com.musicverse.shared.data.source.StoredFileState
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.finish.resolveSafe
import com.musicverse.shared.domain.download.transfer.DownloadLayout
import com.musicverse.shared.domain.track.isValidLocalId
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [DeviceFiles] di atas `java.io` dan MediaStore. [root] = `getExternalFilesDir(null)` (sama dengan
 * `AndroidDownloadFiles`). Padanan `Filesystem.stat` + `srcFor` (unduhan) dan `localAudioUri` (lagu lokal) legacy.
 *
 * Berkas tidak ada hanya dilaporkan [StoredFileState.Missing] bila folder data aplikasi sendiri terbaca (penyimpanan
 * siap); selain itu [StoredFileState.Unavailable], supaya SD/penyimpanan yang belum siap tidak menghapus indeks.
 */
class AndroidStoredFiles(
    private val root: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : DeviceFiles {
    override suspend fun downloadedAudio(fileName: String): StoredFileState =
        withContext(io) {
            val path = DownloadLayout.audioPath(fileName)
            val file = resolveSafe(root, path) ?: return@withContext StoredFileState.Missing
            try {
                when {
                    file.isFile -> StoredFileState.Present(Uri.fromFile(file).toString(), file.length())
                    root.isDirectory -> StoredFileState.Missing
                    else -> StoredFileState.Unavailable
                }
            } catch (e: SecurityException) {
                StoredFileState.Unavailable
            }
        }

    override fun localAudioUri(id: String): String? {
        if (!isValidLocalId(id)) return null
        val numeric = id.toLongOrNull() ?: return null
        return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, numeric).toString()
    }
}

/**
 * Menghapus SEMUA berkas satu unduhan (audio, sampul, lirik, jurnal meta; padanan `filesOf` + `removeDownloads`
 * legacy). Dipakai sebagai `discardFiles` [com.musicverse.shared.data.source.DeviceStoredAudio]: berkas rusak yang
 * hanya dibuang dari indeks akan DIPULIHKAN lagi oleh `DownloadIndexSync` saat peluncuran berikutnya (jurnal meta
 * masih ada), jadi berkasnya harus ikut dihapus. Usaha terbaik: gagal menghapus satu berkas tidak menghentikan
 * yang lain.
 */
class AndroidDownloadDiscarder(
    private val root: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun discard(item: Download) {
        val metaPath = DownloadLayout.metaPath(item.key)
        val paths =
            listOfNotNull(
                DownloadLayout.audioPath(item.fileName),
                item.coverFileName?.let { DownloadLayout.coverPath(it) },
                metaPath,
                metaPath?.let { "${DownloadLayout.LYRICS_DIR}/${item.key}.json" },
            )
        withContext(io) {
            for (path in paths) {
                try {
                    resolveSafe(root, path)?.takeIf { it.isFile }?.delete()
                } catch (e: SecurityException) {
                    // lanjut ke berkas berikutnya
                }
            }
        }
    }
}
