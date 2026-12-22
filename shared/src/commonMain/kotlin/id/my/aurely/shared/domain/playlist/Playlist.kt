package id.my.aurely.shared.domain.playlist

import id.my.aurely.shared.domain.track.Track

enum class PlaylistKind {
    Remote,

    SearchResult,
}

data class RemotePlaylist(
    val id: String,
    val url: String,
    val title: String,
    val coverUrl: String?,
    val author: String?,
    val tracks: List<Track>,
    val kind: PlaylistKind,
    val related: List<Track>,
)

data class SavedPlaylist(
    val playlist: RemotePlaylist,
    val savedAt: Long,
)
