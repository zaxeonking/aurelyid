package com.musicverse.app.ui.image

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.history.ListenerTitle

/**
 * Tingkat efek tiap gelar:
 * 0 polos (New Listener - Beat Seeker),
 * 1 kilau di chip/pill (Song Hunter - Playlist Legend),
 * 2 kilau lebih terang + kartu berwarna gelar (Vinyl Master - Music Virtuoso),
 * 3 kilau juga menyapu seluruh kartu, bingkai lebih tebal, cincin piringan lebih rapat (Eternal Echo ke atas).
 */
val ListenerTitle.fxLevel: Int
    get() = when {
        ordinal >= ListenerTitle.EternalEcho.ordinal -> 3
        ordinal >= ListenerTitle.VinylMaster.ordinal -> 2
        ordinal >= ListenerTitle.SongHunter.ordinal -> 1
        else -> 0
    }

/** Seberapa kuat warna gelar menggeser warna tema pada kartu (0..1). */
val ListenerTitle.cardTintMix: Float
    get() = when (fxLevel) { 0 -> 0f; 1 -> 0.25f; 2 -> 0.5f; else -> 0.7f }

/**
 * Kilau diagonal yang menyapu sekali tiap ~3,4 detik (diam sisanya). Dimatikan bila [enabled] false atau
 * pengguna memilih kurangi gerak. Dipasang SETELAH clip bentuk agar kilau ikut terpotong.
 */
@Composable
fun Modifier.titleShimmer(enabled: Boolean, strength: Float = 0.3f): Modifier {
    if (!enabled || MvTheme.motion.reduce) return this
    val t = rememberInfiniteTransition(label = "titleShine").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing), RepeatMode.Restart),
        label = "titleShineT",
    )
    return this.drawWithContent {
        drawContent()
        val p = t.value / 0.4f
        if (p <= 1f) {
            val w = size.width
            val x = -w * 0.3f + w * 1.6f * p
            drawRect(
                Brush.linearGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = strength), Color.Transparent),
                    start = Offset(x, 0f),
                    end = Offset(x + w * 0.3f, size.height * 0.6f),
                ),
            )
        }
    }
}

private fun DrawScope.drawSparkle(c: Offset, r: Float, color: Color) {
    val k = r * 0.22f
    val p = Path().apply {
        moveTo(c.x, c.y - r); lineTo(c.x + k, c.y - k); lineTo(c.x + r, c.y); lineTo(c.x + k, c.y + k)
        lineTo(c.x, c.y + r); lineTo(c.x - k, c.y + k); lineTo(c.x - r, c.y); lineTo(c.x - k, c.y - k); close()
    }
    drawPath(p, color)
}

/**
 * Bintang kecil berkelap-kelip (empat sudut) yang tersebar di belakang isi, seperti pill Cosmic di video.
 * Posisi tetap per [seed]; kedipnya bergeser antar bintang. Kurangi gerak = bintang diam setengah terang.
 */
@Composable
fun Modifier.sparkleField(count: Int, color: Color, seed: Int, maxRadius: Dp = 5.dp): Modifier {
    if (count <= 0) return this
    val phase: State<Float>? = if (MvTheme.motion.reduce) null else rememberInfiniteTransition(label = "sparkle").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "sparkleT",
    )
    return this.drawBehind {
        val rnd = java.util.Random(seed.toLong())
        repeat(count) { i ->
            val x = size.width * (0.06f + 0.88f * rnd.nextFloat())
            val y = size.height * (0.08f + 0.84f * rnd.nextFloat())
            val r = maxRadius.toPx() * (0.45f + 0.55f * rnd.nextFloat())
            val a = if (phase == null) 0.6f else 0.12f + 0.88f * (0.5f + 0.5f * sin(2.0 * PI * (phase.value + i * 0.37)).toFloat())
            drawSparkle(Offset(x, y), r, color.copy(alpha = a * color.alpha))
        }
    }
}

/**
 * Medali gelar di sudut foto kartu: ikon gelar di lingkaran berbingkai. Mulai Vinyl Master dimahkotai,
 * mulai Eternal Echo dikelilingi cincin putus-putus yang berputar pelan.
 */
@Composable
fun TitleMedallion(title: ListenerTitle, modifier: Modifier = Modifier) {
    val tint = title.tint()
    val fx = title.fxLevel
    val spin: State<Float>? = if (fx >= 3 && !MvTheme.motion.reduce) rememberInfiniteTransition(label = "halo").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "haloA",
    ) else null
    Box(modifier.size(52.dp), contentAlignment = Alignment.Center) {
        TierIcon(title, 46.dp)
        if (fx >= 3) Canvas(Modifier.fillMaxSize()) {
            val sw = 1.5.dp.toPx()
            rotate(spin?.value ?: 0f) {
                for (k in 0 until 3) drawArc(tint, k * 120f, 50f, false, Offset(sw / 2, sw / 2), Size(size.width - sw, size.height - sw), style = Stroke(sw, cap = StrokeCap.Round))
            }
        }
    }
}
