package id.my.aurely.shared.data.mapper

import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.data.dto.DeezerPlaylistDetailDto
import id.my.aurely.shared.data.dto.DeezerPlaylistDto
import id.my.aurely.shared.data.dto.DeezerReleaseDto
import id.my.aurely.shared.data.dto.DeezerTrackDetailDto
import id.my.aurely.shared.data.dto.DeezerTrackRefDto
import id.my.aurely.shared.domain.catalog.NewAlbumHit
import id.my.aurely.shared.domain.catalog.PlaylistHit
import id.my.aurely.shared.domain.catalog.PlaylistHitWithTracks
import id.my.aurely.shared.domain.catalog.RadioCandidate
import id.my.aurely.shared.domain.catalog.TrackLookupRow

private fun firstNonEmpty(vararg values: String?): String? = values.firstOrNull { !it.isNullOrEmpty() }

fun mapPlaylistHit(dto: DeezerPlaylistDto): PlaylistHit? {
    val id = dto.id ?: return null
    val title = dto.title?.ifEmpty { null } ?: return null
    return PlaylistHit(
        id = id,
        title = title,
        coverUrl = firstNonEmpty(dto.pictureBig, dto.pictureMedium, dto.pictureXl),
        coverXlUrl = firstNonEmpty(dto.pictureXl, dto.pictureBig, dto.pictureMedium),
        trackCount = dto.trackCount?.toInt() ?: 0,
        createdBy = firstNonEmpty(dto.userName, dto.creatorName),
        description = dto.description.orEmpty().trimJs().ifEmpty { null },
    )
}

fun mapPlaylistHits(rows: List<DeezerPlaylistDto>): List<PlaylistHit> = rows.mapNotNull(::mapPlaylistHit)

fun mapPlaylistDetail(dto: DeezerPlaylistDetailDto?): PlaylistHitWithTracks? {
    val detail = dto ?: return null
    val playlist = mapPlaylistHit(detail.playlist) ?: return null
    return PlaylistHitWithTracks(playlist, mapDeezerTracks(detail.tracks))
}

fun mapNewReleases(rows: List<DeezerReleaseDto>): List<NewAlbumHit> =
    rows.mapNotNull { row ->
        val id = row.id ?: return@mapNotNull null
        val title = row.title?.ifEmpty { null } ?: return@mapNotNull null
        NewAlbumHit(id, title, row.artistName.orEmpty(), firstNonEmpty(row.coverBig, row.coverMedium))
    }

fun mapRadioCandidates(rows: List<DeezerTrackRefDto>): List<RadioCandidate> =
    rows.mapNotNull { row ->
        val track = mapDeezerTracks(listOf(row.track)).firstOrNull() ?: return@mapNotNull null
        RadioCandidate(track, row.trackId, row.albumId)
    }

fun mapTrackLookupRows(rows: List<DeezerTrackRefDto>): List<TrackLookupRow> =
    rows.map { row ->
        TrackLookupRow(
            deezerTrackId = row.trackId,
            title = row.track.title,
            artistName = row.track.artistName,
            artistId = row.artistId,
            albumId = row.albumId,
            durationSeconds = row.track.duration,
        )
    }

fun mapTrackTempo(dto: DeezerTrackDetailDto): Double? = dto.bpm?.takeIf { !it.isNaN() && !it.isInfinite() && it > 0.0 }

fun mapTrackIsrc(dto: DeezerTrackDetailDto): String? = dto.isrc?.trimJs()?.ifEmpty { null }?.uppercase()
