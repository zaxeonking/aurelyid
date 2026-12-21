package com.musicverse.app.designsystem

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
import com.musicverse.shared.designsystem.CORAL_HEX
import com.musicverse.shared.designsystem.ResolvedMode
import com.musicverse.shared.designsystem.Rgb8
import com.musicverse.shared.designsystem.SurfaceStyle
import com.musicverse.shared.designsystem.ThemeMode
import com.musicverse.shared.designsystem.ThemeSettings
import com.musicverse.shared.designsystem.ThemeTokens
import com.musicverse.shared.designsystem.hexToRgb8
import com.musicverse.shared.designsystem.minTouchTargetScaledDp
import com.musicverse.shared.designsystem.resolveTokens

/** Warna tema untuk Compose (token dari `shared`, lihat 03 §2). Nama sama dengan variabel `--mv-*` legacy. */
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
    /** Ikon di atas tombol putar coral (legacy `#1a0a05`). */
    val onCoral: Color,
    val isDark: Boolean,
    val surface: SurfaceStyle,
) {
    /** Lapisan transparan (hover/tekan/garis): putih di gelap, hitam di terang. */
    fun veil(alpha: Float): Color = veilBase.copy(alpha = alpha)

    /** Garis pemisah: veil 8%. */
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

/** Akses token dari komposisi: `MvTheme.colors.accent`, `MvTheme.type.body`, dst. */
object MvTheme {
    val colors: MvColors @Composable @ReadOnlyComposable get() = LocalMvColors.current
    val shapes: MvShapes @Composable @ReadOnlyComposable get() = LocalMvShapes.current
    val type: MvType @Composable @ReadOnlyComposable get() = LocalMvType.current
    val dims: MvDims @Composable @ReadOnlyComposable get() = LocalMvDims.current
    val motion: MvMotion @Composable @ReadOnlyComposable get() = LocalMvMotion.current
    val settings: ThemeSettings @Composable @ReadOnlyComposable get() = LocalMvSettings.current
}

/** True bila sistem mematikan animasi (skala durasi animator = 0). Dibaca sekali per komposisi. */
@Composable
fun rememberSystemReduceMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        runCatching { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
            .getOrDefault(false)
    }
}

/**
 * Akar tema. Pasang SEKALI di puncak pohon (menyusun `Density` bila dipasang dua kali, skala bersambung).
 *
 * - Skala UI (K1): `Density` dikalikan faktor skala teks, jadi dp dan sp ikut mengecil/membesar bersama.
 * - [reduceMotion]: pengaturan pengguna ATAU sistem (03 §6.4); komponen membaca `MvTheme.motion.ms(...)`.
 * - [dynamicAccentHex]: warna sampul lagu aktif; dipakai hanya bila `settings.dynamicAccent` menyala.
 */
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

/**
 * Area yang selalu gelap apa pun temanya (legacy `.mv-dark-scope`, mis. pemutar penuh). Memakai aksen yang sama,
 * permukaan `solid` (gaya kaca/garis tidak berlaku di sini, 03 §5).
 */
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
