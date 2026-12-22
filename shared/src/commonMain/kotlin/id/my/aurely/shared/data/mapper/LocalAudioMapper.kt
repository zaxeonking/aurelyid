package id.my.aurely.shared.data.mapper

import id.my.aurely.shared.data.dto.LocalAudioDto
import id.my.aurely.shared.domain.download.DEFAULT_LOCAL_TITLE
import id.my.aurely.shared.domain.download.LocalTrack
import id.my.aurely.shared.domain.track.isValidLocalId

fun LocalAudioDto.toLocalTrack(): LocalTrack? {
    if (!isValidLocalId(id)) return null
    if (durationMs <= 0L) return null
    return LocalTrack(
        id = id,
        title = title.orEmpty().ifEmpty { DEFAULT_LOCAL_TITLE },
        artistText = artist.orEmpty(),
        album = album.orEmpty(),
        durationSeconds = (durationMs / 1000L).takeIf { it in 1L..Int.MAX_VALUE.toLong() }?.toInt(),
        bytes = size.coerceAtLeast(0L),
        addedAt = addedAt.coerceAtLeast(0L),
    )
}

fun mapLocalAudio(rows: List<LocalAudioDto>): List<LocalTrack> = rows.mapNotNull { it.toLocalTrack() }
