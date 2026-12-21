package com.musicverse.app.welcome

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.Bloub
import com.musicverse.app.designsystem.BloubMood
import com.musicverse.app.designsystem.MvTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Label piringan: aksen -> ungu. */
private val Violet = Color(0xFF7C5CFF)
private val VinylCore = Color(0xFF0E0B14)
private val VinylSheen = Color(0xFF241C33)

/**
 * Halaman pertama: maskot di atas, di belakangnya titik yang mengalir dan kata raksasa yang berjalan bolak-balik arah,
 * sapaan + ajakan rata tengah di bawah. Tanpa tombol: seluruh layar bisa diketuk (diatur pemanggil).
 */
@Composable
internal fun HelloPage(
    viewportWidth: Dp,
    viewportHeight: Dp,
) {
    val c = MvTheme.colors
    val title = MvTheme.type.pageTitle
    val reduce = MvTheme.motion.reduce
    val pageHeight = maxOf(viewportHeight - 32.dp, 480.dp)
    val centered = title.copy(textAlign = TextAlign.Center)

    // Dibaca hanya di fase gambar / graphicsLayer, jadi tiap frame tidak menyusun ulang halaman.
    val loop = rememberInfiniteTransition(label = "hello")
    val still = remember { mutableFloatStateOf(0f) }

    @Composable
    fun cycle(
        millis: Int,
        label: String,
    ): State<Float> =
        if (reduce) {
            still
        } else {
            loop.animateFloat(0f, 1f, infiniteRepeatable(tween(millis, easing = LinearEasing)), label = label)
        }

    val drift = cycle(2600, "dots")
    val row1 = cycle(14_000, "row1")
    val row2 = cycle(18_000, "row2")
    val row3 = cycle(16_000, "row3")
    val float = cycle(5200, "float")
    val pulse = cycle(2200, "pulse")

    Box(Modifier.fillMaxWidth().height(pageHeight)) {
        // Latar selebar layar (menembus jarak tepi 24 dp milik pemanggil).
        Box(Modifier.requiredSize(viewportWidth, pageHeight).clipToBounds()) {
            DriftingDots(c.ink.copy(alpha = 0.07f), drift)
            Reveal(delayMs = 0) {
                Column(Modifier.fillMaxWidth().padding(top = pageHeight * 0.08f)) {
                    val word = title.copy(color = c.ink.copy(alpha = 0.05f), fontSize = 120.sp, lineHeight = 116.sp, fontWeight = FontWeight.Black)
                    MarqueeWord("AURELY", word, row1, direction = -1f)
                    MarqueeWord("AURELY", word, row2, direction = 1f)
                    MarqueeWord("AURELY", word, row3, direction = -1f)
                }
            }
        }

        // Kotak gambar punya ruang kosong di kiri-kanan, jadi boleh lebih lebar dari layar.
        val mascotHeight = minOf(viewportWidth * 1.55f, pageHeight * 0.76f)
        Box(Modifier.align(Alignment.TopCenter).padding(top = pageHeight * 0.015f)) {
            Reveal(delayMs = 100) {
                Box(
                    Modifier
                        .requiredSize(mascotHeight * (1122f / 1402f), mascotHeight)
                        .graphicsLayer { translationY = sin(float.value * 2f * PI.toFloat()) * 4.dp.toPx() },
                ) {
                    MascotHero(height = mascotHeight)
                }
            }
        }

        // Bloub kecil di pojok kanan atas (ruang kosong di samping kepala maskot): berkedip, mengambang pelan.
        // Karakter utama tetap maskot; Bloub hanya pelengkap.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = pageHeight * 0.07f, end = viewportWidth * 0.07f),
        ) {
            Reveal(delayMs = 350) {
                Bloub(
                    mood = BloubMood.Idle,
                    size = viewportWidth * 0.17f,
                    body = c.accent,
                    eye = c.bg,
                    playful = true,
                    modifier =
                        Modifier.graphicsLayer {
                            translationY = sin((float.value + 0.25f) * 2f * PI.toFloat()) * 5.dp.toPx()
                            rotationZ = 8f
                        },
                )
            }
        }

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .requiredSize(viewportWidth, pageHeight * 0.36f)
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.6f to c.bg.copy(alpha = 0.9f), 1f to c.bg)),
        )

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Reveal(delayMs = 180) {
                Column(Modifier.fillMaxWidth()) {
                    BasicText(
                        stringResource(R.string.ob_hello_welcome_to),
                        modifier = Modifier.fillMaxWidth(),
                        style = centered.copy(color = c.inkMuted, fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-0.04).em),
                    )
                    BasicText(
                        stringResource(R.string.app_name),
                        modifier = Modifier.fillMaxWidth(),
                        style = centered.copy(color = c.ink, fontSize = 52.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.04).em),
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Reveal(delayMs = 280) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText(
                        stringResource(R.string.ob_hello_lets),
                        style = centered.copy(color = c.ink, fontSize = 23.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold),
                    )
                    BasicText(
                        stringResource(R.string.ob_hello_tap),
                        // Berdenyut pelan: 1 -> 0,45 -> 1.
                        modifier = Modifier.graphicsLayer { alpha = 0.725f + 0.275f * cos(pulse.value * 2f * PI.toFloat()) },
                        style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = TextAlign.Center),
                    )
                }
            }
        }
    }
}

/** Latar titik yang turun pelan; satu putaran = satu jarak titik, jadi sambungannya tak terlihat. */
@Composable
private fun DriftingDots(
    color: Color,
    phase: State<Float>,
) {
    Spacer(
        Modifier.fillMaxSize().drawWithCache {
            val gap = 18.dp.toPx()
            // Disimpan dulu: di dalam buildList, `size` berarti ukuran daftar, bukan ukuran gambar.
            val area = size
            val points =
                buildList {
                    var y = -gap / 2f
                    while (y < area.height) {
                        var x = gap / 2f
                        while (x < area.width) {
                            add(Offset(x, y))
                            x += gap
                        }
                        y += gap
                    }
                }
            onDrawBehind {
                translate(top = phase.value * gap) {
                    drawPoints(points, PointMode.Points, color, strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
                }
            }
        },
    )
}

/** Satu baris kata berulang yang berjalan tanpa putus. [direction] -1 = ke kiri, 1 = ke kanan. */
@Composable
private fun MarqueeWord(
    word: String,
    style: TextStyle,
    phase: State<Float>,
    direction: Float,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val text = remember(measurer, word, style, density) { measurer.measure(word, style, softWrap = false, maxLines = 1) }
    Canvas(Modifier.fillMaxWidth().height(with(density) { text.size.height.toDp() })) {
        val period = text.size.width + 28.dp.toPx()
        var x = (direction * phase.value * period).mod(period) - period
        while (x < size.width) {
            drawText(text, topLeft = Offset(x, 0f))
            x += period
        }
    }
}

/** Piringan hitam: badan gelap, alur halus, kilap menyapu, tepi, label gradasi aksen -> ungu berlogo empat batang, lubang. */
internal fun DrawScope.drawVinyl(
    accent: Color,
    labelEnd: Color = Violet,
) {
    val r = size.minDimension / 2f
    val center = this.center
    drawCircle(Brush.radialGradient(listOf(VinylSheen, VinylCore), center = center, radius = r), r, center)
    var g = r * 0.97f
    val step = r * 0.045f
    while (g > r * 0.42f) {
        drawCircle(Color.White.copy(alpha = 0.045f), g, center, style = Stroke(1f))
        g -= step
    }
    drawCircle(
        Brush.sweepGradient(
            0f to Color.Transparent,
            0.12f to Color.White.copy(alpha = 0.14f),
            0.25f to Color.Transparent,
            0.5f to Color.Transparent,
            0.62f to Color.White.copy(alpha = 0.10f),
            0.75f to Color.Transparent,
            1f to Color.Transparent,
            center = center,
        ),
        r,
        center,
    )
    drawCircle(Color.White.copy(alpha = 0.14f), r, center, style = Stroke(1.5f))

    val lr = r * 0.34f
    drawCircle(
        Brush.linearGradient(listOf(accent, labelEnd), start = Offset(center.x - lr, center.y - lr), end = Offset(center.x + lr, center.y + lr)),
        lr,
        center,
    )
    drawCircle(Color.White.copy(alpha = 0.30f), lr * 0.78f, center, style = Stroke(1f))
    // Logo empat batang di label (sama dengan logo header).
    val barW = lr * 0.13f
    val gap = lr * 0.09f
    val heights = floatArrayOf(0.5f, 0.9f, 0.65f, 0.38f)
    var x = center.x - (4 * barW + 3 * gap) / 2f
    val baseY = center.y + lr * 0.4f
    heights.forEach { h ->
        val bh = lr * h
        drawRoundRect(Color.White.copy(alpha = 0.92f), Offset(x, baseY - bh), Size(barW, bh), CornerRadius(barW / 2f))
        x += barW + gap
    }
    drawCircle(VinylCore, r * 0.04f, center)
}
