package id.my.aurely.shared.domain.source

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import id.my.aurely.shared.data.source.DeviceFiles
import id.my.aurely.shared.data.source.StoredFileState
import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.finish.resolveSafe
import id.my.aurely.shared.domain.download.transfer.DownloadLayout
import id.my.aurely.shared.domain.track.isValidLocalId
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
                }
            }
        }
    }
}
