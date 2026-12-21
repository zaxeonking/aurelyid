package com.musicverse.shared.data.storage

import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.isValidAudioFileName
import com.musicverse.shared.domain.download.isValidCoverFileName
import com.musicverse.shared.domain.download.isValidDownloadKey

/**
 * Aturan murni penyimpanan unduhan, dipakai SQL dan memori supaya keduanya berperilaku sama (SQL belum bisa dites di
 * JVM tanpa driver, jadi aturannya diuji di sini lewat [InMemoryDownloadRepository]).
 */

/**
 * Unduhan boleh ditulis bila invarian [Download] terpenuhi: kunci sah, nama berkas audio polos, nama sampul null atau
 * sah, dan `track.id` sama dengan kunci. Pagar path traversal: nama berkas akan digabung dengan folder unduhan.
 */
fun isStorableDownload(download: Download): Boolean =
    isValidDownloadKey(download.key) &&
        isValidAudioFileName(download.fileName) &&
        (download.coverFileName == null || isValidCoverFileName(download.coverFileName)) &&
        download.track.id.value == download.key

/**
 * Padanan [com.musicverse.shared.domain.repository.DownloadRepository.saveDownload]: kunci yang sama diganti DI TEMPAT
 * (di posisi kemunculan pertama), kunci ganda lain dibuang, kunci baru ditambah di akhir.
 */
fun upsertDownload(
    list: List<Download>,
    download: Download,
): List<Download> {
    val first = list.indexOfFirst { it.key == download.key }
    if (first < 0) return list + download
    val out = ArrayList<Download>(list.size)
    for ((i, item) in list.withIndex()) {
        when {
            i == first -> out.add(download)
            item.key == download.key -> Unit
            else -> out.add(item)
        }
    }
    return out
}

/** Hasil [mergeMissingDownloads]: daftar baru dan jumlah yang ditambah. */
data class DownloadMerge(
    val list: List<Download>,
    val added: Int,
)

/**
 * Menambah [incoming] yang kuncinya belum ada di [existing]. Yang tidak lolos [isStorableDownload] dilewati; kunci
 * ganda di dalam [incoming] = yang pertama menang. Kunci ganda yang SUDAH ada di [existing] dibiarkan.
 */
fun mergeMissingDownloads(
    existing: List<Download>,
    incoming: List<Download>,
): DownloadMerge {
    val seen = existing.mapTo(HashSet()) { it.key }
    val out = ArrayList(existing)
    var added = 0
    for (item in incoming) {
        if (!isStorableDownload(item) || !seen.add(item.key)) continue
        out.add(item)
        added++
    }
    return DownloadMerge(out, added)
}
