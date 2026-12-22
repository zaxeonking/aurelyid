package id.my.aurely.shared.domain.download.index

import id.my.aurely.shared.domain.download.AUDIO_FILE_EXTENSIONS
import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.MIN_VALID_DOWNLOAD_BYTES
import id.my.aurely.shared.domain.download.audioFileBaseName
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId

const val RECOVERED_DOWNLOAD_TITLE: String = "Downloaded song"

data class ReconcileResult(
    val items: List<Download>,
    val recovered: Int,
    val changed: Boolean,
)

suspend fun reconcileDownloadIndex(
    loaded: List<Download>,
    files: Map<String, Long?>?,
    readMeta: suspend (key: String) -> Download?,
    nowMs: Long,
): ReconcileResult {
    if (files == null) return ReconcileResult(loaded, 0, false)

    val known = HashSet<String>()
    val alive = ArrayList<Download>(loaded.size)
    for (item in loaded) {
        known.add(item.key)
        var fileName = item.fileName
        if (!files.containsKey(fileName)) {
            fileName =
                AUDIO_FILE_EXTENSIONS.map { "${item.key}.$it" }.firstOrNull { files.containsKey(it) }
                    ?: continue
        }
        val size = files[fileName]
        if (size != null && size < MIN_VALID_DOWNLOAD_BYTES) continue
        val sameFile = size == null && fileName == item.fileName
        alive.add(if (sameFile) item else item.copy(fileName = fileName, bytes = size ?: item.bytes))
    }

    var recovered = 0
    for (name in files.keys.sorted()) {
        val key = audioFileBaseName(name) ?: continue
        if (key in known) continue
        val size = files[name]
        if (size != null && size < MIN_VALID_DOWNLOAD_BYTES) continue
        known.add(key)
        val meta = readMeta(key)
        alive.add(
            if (meta != null) {
                meta.copy(fileName = name, bytes = size ?: meta.bytes)
            } else {
                val spotifyId = if (key.startsWith("sp-")) key.substring(3) else ""
                val spotifyUrl = if (spotifyId.isNotEmpty()) "https://open.spotify.com/track/$spotifyId" else null
                Download(
                    key = key,
                    track =
                        Track(
                            id = TrackId(key),
                            title = RECOVERED_DOWNLOAD_TITLE,
                            artistText = "",
                            album = "",
                            durationSeconds = null,
                            coverUrl = null,
                            externalUrl = spotifyUrl,
                            isrc = null,
                        ),
                    fileName = name,
                    coverFileName = null,
                    bytes = size ?: 0L,
                    savedAt = nowMs,
                    tagged = false,
                )
            },
        )
        recovered++
    }
    return ReconcileResult(alive, recovered, changed = recovered > 0 || alive != loaded)
}
