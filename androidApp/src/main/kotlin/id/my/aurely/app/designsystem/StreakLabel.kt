package id.my.aurely.app.designsystem

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** Warna api naik tingkat: 3, 10, 30, 100, dan 200 hari. */
internal enum class StreakTier(val days: Long, val top: Color, val bottom: Color, val core: Color) {
    D3(3, Color(0xFFFF7A00), Color(0xFFFFCF1F), Color(0xFFFFF27A)),
    D10(10, Color(0xFFFF2A0A), Color(0xFFFFB81A), Color(0xFFFFE680)),
    D30(30, Color(0xFFF72D7A), Color(0xFFFF8A3D), Color(0xFFFFD0B0)),
    D100(100, Color(0xFFE81AE8), Color(0xFFFF6FAE), Color(0xFFFFC4F0)),
    D200(200, Color(0xFF9A4DFF), Color(0xFFEE86FF), Color(0xFFF3D9FF)),
    ;

    companion object {
        fun of(days: Long): StreakTier = entries.lastOrNull { days >= it.days } ?: D3
    }
}

/** Garis luar tiap tingkat: kurva (x1 y1 x2 y2 x y) dalam persen, mulai dari dasar tengah. */
private fun outline(tier: StreakTier): String = when (tier) {
    StreakTier.D3 -> "22 100 8 84 10 64|12 46 30 34 40 22|46 14 46 8 44 0|62 8 70 22 66 40|74 38 74 32 74 28|86 40 92 52 90 66|90 86 74 100 50 100"
    StreakTier.D10 -> "22 100 8 84 10 64|10 52 16 42 26 30|24 42 26 46 32 46|36 34 52 24 40 0|64 6 72 24 64 40|72 42 78 36 78 28|88 42 92 52 90 66|90 86 74 100 50 100"
    StreakTier.D30 -> "24 100 9 86 10 66|8 50 8 40 8 30|16 40 20 42 26 42|26 26 36 8 56 0|48 14 54 24 66 34|72 36 76 32 80 26|80 36 94 46 90 66|90 86 74 100 50 100"
    StreakTier.D100 -> "24 100 8 86 10 64|8 46 10 30 16 16|18 30 22 34 28 36|28 22 32 10 46 0|44 16 54 22 60 28|62 18 66 10 74 6|72 24 80 30 82 34|86 32 88 28 90 24|94 46 90 52 90 66|90 86 74 100 50 100"
    StreakTier.D200 -> "24 100 8 86 10 64|6 46 8 34 8 20|14 32 18 36 24 38|18 22 28 6 42 0|34 14 40 24 46 28|48 14 56 4 68 2|56 16 62 28 70 34|78 34 82 28 84 18|86 30 96 30 90 34|96 48 90 52 90 66|90 86 74 100 50 100"
}

private val outlines = StreakTier.entries.associateWith { tier ->
    outline(tier).split('|').map { seg -> seg.split(' ').map { it.toFloat() / 100f }.toFloatArray() }
}

/** t berjalan 0..1 lalu berulang; semua gerakan memakai kelipatan bulat supaya sambungannya mulus. */
private fun flamePath(w: Float, h: Float, t: Float, tier: StreakTier): Path {
    val a = (t * 2.0 * PI).toFloat()
    fun x(px: Float, py: Float) = (px + 0.08f * (1f - py) * (1f - py) * sin(a * 2 + py * 4f)) * w
    fun y(px: Float, py: Float) = (py + 0.045f * (1f - py) * sin(a * 3 + px * 6f)) * h
    return Path().apply {
        moveTo(0.5f * w, h)
        for (c in outlines.getValue(tier)) {
            cubicTo(x(c[0], c[1]), y(c[0], c[1]), x(c[2], c[3]), y(c[2], c[3]), x(c[4], c[5]), y(c[4], c[5]))
        }
        close()
    }
}

/** Inti berbentuk tetesan. */
private fun dropPath(w: Float, h: Float) = Path().apply {
    moveTo(0.5f * w, 0.5f * h)
    cubicTo(0.58f * w, 0.64f * h, 0.72f * w, 0.69f * h, 0.72f * w, 0.79f * h)
    cubicTo(0.72f * w, 0.99f * h, 0.28f * w, 0.99f * h, 0.28f * w, 0.79f * h)
    cubicTo(0.28f * w, 0.69f * h, 0.42f * w, 0.64f * h, 0.5f * w, 0.5f * h)
    close()
}

/** `layered` dipakai untuk api besar: lapisan kartun dan potongan api yang lepas lalu naik. */
internal fun DrawScope.drawStreakFlame(tier: StreakTier, t: Float, topLeft: Offset, w: Float, h: Float, layered: Boolean = false, dim: Boolean = false) {
    val breathe = 1f + 0.035f * sin((t * 8.0 * PI).toFloat())
    val body = Brush.verticalGradient(if (dim) listOf(Color(0xFF8A8A8E), Color(0xFFB4B4B8)) else listOf(tier.top, tier.bottom), 0f, h)
    val core = if (dim) Color(0xFFDADADD) else tier.core
    drawContext.transform.translate(topLeft.x, topLeft.y)
    if (layered) {
        for (i in 0 until 5) {
            val rise = (t + i * 0.2f) % 1f
            val bw = w * 0.14f * (1f - rise)
            val bx = w * (0.5f + 0.34f * sin(i * 2.4f)) - bw / 2f
            val by = h * (0.34f - rise * 0.5f)
            drawContext.transform.translate(bx, by)
            drawPath(flamePath(bw, bw * 1.6f, (t + i * 0.3f) % 1f, StreakTier.D3), tier.top.copy(alpha = 1f - rise))
            drawContext.transform.translate(-bx, -by)
        }
        scale(1.12f, 1.08f, pivot = Offset(w / 2f, h)) {
            drawPath(flamePath(w, h, (t + 0.5f) % 1f, tier), tier.top.copy(alpha = 0.45f))
        }
    }
    scale(1f, breathe, pivot = Offset(w / 2f, h)) { drawPath(flamePath(w, h, t, tier), body) }
    if (layered) {
        scale(0.66f, 0.68f, pivot = Offset(w / 2f, h * 0.97f)) {
            drawPath(flamePath(w, h, (t + 0.25f) % 1f, tier), tier.bottom)
        }
    }
    drawPath(dropPath(w, h), Brush.verticalGradient(listOf(core.copy(alpha = 0.55f), core), h * 0.5f, h))
    drawContext.transform.translate(-topLeft.x, -topLeft.y)
}

@Composable
internal fun flamePhase(): State<Float> {
    if (MvTheme.motion.reduce) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "flame")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "flamePhase")
}

@Composable
internal fun StreakFlame(count: Long, size: Dp, modifier: Modifier = Modifier, dim: Boolean = false) {
    val phase = if (dim) remember { mutableFloatStateOf(0f) } else flamePhase()
    val tier = StreakTier.of(count)
    Canvas(modifier.size(size)) {
        drawStreakFlame(tier, phase.value, Offset(this.size.width * 0.1f, 0f), this.size.width * 0.8f, this.size.height, dim = dim)
    }
}

/** Api dan jumlah hari beruntun; angka 0 hanya menampilkan api. `dim` = hari ini belum jalan (abu-abu, diam). */
@Composable
internal fun StreakLabel(count: Long, style: TextStyle, modifier: Modifier = Modifier, dim: Boolean = false) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        StreakFlame(count, 18.dp, dim = dim)
        if (count > 0) BasicText("$count", style = if (dim) style else style.copy(color = StreakTier.of(count).top, fontWeight = FontWeight.Bold))
    }
}
