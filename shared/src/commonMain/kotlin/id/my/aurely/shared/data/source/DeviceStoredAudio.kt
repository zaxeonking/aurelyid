package id.my.aurely.shared.data.source

import id.my.aurely.shared.domain.audio.ResolvedAudio
import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.LocalTrack
import id.my.aurely.shared.domain.download.downloadKeyOf
import id.my.aurely.shared.domain.download.isCorruptDownloadFile
import id.my.aurely.shared.domain.repository.DownloadRepository
import id.my.aurely.shared.domain.source.StoredAudioLookup
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.localIdOf
import kotlinx.coroutines.flow.first

sealed interface StoredFileState {
    data class Present(
        val uri: String,
        val sizeBytes: Long,
    ) : StoredFileState

    data object Missing : StoredFileState

    data object Unavailable : StoredFileState
}

interface DeviceFiles {
    suspend fun downloadedAudio(fileName: String): StoredFileState

    fun localAudioUri(id: String): String?
}

class DeviceStoredAudio(
    private val downloads: DownloadRepository,
    private val files: DeviceFiles,
    private val findLocal: suspend (id: String) -> LocalTrack?,
    private val discardFiles: suspend (Download) -> Unit = {},
) : StoredAudioLookup {
    override suspend fun local(track: Track): ResolvedAudio? {
        val id = localIdOf(track.externalUrl) ?: return null
        findLocal(id) ?: return null
        return files.localAudioUri(id)?.let(::offlineAudio)
    }

    override suspend fun downloaded(track: Track): ResolvedAudio? {
        val key = downloadKeyOf(track)
        val item = downloads.downloads().first().firstOrNull { it.key == key } ?: return null
        return when (val state = files.downloadedAudio(item.fileName)) {
            StoredFileState.Unavailable -> null
            StoredFileState.Missing -> {
                dropFromIndex(key)
                null
            }
            is StoredFileState.Present -> {
                val expected = track.durationSeconds?.takeIf { it > 0 } ?: item.track.durationSeconds
                if (isCorruptDownloadFile(state.sizeBytes, expected)) {
                    dropFromIndex(key)
                    discardFiles(item)
                    null
                } else {
                    offlineAudio(state.uri)
                }
            }
        }
    }

    private suspend fun dropFromIndex(key: String) {
        downloads.removeDownloads(setOf(key))
    }

    private fun offlineAudio(uri: String): ResolvedAudio =
        ResolvedAudio(
            streamUrl = uri,
            source = null,
            loudnessDb = null,
            probedDurationSeconds = null,
            manualPick = false,
            handoff = null,
        )
}
