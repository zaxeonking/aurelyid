package id.my.aurely.shared.library

import id.my.aurely.shared.domain.playlist.PlaylistKind
import id.my.aurely.shared.domain.playlist.RemotePlaylist
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId

internal fun libTrack(n: Int) = Track(TrackId("t$n"), "Lagu $n", "Artis", "", null, null, "https://open.spotify.com/track/sp$n", null)

internal fun saved(
    title: String,
    at: Long,
) = SavedPlaylist(RemotePlaylist("id-$title", "https://open.spotify.com/playlist/id-$title", title, null, null, emptyList(), PlaylistKind.Remote, emptyList()), at)

internal fun mine(
    id: String,
    pinned: Boolean = false,
    tracks: List<Track> = emptyList(),
) = UserPlaylist(id, id, 0, 0, tracks, pinned = pinned)
