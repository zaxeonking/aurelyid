package com.musicverse.app.ui.player

import com.musicverse.app.designsystem.mvAnimatedColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.playerui.BUBBLE_SIZE
import com.musicverse.shared.playerui.MiniRollDisc

/**
 * Disc pratinjau saat kartu mini menggulir jadi disc (legacy `rollDiscRef`, `applyRoll`). Semua gerak dibaca dari
 * [disc] DI FASE GAMBAR (graphicsLayer / Canvas), jadi 60 fps tanpa rekomposisi. Hanya sampul yang berputar; cincin
 * progres tetap mulai dari jam 12 supaya serah-terima ke [MvMiniBubble] tidak melompat. Ukuran akhir (sampul 58 dp di
 * dalam cincin 3 dp) sama dengan [MvMiniBubble].
 *
 * [startRadiusDp]: sudut sampul kecil di kartu dalam kerangka 72 dp (sudut asli / skala awal).
 */
@Composable
internal fun MvMiniRollDisc(
    disc: () -> MiniRollDisc,
    songProgress: Float,
    startRadiusDp: Float,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    loading: Boolean = false,
    error: Boolean = false,
    cover: (@Composable BoxScope.() -> Unit)? = null,
) {
    // `disc()` dipanggil dari ~8 lambda gambar per frame; di-cache sekali per perubahan state supaya tidak menghitung dan
    // mengalokasi ulang tiap pembaca (jalur panas di tengah gulungan).
    val discNow by rememberUpdatedState(disc)
    val discFrame by remember { derivedStateOf { discNow() } }
    val c = MvTheme.colors
    val circle = MvTheme.shapes.control
    val shadow = Color.Black.copy(alpha = 0.4f)
    val bubble = BUBBLE_SIZE.dp
    val ringStroke = 3.dp
    val discSize = bubble - (ringStroke + 4.dp) * 2
    val holeSize = if (paused || loading) 28.dp else 16.dp
    Box(
        modifier =
            modifier
                .size(bubble)
                .clearAndSetSemantics { }
                .graphicsLayer {
                    val d = discFrame
                    translationX = d.x * density
                    translationY = d.y * density
                    scaleX = d.scale
                    scaleY = d.scale
                    alpha = d.alpha
                },
    ) {
        // Latar piringan: baru terlihat saat sampul sudah membesar jadi lingkaran.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = discFrame.chromeAlpha }
                .shadow(10.dp, circle, ambientColor = shadow, spotColor = shadow)
                .background(c.raised.copy(alpha = 0.95f), circle),
        )
        // Hanya sampul yang berputar (meroda).
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = discFrame.rotationDeg }) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val d = discFrame
                        val full = bubble.value
                        val inset = (full - discSize.value) / 2f * d.grow
                        val k = ((full - 2f * inset) / full).takeIf { it.isFinite() && it > 0.001f } ?: 1f
                        scaleX = k
                        scaleY = k
                        // Radius dihitung di kerangka 72 dp lalu dibagi skala, jadi sudut tampak mengalir persegi-bulat -> lingkaran.
                        // Pengaman: sampul yang belum terukur (lebar 0) membuat startRadiusDp = Infinity, dan Infinity * 0 = NaN
                        // -> RoundedCornerShape melempar "Corner size in Px can't be negative (NaN)" dan aplikasi crash.
                        val half = discSize.value / 2f
                        val start = startRadiusDp.takeIf { it.isFinite() && it >= 0f } ?: half
                        val grow = d.grow.takeIf { it.isFinite() } ?: 0f
                        val local = start + (half - start) * grow
                        val radiusPx = (local / k).dp.toPx()
                        shape = RoundedCornerShape(if (radiusPx.isFinite()) radiusPx.coerceAtLeast(0f) else 0f)
                        clip = true
                    },
            ) {
                MvCoverArt(size = bubble, shape = RectangleShape, image = cover)
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = discFrame.grow }
                        .background(
                            Brush.sweepGradient(
                                listOf(c.veil(0.14f), Color.Transparent, c.veil(0.10f), Color.Transparent, c.veil(0.14f)),
                            ),
                        ),
                )
            }
        }
        // Cincin progres: muncul setelah disc hampir sampai, tergambar sampai posisi lagu sekarang.
        val ringColor = mvAnimatedColor(if (error) c.danger else c.accent).value
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = discFrame.ringAlpha }) {
            val stroke = ringStroke.toPx()
            val radius = (size.minDimension - stroke) / 2f
            val topLeft = Offset(center.x - radius, center.y - radius)
            val box = Size(radius * 2, radius * 2)
            drawArc(c.veil(0.22f), 0f, 360f, useCenter = false, topLeft = topLeft, size = box, style = Stroke(stroke))
            if (!loading) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = songProgress.coerceIn(0f, 1f) * 360f * discFrame.ringReveal,
                    useCenter = false,
                    topLeft = topLeft,
                    size = box,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        // Lubang tengah piringan.
        Box(
            Modifier
                .align(Alignment.Center)
                .size(holeSize)
                .graphicsLayer { alpha = discFrame.holeAlpha }
                .clip(circle)
                .background(if (paused || loading) Color.Black.copy(alpha = 0.7f) else c.bg, circle),
            contentAlignment = Alignment.Center,
        ) {
            if (paused) MvIcon(MvIcons.Play, contentDescription = null, tint = c.ink, size = 16.dp)
        }
    }
}
