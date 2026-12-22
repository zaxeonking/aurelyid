package id.my.aurely.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import id.my.aurely.app.R
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.library.TrackPlaylistIndex

val LocalTrackPlaylists = compositionLocalOf { TrackPlaylistIndex.Empty }

val LocalTrackSavedAnywhere = compositionLocalOf { TrackPlaylistIndex.Empty }

@Composable
fun rememberSavedAnywhereLabel(track: Track): String? {
    val index = LocalTrackSavedAnywhere.current
    if (index.isEmpty) return null
    val label = remember(index, track.id, track.externalUrl) { index.labelOf(track) } ?: return null
    return if (label.more > 0) {
        stringResource(R.string.track_in_playlist_more, label.first, label.more)
    } else {
        stringResource(R.string.track_in_playlist, label.first)
    }
}

@Composable
fun rememberTrackPlaylistLabel(track: Track): String? {
    val index = LocalTrackPlaylists.current
    if (index.isEmpty) return null
    val label = remember(index, track.id, track.externalUrl) { index.labelOf(track) } ?: return null
    return if (label.more > 0) {
        stringResource(R.string.track_in_playlist_more, label.first, label.more)
    } else {
        stringResource(R.string.track_in_playlist, label.first)
    }
}
