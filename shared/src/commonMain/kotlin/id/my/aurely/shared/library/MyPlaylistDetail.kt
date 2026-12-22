package id.my.aurely.shared.library

import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.playlist.isBuiltInPlaylistId
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.search.isSameSong
import id.my.aurely.shared.search.songRef

data class TrackRowState(
    val index: Int,
    val track: Track,
    val canMoveUp: Boolean,
    val canMoveDown: Boolean,
)

data class MyPlaylistHeader(
    val name: String,
    val trackCount: Int,
    val builtIn: Boolean,
    val pinned: Boolean,
    val canRename: Boolean,
    val canPin: Boolean,
    val canDelete: Boolean,
)

sealed interface MyPlaylistBody {
    data object NotFound : MyPlaylistBody

    data class Empty(
        val header: MyPlaylistHeader,
    ) : MyPlaylistBody

    data class Tracks(
        val header: MyPlaylistHeader,
        val rows: List<TrackRowState>,
    ) : MyPlaylistBody
}

fun myPlaylistHeader(playlist: UserPlaylist): MyPlaylistHeader {
    val builtIn = isBuiltInPlaylistId(playlist.id)
    return MyPlaylistHeader(
        name = playlist.name,
        trackCount = playlist.tracks.size,
        builtIn = builtIn,
        pinned = playlist.pinned && !builtIn,
        canRename = !builtIn,
        canPin = !builtIn,
        canDelete = !builtIn,
    )
}

fun trackRows(tracks: List<Track>): List<TrackRowState> =
    tracks.mapIndexed { i, t -> TrackRowState(i, t, canMoveUp = i > 0, canMoveDown = i < tracks.lastIndex) }

fun myPlaylistBody(
    id: String,
    playlists: List<UserPlaylist>,
): MyPlaylistBody {
    val playlist = playlists.firstOrNull { it.id == id } ?: return MyPlaylistBody.NotFound
    val header = myPlaylistHeader(playlist)
    return if (playlist.tracks.isEmpty()) MyPlaylistBody.Empty(header) else MyPlaylistBody.Tracks(header, trackRows(playlist.tracks))
}

enum class PlayButtonKind { PlayAll, Pause, Resume }

data class PlayButtonState(
    val kind: PlayButtonKind,
    val resumable: Boolean,
)

fun playButtonState(
    tracks: List<Track>,
    current: Track?,
    status: id.my.aurely.shared.domain.player.PlaybackStatus,
): PlayButtonState {
    val inThisList = current != null && tracks.any { isSameSong(it.songRef(), current.songRef()) }
    val activity = if (inThisList) id.my.aurely.shared.home.rowActivityOf(status) else id.my.aurely.shared.home.RowActivity.None
    val running = activity == id.my.aurely.shared.home.RowActivity.Playing || activity == id.my.aurely.shared.home.RowActivity.Loading
    val paused = activity == id.my.aurely.shared.home.RowActivity.Paused
    return PlayButtonState(
        kind = if (running) PlayButtonKind.Pause else if (paused) PlayButtonKind.Resume else PlayButtonKind.PlayAll,
        resumable = running || paused,
    )
}
