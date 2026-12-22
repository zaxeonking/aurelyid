package id.my.aurely.shared.domain.download.local

import id.my.aurely.shared.data.dto.LocalAudioDto

const val MEDIA_EXPORT_DIR: String = "music/aurely/"

const val MEDIA_STORE_UNKNOWN: String = "<unknown>"

const val LOCAL_RESCAN_MIN_GAP_MS: Long = 5_000L

data class MediaStoreAudioRow(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val size: Long,
    val dateAddedSeconds: Long,
    val displayName: String,
    val relativePath: String?,
    val data: String?,
    val owner: String?,
)

fun isOwnMediaFile(
    relativePath: String?,
    data: String?,
    owner: String?,
    packageName: String,
): Boolean {
    val own = packageName.lowercase()
    if (owner != null && owner.equals(packageName, ignoreCase = true)) return true
    if (relativePath != null) {
        val r = relativePath.lowercase().replace('\\', '/')
        if (r.startsWith(MEDIA_EXPORT_DIR) || r.contains("android/data/$own/")) return true
    }
    if (data != null) {
        val d = data.lowercase().replace('\\', '/')
        if (d.contains("/$MEDIA_EXPORT_DIR") || d.contains("/android/data/$own/")) return true
    }
    return false
}

fun MediaStoreAudioRow.toLocalAudioDto(): LocalAudioDto {
    val name = displayName
    val resolvedTitle =
        if (title.isEmpty() || title == MEDIA_STORE_UNKNOWN) {
            val dot = name.lastIndexOf('.')
            if (dot > 0) name.substring(0, dot) else name
        } else {
            title
        }
    return LocalAudioDto(
        id = id.toString(),
        title = resolvedTitle,
        artist = if (artist == MEDIA_STORE_UNKNOWN) "" else artist,
        album = album,
        durationMs = durationMs,
        size = size,
        addedAt = dateAddedSeconds * 1000L,
    )
}

fun scanMediaStoreRows(
    rows: Sequence<MediaStoreAudioRow>,
    packageName: String,
): List<LocalAudioDto> =
    rows
        .filterNot { isOwnMediaFile(it.relativePath, it.data, it.owner, packageName) }
        .map { it.toLocalAudioDto() }
        .toList()
