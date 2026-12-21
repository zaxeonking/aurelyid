package com.musicverse.app.download

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.repository.DownloadRepository

/**
 * Menghapus unduhan sepenuhnya (Fase 24.4; PAR-DL-04 "Hapus unduhan <judul>", PAR-DL-05): lepas dari indeks lalu hapus
 * SEMUA berkasnya (audio, sampul, lirik, jurnal meta). Berkas wajib ikut dihapus: unduhan yang hanya dibuang dari indeks
 * dipulihkan lagi oleh `DownloadIndexSync` saat peluncuran berikutnya (alasan yang sama dengan `AndroidDownloadDiscarder`).
 * Playlist yang memuat lagunya TIDAK disentuh ("Playlist ... tetap ada dan lagunya bisa diunduh lagi").
 */
class DownloadEraser(
    private val repository: DownloadRepository,
    private val discard: suspend (Download) -> Unit,
    /** Hapus video offline episode (`OfflineVideoStore.removeForKey`); parameter = kunci unduhan. */
    private val discardVideo: (String) -> Unit = {},
) {
    /** Jumlah unduhan yang dihapus; null bila repositori menolak (indeks tidak berubah, berkas tidak disentuh). */
    suspend fun erase(keys: Set<String>): Int? {
        if (keys.isEmpty()) return 0
        return when (val removed = repository.removeDownloads(keys)) {
            is Outcome.Err -> null
            is Outcome.Ok -> {
                removed.value.forEach {
                    discard(it)
                    discardVideo(it.key)
                }
                removed.value.size
            }
        }
    }
}
