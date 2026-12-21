package com.musicverse.shared.library

import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.playlist.SavedPlaylist
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId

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
