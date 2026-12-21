package com.musicverse.app.designsystem

import com.musicverse.shared.designsystem.GlowLevel
import com.musicverse.shared.designsystem.RadiusStyle
import com.musicverse.shared.designsystem.SurfaceStyle
import com.musicverse.shared.designsystem.TextScale
import com.musicverse.shared.designsystem.ThemeMode
import com.musicverse.shared.designsystem.ThemeSettings
import com.musicverse.shared.theme.ThemeState

/**
 * Jembatan penyimpanan -> UI. `ThemeState` (paket `theme`, yang disimpan layar Tema) dan `ThemeSettings`
 * (paket `designsystem`, yang dibaca `MvTheme`) punya enum sendiri-sendiri; dipetakan lewat `id` yang sama dengan
 * legacy, dan nilai tak dikenal jatuh ke bawaan.
 */
fun ThemeState.toThemeSettings(): ThemeSettings =
    ThemeSettings(
        mode = ThemeMode.entries.firstOrNull { it.name.lowercase() == mode.id } ?: ThemeMode.Dark,
        preset = preset,
        customAccent = customAccent,
        customBgDark = customBgDark,
        customBgLight = customBgLight,
        radius = RadiusStyle.entries.firstOrNull { it.id == radius.id } ?: RadiusStyle.Normal,
        dynamicAccent = dynamicAccent,
        glow = glow,
        glowLevel = GlowLevel.entries.firstOrNull { it.id == glowLevel.id } ?: GlowLevel.Strong,
        surface = SurfaceStyle.entries.firstOrNull { it.id == surface.id } ?: SurfaceStyle.Solid,
        textScale = TextScale.entries.firstOrNull { it.id == textScale.id } ?: TextScale.Normal,
    )
