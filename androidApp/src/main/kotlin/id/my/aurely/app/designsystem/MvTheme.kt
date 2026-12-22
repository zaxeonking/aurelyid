package id.my.aurely.app.designsystem

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import id.my.aurely.shared.designsystem.CORAL_HEX
import id.my.aurely.shared.designsystem.ResolvedMode
import id.my.aurely.shared.designsystem.Rgb8
import id.my.aurely.shared.designsystem.SurfaceStyle
import id.my.aurely.shared.designsystem.ThemeMode
import id.my.aurely.shared.designsystem.ThemeSettings
import id.my.aurely.shared.designsystem.ThemeTokens
import id.my.aurely.shared.designsystem.hexToRgb8
import id.my.aurely.shared.designsystem.minTouchTargetScaledDp
import id.my.aurely.shared.designsystem.resolveTokens

@Immutable
class MvColors(
    val bg: Color,
    val card: Color,
    val raised: Color,
    val raisedHover: Color,
    val ink: Color,
    val inkMuted: Color,
    val inkFaint: Color,
    val veilBase: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentDeep: Color,
    val onAccent: Color,
    val danger: Color,
    val onDanger: Color,
    val coral: Color,
    val onCoral: Color,
    val isDark: Boolean,
    val surface: SurfaceStyle,
) {
    fun veil(alpha: Float): Color = veilBase.copy(alpha = alpha)

    val line: Color get() = veil(0.08f)
}

private fun Rgb8.c(): Color = Color(toArgb())

internal fun ThemeTokens.toMvColors(surface: SurfaceStyle): MvColors =
    MvColors(
        bg = bg.c(),
        card = card.c(),
        raised = raised.c(),
        raisedHover = raisedHover.c(),
        ink = ink.c(),
        inkMuted = inkMuted.c(),
        inkFaint = inkFaint.c(),
        veilBase = veil.c(),
        accent = accent.c(),
        accentSoft = accentSoft.c(),
        accentDeep = accentDeep.c(),
        onAccent = onAccent.c(),
        danger = danger.c(),
        onDanger = onDanger.c(),
        coral = hexToRgb8(CORAL_HEX).c(),
        onCoral = Color(0xFF1A0A05),
        isDark = mode == ResolvedMode.Dark,
        surface = surface,
    )

internal val LocalMvColors = compositionLocalOf<MvColors> { error("MvTheme is not installed") }
internal val LocalMvShapes = compositionLocalOf<MvShapes> { error("MvTheme is not installed") }
internal val LocalMvType = compositionLocalOf<MvType> { error("MvTheme is not installed") }
internal val LocalMvDims = compositionLocalOf<MvDims> { error("MvTheme is not installed") }
internal val LocalMvMotion = compositionLocalOf<MvMotion> { error("MvTheme is not installed") }
internal val LocalMvSettings = compositionLocalOf<ThemeSettings> { error("MvTheme is not installed") }
internal val LocalMvDynamicAccent = compositionLocalOf<String?> { null }

object MvTheme {
    val colors: MvColors @Composable @ReadOnlyComposable get() = LocalMvColors.current
    val shapes: MvShapes @Composable @ReadOnlyComposable get() = LocalMvShapes.current
    val type: MvType @Composable @ReadOnlyComposable get() = LocalMvType.current
    val dims: MvDims @Composable @ReadOnlyComposable get() = LocalMvDims.current
    val motion: MvMotion @Composable @ReadOnlyComposable get() = LocalMvMotion.current
    val settings: ThemeSettings @Composable @ReadOnlyComposable get() = LocalMvSettings.current
}

@Composable
fun rememberSystemReduceMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        runCatching { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
            .getOrDefault(false)
    }
}

@Composable
fun MvTheme(
    settings: ThemeSettings = ThemeSettings(),
    systemDark: Boolean = isSystemInDarkTheme(),
    dynamicAccentHex: String? = null,
    reduceMotion: Boolean = rememberSystemReduceMotion(),
    fonts: MvFontFamilies = MvFontFamilies.System,
    content: @Composable () -> Unit,
) {
    val mode =
        when (settings.mode) {
            ThemeMode.Dark -> ResolvedMode.Dark
            ThemeMode.Light -> ResolvedMode.Light
            ThemeMode.Auto -> if (systemDark) ResolvedMode.Dark else ResolvedMode.Light
        }
    val colors =
        remember(settings, mode, dynamicAccentHex) {
            resolveTokens(settings, mode, dynamicAccentHex).toMvColors(settings.surface)
        }
    val factor = settings.textScale.factor
    val base = LocalDensity.current
    val density = remember(base, factor) { Density(base.density * factor, base.fontScale) }
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalMvColors provides colors,
        LocalMvShapes provides remember(settings.radius) { MvShapes(settings.radius.factor) },
        LocalMvType provides remember(fonts) { MvType(fonts) },
        LocalMvDims provides remember(factor) { MvDims(minTouchTargetScaledDp(factor).dp) },
        LocalMvMotion provides remember(reduceMotion) { MvMotion(reduceMotion) },
        LocalMvSettings provides settings,
        LocalMvDynamicAccent provides dynamicAccentHex,
        content = content,
    )
}

@Composable
fun MvDarkScope(content: @Composable () -> Unit) {
    val settings = LocalMvSettings.current
    val dynamic = LocalMvDynamicAccent.current
    val colors =
        remember(settings, dynamic) {
            resolveTokens(settings, ResolvedMode.Dark, dynamic).toMvColors(SurfaceStyle.Solid)
        }
    CompositionLocalProvider(LocalMvColors provides colors, content = content)
}
