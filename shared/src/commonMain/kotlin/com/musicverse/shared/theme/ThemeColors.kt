package com.musicverse.shared.theme

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

/** Warna RGB 0..255 (Double supaya campuran tidak kehilangan ketelitian sebelum dibulatkan, seperti legacy). */
data class Rgb(val r: Double, val g: Double, val b: Double)

/** Hue, saturasi, lightness semuanya 0..1. */
data class Hsl(val h: Double, val s: Double, val l: Double)

fun hexToRgb(hex: String): Rgb {
    val n = hex.removePrefix("#").toInt(16)
    return Rgb(((n shr 16) and 255).toDouble(), ((n shr 8) and 255).toDouble(), (n and 255).toDouble())
}

private fun channel(v: Double): Int = max(0.0, min(255.0, v)).roundToInt()

/** Warna jadi bilangan 0xRRGGBB (tanpa alfa). */
fun pack(c: Rgb): Int = (channel(c.r) shl 16) or (channel(c.g) shl 8) or channel(c.b)

fun rgbToHex(c: Rgb): String = "#" + pack(c).toString(16).padStart(6, '0')

private fun mix(
    a: Rgb,
    b: Rgb,
    t: Double,
): Rgb = Rgb(a.r + (b.r - a.r) * t, a.g + (b.g - a.g) * t, a.b + (b.b - a.b) * t)

private fun luminance(c: Rgb): Double {
    fun f(v: Double): Double {
        val s = v / 255
        return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * f(c.r) + 0.7152 * f(c.g) + 0.0722 * f(c.b)
}

private fun contrast(
    a: Rgb,
    b: Rgb,
): Double {
    val la = luminance(a)
    val lb = luminance(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
}

fun rgbToHsl(c: Rgb): Hsl {
    val rn = c.r / 255
    val gn = c.g / 255
    val bn = c.b / 255
    val mx = max(rn, max(gn, bn))
    val mn = min(rn, min(gn, bn))
    val l = (mx + mn) / 2
    if (mx == mn) return Hsl(0.0, 0.0, l)
    val d = mx - mn
    val s = if (l > 0.5) d / (2 - mx - mn) else d / (mx + mn)
    val h =
        when (mx) {
            rn -> (gn - bn) / d + (if (gn < bn) 6 else 0)
            gn -> (bn - rn) / d + 2
            else -> (rn - gn) / d + 4
        }
    return Hsl(h / 6, s, l)
}

fun hslToRgb(c: Hsl): Rgb {
    if (c.s == 0.0) return Rgb(c.l * 255, c.l * 255, c.l * 255)
    val q = if (c.l < 0.5) c.l * (1 + c.s) else c.l + c.s - c.l * c.s
    val p = 2 * c.l - q

    fun hue(t: Double): Double {
        var x = t
        if (x < 0) x += 1
        if (x > 1) x -= 1
        return when {
            x < 1.0 / 6 -> p + (q - p) * 6 * x
            x < 1.0 / 2 -> q
            x < 2.0 / 3 -> p + (q - p) * (2.0 / 3 - x) * 6
            else -> p
        }
    }
    return Rgb(hue(c.h + 1.0 / 3) * 255, hue(c.h) * 255, hue(c.h - 1.0 / 3) * 255)
}

/** Batas HSL latar per mode supaya teks tetap terbaca (legacy `BG_LIMITS`). */
data class BgLimits(val minL: Double, val maxL: Double, val maxS: Double)

fun bgLimits(mode: ResolvedMode): BgLimits =
    when (mode) {
        ResolvedMode.Dark -> BgLimits(0.0, 0.16, 0.5)
        ResolvedMode.Light -> BgLimits(0.86, 0.95, 0.6)
    }

/** Latar dipaksa masuk rentang mode-nya, apa pun warna yang dipilih. */
fun clampBg(
    hex: String,
    mode: ResolvedMode = ResolvedMode.Dark,
): String {
    val lim = bgLimits(mode)
    val hsl = rgbToHsl(hexToRgb(hex))
    if (hsl.l >= lim.minL && hsl.l <= lim.maxL && hsl.s <= lim.maxS) return hex.uppercase()
    return rgbToHex(hslToRgb(Hsl(hsl.h, min(hsl.s, lim.maxS), min(lim.maxL, max(lim.minL, hsl.l))))).uppercase()
}

private val White = Rgb(255.0, 255.0, 255.0)
private val Black = Rgb(0.0, 0.0, 0.0)

// Bukan hitam pekat: hitam murni di atas latar terang membuat huruf "bergetar" dan melelahkan mata (legacy).
private val InkLightMode = Rgb(30.0, 35.0, 33.0)

/** Token warna turunan; tiap warna berupa bilangan 0xRRGGBB (tanpa alfa). Padanan `ThemeTokens` legacy. */
data class ThemeTokens(
    val bg: Int,
    val card: Int,
    val raised: Int,
    val raisedHover: Int,
    val ink: Int,
    val inkMuted: Int,
    val inkFaint: Int,
    /** Warna lapisan transparan (hover/tekan/garis): putih di mode gelap, hitam di mode terang. */
    val veil: Int,
    val accent: Int,
    val accentSoft: Int,
    val accentDeep: Int,
    val onAccent: Int,
    val danger: Int,
    val onDanger: Int,
    /** Hex latar (untuk warna bilah sistem). */
    val bgHex: String,
)

fun deriveTokens(
    accentHex: String,
    bgHex: String,
    mode: ResolvedMode = ResolvedMode.Dark,
): ThemeTokens {
    val bgFixed = clampBg(bgHex, mode)
    val bg = hexToRgb(bgFixed)
    var accent = hexToRgb(accentHex)
    if (mode == ResolvedMode.Dark) {
        // Aksen terlalu gelap untuk latar ini: diterangkan bertahap.
        var i = 0
        while (i < 10 && contrast(accent, bg) < 3) {
            accent = mix(accent, White, 0.12)
            i += 1
        }
    } else {
        // Di atas latar terang aksen pucat "hilang": butuh kontras lebih tinggi.
        var i = 0
        while (i < 10 && contrast(accent, bg) < 3.8) {
            accent = mix(accent, Black, 0.12)
            i += 1
        }
    }
    val onAccent = if (contrast(accent, Black) >= contrast(accent, White)) Black else White
    return if (mode == ResolvedMode.Dark) {
        ThemeTokens(
            bg = pack(bg),
            card = pack(mix(bg, White, 0.025)),
            raised = pack(mix(bg, White, 0.077)),
            raisedHover = pack(mix(bg, White, 0.118)),
            ink = pack(White),
            inkMuted = pack(mix(White, bg, 0.37)),
            inkFaint = pack(mix(White, bg, 0.49)),
            veil = pack(White),
            accent = pack(accent),
            accentSoft = pack(mix(accent, White, 0.15)),
            accentDeep = pack(mix(accent, Black, 0.2)),
            onAccent = pack(onAccent),
            danger = pack(Rgb(255.0, 107.0, 107.0)),
            onDanger = pack(Black),
            bgHex = bgFixed,
        )
    } else {
        // Mode terang: permukaan LEBIH terang dari latar (bukan lebih gelap), supaya kartu tampak "mengambang".
        ThemeTokens(
            bg = pack(bg),
            card = pack(mix(bg, White, 0.4)),
            raised = pack(mix(bg, White, 0.62)),
            raisedHover = pack(mix(bg, White, 0.3)),
            ink = pack(InkLightMode),
            inkMuted = pack(mix(InkLightMode, bg, 0.26)),
            inkFaint = pack(mix(InkLightMode, bg, 0.33)),
            veil = pack(Black),
            accent = pack(accent),
            accentSoft = pack(mix(accent, White, 0.12)),
            accentDeep = pack(mix(accent, Black, 0.2)),
            onAccent = pack(onAccent),
            danger = pack(Rgb(190.0, 40.0, 40.0)),
            onDanger = pack(White),
            bgHex = bgFixed,
        )
    }
}

/** Mode yang berlaku; 'Auto' mengikuti [systemLight] (sistem sedang memakai tema terang). */
fun resolveMode(
    state: ThemeState,
    systemLight: Boolean,
): ResolvedMode =
    when (state.mode) {
        ThemeMode.Dark -> ResolvedMode.Dark
        ThemeMode.Light -> ResolvedMode.Light
        ThemeMode.Auto -> if (systemLight) ResolvedMode.Light else ResolvedMode.Dark
    }

/** Pasangan warna dasar (aksen, latar) untuk state dan mode ini. */
data class BaseColors(val accent: String, val bg: String)

fun resolveColors(
    state: ThemeState,
    mode: ResolvedMode,
): BaseColors {
    if (state.isCustom) {
        return BaseColors(state.customAccent, if (mode == ResolvedMode.Light) state.customBgLight else state.customBgDark)
    }
    val p = ThemePresets.firstOrNull { it.id == state.preset } ?: ThemePresets.first()
    return if (mode == ResolvedMode.Light) BaseColors(p.accentLight, p.bgLight) else BaseColors(p.accent, p.bgDark)
}

/** Hasil akhir yang dibaca lapisan UI: token warna + parameter bentuk/teks/cahaya. */
data class ResolvedTheme(
    val mode: ResolvedMode,
    val tokens: ThemeTokens,
    val radiusFactor: Double,
    val textScalePercent: Double,
    val glow: Boolean,
    /** Opasitas cahaya latar (0..1) untuk mode yang berlaku; berarti hanya bila [glow]. */
    val glowAlpha: Double,
    val surface: SurfaceStyle,
)

/** [coverAccentHex]: warna sampul lagu aktif untuk "Aksen ikut sampul" (null bila tidak ada). */
fun resolveTheme(
    state: ThemeState,
    systemLight: Boolean,
    coverAccentHex: String? = null,
): ResolvedTheme {
    val mode = resolveMode(state, systemLight)
    val base = resolveColors(state, mode)
    val accent = if (state.dynamicAccent && coverAccentHex != null) coverAccentHex else base.accent
    return ResolvedTheme(
        mode = mode,
        tokens = deriveTokens(accent, base.bg, mode),
        radiusFactor = state.radius.factor,
        textScalePercent = state.textScale.percent,
        glow = state.glow,
        glowAlpha = if (mode == ResolvedMode.Light) state.glowLevel.alphaLight else state.glowLevel.alphaDark,
        surface = state.surface,
    )
}

/** Tema kustom acak yang serasi: satu rona untuk aksen dan latar (padanan `randomThemePatch`). */
fun ThemeState.withRandomColors(random: Random): ThemeState {
    fun rand(
        lo: Double,
        hi: Double,
    ) = lo + random.nextDouble() * (hi - lo)
    val hue = random.nextDouble()

    fun hex(
        s: Double,
        l: Double,
    ) = rgbToHex(hslToRgb(Hsl(hue, s, l))).uppercase()
    return copy(
        preset = CUSTOM_PRESET_ID,
        customAccent = hex(rand(0.6, 0.9), rand(0.5, 0.62)),
        customBgDark = clampBg(hex(rand(0.2, 0.4), rand(0.06, 0.1)), ResolvedMode.Dark),
        customBgLight = clampBg(hex(rand(0.2, 0.4), rand(0.91, 0.94)), ResolvedMode.Light),
    )
}
