package id.my.aurely.shared.domain.playlist

import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.track.PlaylistUrlValidation
import id.my.aurely.shared.domain.track.isValidStoredTrack
import id.my.aurely.shared.domain.track.toStoredTrack
import id.my.aurely.shared.domain.track.parseMusicLink
import id.my.aurely.shared.domain.track.validateSpotifyPlaylistUrl

fun normalizeForCollection(playlist: RemotePlaylist): RemotePlaylist? {
    if (playlist.kind != PlaylistKind.Remote || playlist.id.isEmpty()) return null
    val title = playlist.title.trimJs()
    if (title.isEmpty()) return null
    val spotify = validateSpotifyPlaylistUrl(playlist.url) as? PlaylistUrlValidation.Valid
    val normalizedUrl =
        if (spotify != null && spotify.playlistId == playlist.id) {
            spotify.normalizedUrl
        } else {
            parseMusicLink(playlist.url)?.takeIf { it.key == playlist.id }?.normalizedUrl ?: return null
        }

    val seen = HashSet<String>()
    val tracks = playlist.tracks.filter { isValidStoredTrack(it) && seen.add(it.id.value) }.map { toStoredTrack(it) }
    return playlist.copy(
        url = normalizedUrl,
        title = title,
        coverUrl = playlist.coverUrl?.takeIf { it.isNotBlank() },
        author = playlist.author?.takeIf { it.isNotEmpty() },
        tracks = tracks,
        related = emptyList(),
    )
}
