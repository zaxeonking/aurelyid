package id.my.aurely.app.appearance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import id.my.aurely.shared.theme.ThemeState
import id.my.aurely.shared.theme.splashColorsFor
import id.my.aurely.shared.theme.targetIconId
import kotlinx.coroutines.delay

private const val ICON_DEBOUNCE_MS = 1500L

private class Last<T>(var value: T)

@Composable
fun AppearanceSync(
    theme: ThemeState,
    iconFollows: Boolean,
    systemLight: Boolean,
    icons: LauncherIcons,
) {
    val context = LocalContext.current
    val splash = remember(theme, systemLight) { splashColorsFor(theme, systemLight) }
    LaunchedEffect(splash.bg) { AppearancePrefs.saveBg(context, splash.bg) }
    LaunchedEffect(splash.accent) { AppearancePrefs.saveAccent(context, splash.accent) }

    val target = remember(theme, iconFollows) { targetIconId(theme, iconFollows) }
    val lastFollows = remember { Last(iconFollows) }
    LaunchedEffect(target, iconFollows) {
        val toggled = lastFollows.value != iconFollows
        lastFollows.value = iconFollows
        if (!toggled) delay(ICON_DEBOUNCE_MS)
        icons.schedule(target)
    }
}
