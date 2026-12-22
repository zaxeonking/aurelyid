package id.my.aurely.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import id.my.aurely.shared.domain.track.Track

val LocalTrackMenu = staticCompositionLocalOf<((Track) -> Unit)?> { null }

@Composable
fun rememberTrackLongPress(track: Track): (() -> Unit)? {
    val open = LocalTrackMenu.current ?: return null
    return { open(track) }
}
