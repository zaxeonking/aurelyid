package com.musicverse.app.ui.image

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.musicverse.shared.home.MoodShape

/** Warna ARGB `Long` dari `shared` (D21-6) menjadi [Color] Compose. */
fun Long.toComposeColor(): Color = Color(this)

private val White28 = Color.White.copy(alpha = 0.28f)
private val White24 = Color.White.copy(alpha = 0.24f)
private val White30 = Color.White.copy(alpha = 0.30f)
private val White26 = Color.White.copy(alpha = 0.26f)
private val White10 = Color.White.copy(alpha = 0.10f)

/**
 * Hiasan sampul cadangan (legacy `CoverArt.tsx` `Shape`, kotak gambar 100x100). Digambar skala ke [DrawScope.size]
 * (anggap persegi); tidak membaca gambar dari jaringan.
 */
fun DrawScope.drawCoverMotif(shape: MoodShape?) {
    val u = size.width / 100f
    when (shape) {
        MoodShape.Rings ->
            for (r in listOf(12f, 26f, 40f, 54f)) {
                drawCircle(White28, radius = r * u, center = Offset(72f * u, 30f * u), style = Stroke(2f * u))
            }
        MoodShape.Bars ->
            listOf(22f, 38f, 58f, 44f, 70f, 50f, 30f).forEachIndexed { i, h ->
                drawRoundRect(
                    White28,
                    topLeft = Offset((10f + i * 12f) * u, (100f - h) * u),
                    size = Size(7f * u, h * u),
                    cornerRadius = CornerRadius(3.5f * u),
                )
            }
        MoodShape.Sun -> {
            drawCircle(White24, radius = 30f * u, center = Offset(50f * u, 66f * u))
            drawCircle(White10, radius = 42f * u, center = Offset(50f * u, 66f * u))
        }
        MoodShape.Dots ->
            for (r in 0..3) {
                for (c in 0..3) {
                    drawCircle(
                        White30,
                        radius = (if (r == c) 5f else 2.5f) * u,
                        center = Offset((20f + c * 20f) * u, (20f + r * 20f) * u),
                    )
                }
            }
        null -> Unit
    }
}

/** Hiasan kotak suasana Beranda (legacy `HomeMood.tsx` `Motif`, kotak 100x100, menempel di kanan-bawah). */
fun DrawScope.drawMoodMotif(shape: MoodShape) {
    val u = size.width / 100f
    when (shape) {
        MoodShape.Rings ->
            for (r in listOf(14f, 30f, 46f)) {
                drawCircle(White30, radius = r * u, center = Offset(88f * u, 22f * u), style = Stroke(2f * u))
            }
        MoodShape.Bars ->
            listOf(26f, 44f, 62f, 40f, 76f, 52f).forEachIndexed { i, h ->
                drawRoundRect(
                    White28,
                    topLeft = Offset((46f + i * 9f) * u, (100f - h) * u),
                    size = Size(5.5f * u, h * u),
                    cornerRadius = CornerRadius(2.75f * u),
                )
            }
        MoodShape.Sun -> {
            drawCircle(White26, radius = 28f * u, center = Offset(82f * u, 72f * u))
            drawCircle(White10, radius = 42f * u, center = Offset(82f * u, 72f * u))
        }
        MoodShape.Dots ->
            for (r in 0..3) {
                for (c in 0..3) {
                    drawCircle(
                        White30,
                        radius = (if (r == c) 4.5f else 2.2f) * u,
                        center = Offset((50f + c * 15f) * u, (14f + r * 15f) * u),
                    )
                }
            }
    }
}
