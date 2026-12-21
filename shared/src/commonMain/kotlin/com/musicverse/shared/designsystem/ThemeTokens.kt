package com.musicverse.shared.designsystem

import kotlin.math.max
import kotlin.math.min

/** Mode yang benar-benar berlaku (legacy `ResolvedMode`). "Otomatis" diselesaikan UI dari pengaturan sistem. */
enum class ResolvedMode { Dark, Light }

/** Batas HSL latar per mode (legacy `BG_LIMITS`). */
private data class BgLimit(val minL: Double, val maxL: Double, val maxS: Double)

private fun limitsOf(mode: ResolvedMode): BgLimit =
    when (mode) {
        ResolvedMode.Dark -> BgLimit(0.0, 0.16, 0.5)
        ResolvedMode.Light -> BgLimit(0.86, 0.95, 0.6)
    }

/** Latar dipaksa masuk rentang mode-nya (legacy `clampBg`). Keluaran `#RRGGBB` huruf besar. */
fun clampBg(hex: String, mode: ResolvedMode = ResolvedMode.Dark): String {
    val limit = limitsOf(mode)
    val hsl = rgbToHsl(hexToRgbD(hex))
    if (hsl.l >= limit.minL && hsl.l <= limit.maxL && hsl.s <= limit.maxS) return hex.uppercase()
    val fixed = Hsl(hsl.h, min(hsl.s, limit.maxS), min(limit.maxL, max(limit.minL, hsl.l)))
    return fixed.let(::hslToRgb).toRgb8().toHex()
}

/**
 * Token warna satu tema. Nama dan fungsi sama dengan variabel `--mv-*` legacy (03 §2.1).
 * [veil] adalah warna dasar lapisan transparan (putih di gelap, hitam di terang); alfa dipilih pemakai
 * (hover 8%, garis 8%, dst.).
 */
data class ThemeTokens(
    val bg: Rgb8,
    val card: Rgb8,
    val raised: Rgb8,
    val raisedHover: Rgb8,
    val ink: Rgb8,
    val inkMuted: Rgb8,
    val inkFaint: Rgb8,
    val veil: Rgb8,
    val accent: Rgb8,
    val accentSoft: Rgb8,
    val accentDeep: Rgb8,
    val onAccent: Rgb8,
    val danger: Rgb8,
    val onDanger: Rgb8,
    val mode: ResolvedMode,
)

private val WHITE = RgbD(255.0, 255.0, 255.0)
private val BLACK = RgbD(0.0, 0.0, 0.0)

// Bukan hitam pekat (legacy): hitam murni di atas latar terang membuat huruf "bergetar".
private val INK_LIGHT_MODE = RgbD(30.0, 35.0, 33.0)

/** Aksen kedua tetap (03 §2.1): titik hidup, penanda aktif, tombol putar. Sama di semua tema. */
const val CORAL_HEX = "#FF7657"

/** Padanan `deriveTokens` legacy, nilai demi nilai (dicocokkan lewat tes emas). */
fun deriveTokens(accentHex: String, bgHex: String, mode: ResolvedMode = ResolvedMode.Dark): ThemeTokens {
    val bg = hexToRgbD(clampBg(bgHex, mode))
    var accent = hexToRgbD(accentHex)
    val target = if (mode == ResolvedMode.Dark) 3.0 else 3.8
    val toward = if (mode == ResolvedMode.Dark) WHITE else BLACK
    var i = 0
    while (i < 10 && contrast(accent, bg) < target) {
        accent = mix(accent, toward, 0.12)
        i += 1
    }
    val onAccent = if (contrast(accent, BLACK) >= contrast(accent, WHITE)) BLACK else WHITE
    return if (mode == ResolvedMode.Dark) {
        ThemeTokens(
            bg = bg.toRgb8(),
            card = mix(bg, WHITE, 0.025).toRgb8(),
            raised = mix(bg, WHITE, 0.077).toRgb8(),
            raisedHover = mix(bg, WHITE, 0.118).toRgb8(),
            ink = WHITE.toRgb8(),
            inkMuted = mix(WHITE, bg, 0.37).toRgb8(),
            inkFaint = mix(WHITE, bg, 0.49).toRgb8(),
            veil = WHITE.toRgb8(),
            accent = accent.toRgb8(),
            accentSoft = mix(accent, WHITE, 0.15).toRgb8(),
            accentDeep = mix(accent, BLACK, 0.2).toRgb8(),
            onAccent = onAccent.toRgb8(),
            danger = Rgb8(255, 107, 107),
            onDanger = Rgb8(0, 0, 0),
            mode = mode,
        )
    } else {
        ThemeTokens(
            bg = bg.toRgb8(),
            card = mix(bg, WHITE, 0.4).toRgb8(),
            raised = mix(bg, WHITE, 0.62).toRgb8(),
            raisedHover = mix(bg, WHITE, 0.3).toRgb8(),
            ink = INK_LIGHT_MODE.toRgb8(),
            inkMuted = mix(INK_LIGHT_MODE, bg, 0.26).toRgb8(),
            inkFaint = mix(INK_LIGHT_MODE, bg, 0.33).toRgb8(),
            veil = BLACK.toRgb8(),
            accent = accent.toRgb8(),
            accentSoft = mix(accent, WHITE, 0.12).toRgb8(),
            accentDeep = mix(accent, BLACK, 0.2).toRgb8(),
            onAccent = onAccent.toRgb8(),
            danger = Rgb8(190, 40, 40),
            onDanger = Rgb8(255, 255, 255),
            mode = mode,
        )
    }
}
