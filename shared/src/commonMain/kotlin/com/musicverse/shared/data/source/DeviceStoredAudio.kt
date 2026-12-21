package com.musicverse.shared.data.source

import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.LocalTrack
import com.musicverse.shared.domain.download.downloadKeyOf
import com.musicverse.shared.domain.download.isCorruptDownloadFile
import com.musicverse.shared.domain.repository.DownloadRepository
import com.musicverse.shared.domain.source.StoredAudioLookup
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.localIdOf
import kotlinx.coroutines.flow.first

/** Keadaan berkas unduhan di perangkat. */
sealed interface StoredFileState {
    /** Ada; [uri] bisa dimuat mesin pemutar, [sizeBytes] ukuran sebenarnya. */
    data class Present(
        val uri: String,
        val sizeBytes: Long,
    ) : StoredFileState

    /** Berkas (atau folder unduhan) memang tidak ada: entri indeks boleh dibuang. */
    data object Missing : StoredFileState

    /** Gangguan sesaat (penyimpanan belum siap, izin): JANGAN menghapus apa pun. */
    data object Unavailable : StoredFileState
}

/** Akses berkas perangkat untuk [DeviceStoredAudio]; implementasi Android di `AndroidStoredFiles`. */
interface DeviceFiles {
    suspend fun downloadedAudio(fileName: String): StoredFileState

    /** URI putar lagu lokal [id] (id sudah divalidasi angka); null bila platform tidak punya. */
    fun localAudioUri(id: String): String?
}

/**
 * [StoredAudioLookup] di atas indeks unduhan (Fase 16), folder Lokal, dan [DeviceFiles]. Padanan
 * `resolveLocalPlayback` dan `resolveOfflinePlayback` legacy.
 *
 * Unduhan: dicari lewat [downloadKeyOf]. Berkas tidak ada = entri indeks dibuang (hanya bila memang tidak ada, bukan
 * gangguan sesaat). Berkas jelas rusak/cuplikan ([isCorruptDownloadFile]) = entri dibuang dan [discardFiles] dipanggil
 * supaya berkasnya ikut dihapus; lagu lalu diambil dari internet. Hasilnya tanpa [ResolvedAudio.source] (offline).
 */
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

    /** Gagal menulis indeks bukan alasan menggagalkan pemutaran: lagu tetap diambil dari internet. */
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
