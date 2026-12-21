package com.musicverse.shared.designsystem

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Matematika warna murni, padanan fungsi warna di legacy `src/utils/theme.ts` (Fase 19.1).
 * Memakai `Double` seperti JS supaya hasil pembulatan sama. Tanpa Compose, tanpa tipe Android.
 */
internal data class RgbD(val r: Double, val g: Double, val b: Double)

/** Warna 8-bit akhir. [toArgb] = 0xAARRGGBB buram, siap dibungkus `Color(Int)` di lapisan Compose. */
data class Rgb8(val r: Int, val g: Int, val b: Int) {
    fun toArgb(): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /** Format "r g b" yang dipakai variabel CSS legacy; dipakai tes pencocokan. */
    fun triplet(): String = "$r $g $b"

    fun toHex(): String = "#" + listOf(r, g, b).joinToString("") { it.toString(16).padStart(2, '0') }.uppercase()
}

/** `Math.round` JS: setengah dibulatkan ke atas (bukan ke genap). */
internal fun jsRound(v: Double): Double = floor(v + 0.5)

private fun clampByte(v: Double): Int = jsRound(max(0.0, min(255.0, v))).toInt()

internal fun RgbD.toRgb8(): Rgb8 = Rgb8(clampByte(r), clampByte(g), clampByte(b))

internal fun Rgb8.toRgbD(): RgbD = RgbD(r.toDouble(), g.toDouble(), b.toDouble())

private val HEX6 = Regex("^#[0-9a-fA-F]{6}$")

fun isHex6(value: String): Boolean = HEX6.matches(value)

/** Hanya `#RRGGBB`. Masukan lain = galat pemrogram; pembaca data tersimpan harus menyaring dengan [isHex6] dulu. */
fun hexToRgb8(hex: String): Rgb8 {
    require(isHex6(hex)) { "bukan #RRGGBB" }
    val n = hex.substring(1).toInt(16)
    return Rgb8((n shr 16) and 255, (n shr 8) and 255, n and 255)
}

internal fun hexToRgbD(hex: String): RgbD = hexToRgb8(hex).toRgbD()

internal fun mix(a: RgbD, b: RgbD, t: Double): RgbD =
    RgbD(a.r + (b.r - a.r) * t, a.g + (b.g - a.g) * t, a.b + (b.b - a.b) * t)

private fun channelLinear(c: Double): Double {
    val s = c / 255.0
    return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
}

internal fun luminance(c: RgbD): Double =
    0.2126 * channelLinear(c.r) + 0.7152 * channelLinear(c.g) + 0.0722 * channelLinear(c.b)

/** Rasio kontras WCAG antara dua warna. */
internal fun contrast(a: RgbD, b: RgbD): Double {
    val la = luminance(a)
    val lb = luminance(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
}

/** Rasio kontras WCAG untuk dua warna 8-bit (alat tes aksesibilitas galeri). */
fun contrastRatio(a: Rgb8, b: Rgb8): Double = contrast(a.toRgbD(), b.toRgbD())

internal data class Hsl(val h: Double, val s: Double, val l: Double)

internal fun rgbToHsl(c: RgbD): Hsl {
    val rn = c.r / 255.0
    val gn = c.g / 255.0
    val bn = c.b / 255.0
    val mx = max(rn, max(gn, bn))
    val mn = min(rn, min(gn, bn))
    val l = (mx + mn) / 2.0
    if (mx == mn) return Hsl(0.0, 0.0, l)
    val d = mx - mn
    val s = if (l > 0.5) d / (2.0 - mx - mn) else d / (mx + mn)
    val h =
        when (mx) {
            rn -> (gn - bn) / d + (if (gn < bn) 6.0 else 0.0)
            gn -> (bn - rn) / d + 2.0
            else -> (rn - gn) / d + 4.0
        }
    return Hsl(h / 6.0, s, l)
}

internal fun hslToRgb(c: Hsl): RgbD {
    if (c.s == 0.0) return RgbD(c.l * 255.0, c.l * 255.0, c.l * 255.0)
    val q = if (c.l < 0.5) c.l * (1.0 + c.s) else c.l + c.s - c.l * c.s
    val p = 2.0 * c.l - q

    fun hue(t: Double): Double {
        var x = t
        if (x < 0.0) x += 1.0
        if (x > 1.0) x -= 1.0
        return when {
            x < 1.0 / 6.0 -> p + (q - p) * 6.0 * x
            x < 1.0 / 2.0 -> q
            x < 2.0 / 3.0 -> p + (q - p) * (2.0 / 3.0 - x) * 6.0
            else -> p
        }
    }
    return RgbD(hue(c.h + 1.0 / 3.0) * 255.0, hue(c.h) * 255.0, hue(c.h - 1.0 / 3.0) * 255.0)
}
