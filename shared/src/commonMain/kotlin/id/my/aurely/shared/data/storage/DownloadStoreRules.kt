package id.my.aurely.shared.data.storage

import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.isValidAudioFileName
import id.my.aurely.shared.domain.download.isValidCoverFileName
import id.my.aurely.shared.domain.download.isValidDownloadKey

fun isStorableDownload(download: Download): Boolean =
    isValidDownloadKey(download.key) &&
        isValidAudioFileName(download.fileName) &&
        (download.coverFileName == null || isValidCoverFileName(download.coverFileName)) &&
        download.track.id.value == download.key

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

data class DownloadMerge(
    val list: List<Download>,
    val added: Int,
)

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
