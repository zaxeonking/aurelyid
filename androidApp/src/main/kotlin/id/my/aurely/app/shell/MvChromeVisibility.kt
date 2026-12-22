package id.my.aurely.app.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

object MvChromeVisibility {
    private var hideCount by mutableIntStateOf(0)

    val headerHidden: Boolean get() = hideCount > 0

    private var miniHideCount by mutableIntStateOf(0)

    val miniPlayerHidden: Boolean get() = miniHideCount > 0

    private var iconsOnlyCount by mutableIntStateOf(0)

    val navIconsOnly: Boolean get() = iconsOnlyCount > 0

    private var settingsLikeCount by mutableIntStateOf(0)

    val settingsLike: Boolean get() = settingsLikeCount > 0

    private var navHideCount by mutableIntStateOf(0)

    val navHidden: Boolean get() = navHideCount > 0

    internal fun acquireNavHide() { navHideCount++ }

    internal fun releaseNavHide() { if (navHideCount > 0) navHideCount-- }

    internal fun acquireSettingsLike() { settingsLikeCount++ }

    internal fun releaseSettingsLike() { if (settingsLikeCount > 0) settingsLikeCount-- }

    internal fun acquireIconsOnly() { iconsOnlyCount++ }

    internal fun releaseIconsOnly() { if (iconsOnlyCount > 0) iconsOnlyCount-- }

    internal fun acquireMini() { miniHideCount++ }

    internal fun releaseMini() { if (miniHideCount > 0) miniHideCount-- }

    internal fun acquire() { hideCount++ }

    internal fun release() { if (hideCount > 0) hideCount-- }
}

@Composable
fun MvHideShellHeader() {
    DisposableEffect(Unit) {
        MvChromeVisibility.acquire()
        onDispose { MvChromeVisibility.release() }
    }
}

@Composable
fun MvHideMiniPlayer() {
    DisposableEffect(Unit) {
        MvChromeVisibility.acquireMini()
        onDispose { MvChromeVisibility.releaseMini() }
    }
}

@Composable
fun MvNavIconsOnly() {
    DisposableEffect(Unit) {
        MvChromeVisibility.acquireIconsOnly()
        onDispose { MvChromeVisibility.releaseIconsOnly() }
    }
}

@Composable
fun MvSettingsLikeChrome() {
    DisposableEffect(Unit) {
        MvChromeVisibility.acquireSettingsLike()
        onDispose { MvChromeVisibility.releaseSettingsLike() }
    }
}

@Composable
fun MvHideBottomNav() {
    DisposableEffect(Unit) {
        MvChromeVisibility.acquireNavHide()
        onDispose { MvChromeVisibility.releaseNavHide() }
    }
}
