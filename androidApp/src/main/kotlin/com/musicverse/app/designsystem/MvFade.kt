package com.musicverse.app.designsystem

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Memudarkan tepi konten sampai transparan penuh supaya menyatu dengan warna latar halaman (tanpa garis potong keras).
 * Tiap sisi memudar sepanjang jarak yang diberikan; `0.dp` = sisi itu tidak dipudarkan. Dipakai untuk latar sampul
 * yang diburamkan pada header playlist/lagu dan hero artis.
 */
fun Modifier.mvFadeEdges(
    top: Dp = 0.dp,
    bottom: Dp = 0.dp,
    start: Dp = 0.dp,
    end: Dp = 0.dp,
): Modifier =
    this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@drawWithContent
            val t = (top.toPx() / h).coerceIn(0f, 1f)
            val b = (bottom.toPx() / h).coerceIn(0f, 1f)
            if (t > 0f || b > 0f) {
                drawRect(
                    Brush.verticalGradient(
                        0f to if (t > 0f) Color.Transparent else Color.Black,
                        t to Color.Black,
                        (1f - b).coerceAtLeast(t) to Color.Black,
                        1f to if (b > 0f) Color.Transparent else Color.Black,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
            val s = (start.toPx() / w).coerceIn(0f, 1f)
            val e = (end.toPx() / w).coerceIn(0f, 1f)
            if (s > 0f || e > 0f) {
                drawRect(
                    Brush.horizontalGradient(
                        0f to if (s > 0f) Color.Transparent else Color.Black,
                        s to Color.Black,
                        (1f - e).coerceAtLeast(s) to Color.Black,
                        1f to if (e > 0f) Color.Transparent else Color.Black,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
