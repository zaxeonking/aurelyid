package id.my.aurely.shared.domain.catalog

import id.my.aurely.shared.domain.track.Track

data class Artist(
    val id: String,
    val name: String,
    val pictureUrl: String?,
    val fans: Long,
)

data class Album(
    val id: String,
    val title: String,
    val coverUrl: String?,
    val year: String?,
    val kind: String,
    val derivedLocally: Boolean,
)

data class Genre(
    val id: String,
    val name: String,
    val pictureUrl: String?,
)

data class PlaylistHit(
    val id: String,
    val title: String,
    val coverUrl: String?,
    val coverXlUrl: String?,
    val trackCount: Int,
    val createdBy: String?,
    val description: String?,
)

data class PlaylistHitWithTracks(
    val playlist: PlaylistHit,
    val tracks: List<Track>,
)

data class NewAlbumHit(
    val id: String,
    val title: String,
    val artistName: String,
    val coverUrl: String?,
)

data class RadioCandidate(
    val track: Track,
    val deezerTrackId: String?,
    val albumId: String?,
)

data class TrackLookupRow(
    val deezerTrackId: String?,
    val title: String?,
    val artistName: String?,
    val artistId: String?,
    val albumId: String?,
    val durationSeconds: Double?,
)
