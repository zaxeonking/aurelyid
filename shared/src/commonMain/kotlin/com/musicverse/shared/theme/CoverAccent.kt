package com.musicverse.shared.theme

import kotlin.math.max
import kotlin.math.min

/**
 * Warna aksen dari sampul lagu untuk "Aksen ikut sampul" (port `hooks/useCoverGlow.ts` legacy). Murni: menerima piksel
 * ARGB hasil pengecilan sampul, tidak tahu Android/Coil.
 */
object CoverAccent {
    /** Aksen bawaan aplikasi bila sampul tidak bisa dibaca (legacy `ACCENT_RGB`). */
    const val FALLBACK_HEX: String = "#762F43"

    /**
     * Warna dominan yang "hidup": piksel jenuh dan tidak terlalu gelap/terang diberi bobot lebih, dikelompokkan per
     * bucket 3-3-3 bit. Null bila tidak ada piksel yang layak (semua transparan, hitam, atau putih).
     */
    fun dominant(argb: IntArray): Rgb? {
        class Bucket(var w: Double = 0.0, var r: Double = 0.0, var g: Double = 0.0, var b: Double = 0.0)
        val buckets = HashMap<Int, Bucket>()
        for (p in argb) {
            if (((p ushr 24) and 255) < 200) continue
            val r = (p shr 16) and 255
            val g = (p shr 8) and 255
            val b = p and 255
            val hsl = rgbToHsl(Rgb(r.toDouble(), g.toDouble(), b.toDouble()))
            if (hsl.l < 0.12 || hsl.l > 0.92) continue
            val weight = 0.15 + hsl.s * hsl.s * 1.5
            val key = ((r shr 5) shl 6) or ((g shr 5) shl 3) or (b shr 5)
            val e = buckets.getOrPut(key) { Bucket() }
            e.w += weight
            e.r += r * weight
            e.g += g * weight
            e.b += b * weight
        }
        val best = buckets.values.maxByOrNull { it.w } ?: return null
        return Rgb(best.r / best.w, best.g / best.w, best.b / best.w)
    }

    /**
     * Menjaga karakter warna sampul. Warna yang memang berwarna dibuat cukup hidup untuk latar gelap,
     * tetapi sampul monokrom/low-saturation tetap netral—jangan memaksa abu-abu menjadi merah muda.
     */
    fun vivid(c: Rgb): Rgb {
        val h = rgbToHsl(c)
        val saturation = if (h.s < 0.22) h.s else max(0.55, min(1.0, h.s))
        val lightness = if (h.s < 0.12) max(0.34, min(0.52, h.l)) else max(0.5, min(0.62, h.l))
        return hslToRgb(Hsl(h.h, saturation, lightness))
    }

    /** Hex `#RRGGBB` siap dipakai `ThemeModel.setCoverAccent`; null bila sampul tak punya warna layak. */
    fun accentHex(argb: IntArray): String? = dominant(argb)?.let { rgbToHex(vivid(it)).uppercase() }
}
