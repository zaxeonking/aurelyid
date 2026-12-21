package com.musicverse.app.designsystem

import com.musicverse.shared.designsystem.SurfaceStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Permukaan "liquid glass" yang mengikuti tema aktif: isi bening bertint [MvTheme.colors] aksen, kilau putih-ink
 * dari atas ke bawah (efek cairan), dan garis tepi bergradasi (terang di sudut kiri-atas & kanan-bawah, redup di tengah).
 * Tidak bergantung pada gaya permukaan (solid/kaca/garis), jadi tetap tampil kaca di dalam [MvDarkScope].
 */
@Composable
fun Modifier.mvLiquidGlass(shape: Shape): Modifier {
    val c = MvTheme.colors
    val tint = Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.22f), c.accent.copy(alpha = 0.07f)))
    val sheen = Brush.verticalGradient(listOf(c.ink.copy(alpha = 0.16f), c.ink.copy(alpha = 0.03f)))
    val rim =
        Brush.linearGradient(
            listOf(
                c.ink.copy(alpha = 0.60f),
                c.accent.copy(alpha = 0.16f),
                c.ink.copy(alpha = 0.08f),
                c.accent.copy(alpha = 0.50f),
            ),
        )
    return this
        .clip(shape)
        .background(tint, shape)
        .background(sheen, shape)
        .border(1.dp, rim, shape)
}

/**
 * Sentuhan "liquid glass" HALUS untuk permukaan umum (kartu, baris, tombol, chip): kilau tipis di separuh atas dan garis tepi
 * bergradasi (terang di kiri-atas, redup di tengah, agak terang di kanan-bawah). Digambar DI ATAS isi yang sudah ada
 * (warna kartu / tombol tidak diganti), jadi aman dipakai pada permukaan solid maupun tembus pandang. Sengaja jauh lebih
 * ringan daripada [mvLiquidGlass] (tanpa tint aksen) supaya tidak berlebihan. [strength] 1 = bawaan; kecil untuk elemen mungil.
 * Mode terang memakai kilau putih (bukan veil hitam) supaya terlihat seperti kaca, bukan bayangan.
 */
@Composable
fun Modifier.mvGlassFinish(shape: Shape, strength: Float = 1f): Modifier {
    val c = MvTheme.colors
    // Gaya Solid = matte/datar: tanpa kilau atas dan tepi bergradasi (itu ciri Kaca), hanya garis tipis rata.
    if (c.surface == SurfaceStyle.Solid) return this.mvMatteFinish(shape)
    val dark = c.isDark
    val finish =
        remember(dark, strength) {
            val hi = Color.White
            val lo = if (dark) Color.White else Color.Black
            val sheen =
                Brush.verticalGradient(
                    0f to hi.copy(alpha = (if (dark) 0.09f else 0.30f) * strength),
                    0.5f to Color.Transparent,
                    1f to Color.Transparent,
                )
            val rim =
                Brush.linearGradient(
                    listOf(
                        hi.copy(alpha = (if (dark) 0.26f else 0.70f) * strength),
                        lo.copy(alpha = 0.04f * strength),
                        lo.copy(alpha = 0.05f * strength),
                        hi.copy(alpha = (if (dark) 0.14f else 0.40f) * strength),
                    ),
                )
            sheen to rim
        }
    return this
        .background(finish.first, shape)
        .border(1.dp, finish.second, shape)
}

/**
 * Hasil akhir gaya Solid: matte. Latar pekat polos + garis tepi tipis SATU warna (tanpa gradasi, tanpa kilau atas), sehingga jelas
 * berbeda dari Kaca yang memakai [mvGlassFinish] (kilau + tepi terang di sudut). Garis mengikuti mode: terang di gelap, gelap di terang.
 */
@Composable
fun Modifier.mvMatteFinish(shape: Shape): Modifier {
    val c = MvTheme.colors
    return this.border(1.dp, c.veil(if (c.isDark) 0.07f else 0.09f), shape)
}
