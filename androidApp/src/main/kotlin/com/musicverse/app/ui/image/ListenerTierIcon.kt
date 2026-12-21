package com.musicverse.app.ui.image

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.history.ListenerTitle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

fun ListenerTitle.tint(): Color = when (this) {
    ListenerTitle.NewListener -> Color(0xFF9CA3AF)
    ListenerTitle.TuneLover -> Color(0xFF3B82F6)
    ListenerTitle.BeatSeeker -> Color(0xFF4ADE80)
    ListenerTitle.SongHunter -> Color(0xFFFBBF24)
    ListenerTitle.GrooveFinder -> Color(0xFF22D3EE)
    ListenerTitle.MelodyCollector -> Color(0xFF8B5CF6)
    ListenerTitle.RhythmKeeper -> Color(0xFFEC4899)
    ListenerTitle.PlaylistLegend -> Color(0xFFFCD34D)
    ListenerTitle.VinylMaster -> Color(0xFFFB7185)
    ListenerTitle.HarmonySage -> Color(0xFF34D399)
    ListenerTitle.SonicMaestro -> Color(0xFF38BDF8)
    ListenerTitle.MusicVirtuoso -> Color(0xFFE879F9)
    ListenerTitle.EternalEcho -> Color(0xFFFDD884)
    ListenerTitle.CosmicVerse -> Color(0xFF6D63FF)
    ListenerTitle.Infinity -> Color(0xFFFDE68A)
}

private fun ListenerTitle.shade(): Color = Color(
    longArrayOf(
        0xFF8D8FB5, 0xFF1F4FE0, 0xFF12A83C, 0xFFE08600, 0xFF0A8FD8, 0xFF5A1FE0, 0xFFD0108F, 0xFFE59A00,
        0xFFD3132F, 0xFF0C9F70, 0xFF0B6FE0, 0xFFC016C4, 0xFFD18B10, 0xFF3A22D8, 0xFFE8B64A,
    )[ordinal],
)

/**
 * Badge gelar, digambar per lapisan (sama dengan remotion/src/badge.js, ruang 200x200).
 * Ukuran >= 40 dp bergerak; ukuran kecil dan "kurangi gerak" diam. [framed] dipertahankan untuk pemanggil lama.
 */
@Composable
fun TierIcon(title: ListenerTitle, size: Dp, modifier: Modifier = Modifier, framed: Boolean = false, animated: Boolean = true) {
    val animate = animated && size >= 40.dp && !MvTheme.motion.reduce
    val time = remember { mutableStateOf(1.1f) }
    LaunchedEffect(animate) {
        if (!animate) {
            time.value = 1.1f
            return@LaunchedEffect
        }
        while (true) withInfiniteAnimationFrameMillis { time.value = (it % 3_600_000L) / 1000f }
    }
    val light = title.tint()
    val dark = title.shade()
    // time hanya dibaca saat menggambar, jadi tidak memicu rekomposisi.
    Canvas(modifier.size(size)) {
        scale(this.size.minDimension / 200f, this.size.minDimension / 200f, Offset.Zero) {
            drawBadge(title, time.value, light, dark)
        }
    }
}

private val pathCache = HashMap<String, Path>()

internal fun svg(d: String): Path = pathCache.getOrPut(d) { PathParser().parsePathString(d).toPath() }

internal fun dash(on: Float, off: Float, travel: Float): PathEffect {
    val total = on + off
    return PathEffect.dashPathEffect(floatArrayOf(on, off), total - (travel % total))
}

private fun line(w: Float, effect: PathEffect? = null) = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)

internal fun DrawScope.star(x: Float, y: Float, r: Float, color: Color) {
    val k = r * 0.22f
    val p = Path().apply {
        moveTo(x, y - r); lineTo(x + k, y - k); lineTo(x + r, y); lineTo(x + k, y + k)
        lineTo(x, y + r); lineTo(x - k, y + k); lineTo(x - r, y); lineTo(x - k, y - k); close()
    }
    drawPath(p, color)
}

private fun DrawScope.note(c: Color, y: Float) = translate(0f, y) {
    drawOval(c, Offset(-25f, 11f), Size(22f, 18f))
    drawOval(c, Offset(7f, 5f), Size(22f, 18f))
    drawPath(svg("M-7 20V-20L29 -28V14H23V-14L-3 -8V20Z"), c)
}

private fun DrawScope.drawBadge(title: ListenerTitle, t: Float, a: Color, b: Color) {
    val i = title.ordinal
    val p = (sin(t * 3f + i) + 1f) / 2f
    val mid = Offset(100f, 100f)
    val grad = Brush.linearGradient(listOf(a, b), Offset(40f, 40f), Offset(240f, 260f))

    val glow = 86f + p * 12f
    drawCircle(Brush.radialGradient(0.55f to b.copy(alpha = 0.7f), 1f to Color.Transparent, center = mid, radius = glow), glow, mid, alpha = 0.45f + p * 0.4f)

    repeat(7) { k ->
        rotate(k * 51.4f + t * 14f, mid) {
            translate(100f, 100f) {
                val tip = 78f + sin(t * 4f + k * 2) * 5f
                val shard = Path().apply { moveTo(64f, -5f); lineTo(tip, 0f); lineTo(64f, 6f); close() }
                drawPath(shard, a, alpha = 0.55f)
            }
        }
    }

    // Garis orbit: sweep 1 = separuh belakang (di balik piringan), 0 = separuh depan.
    fun orbit(rx: Int, ry: Int, rot: Float, sweep: Int, w: Float, speed: Float) {
        translate(100f, 100f) {
            rotate(rot + sin(t * 1.3f) * 3f, Offset.Zero) {
                val path = svg("M${-rx} 0A$rx $ry 0 0 $sweep $rx 0")
                drawPath(path, a, style = line(w))
                drawPath(path, Color.White, style = line(w * 0.7f, dash(26f, 400f, t * speed + i * 37)))
            }
        }
    }

    orbit(94, 28, -22f, 1, 3f, 190f)
    orbit(88, 20, -10f, 1, 1.5f, 130f)
    drawCircle(Color(0xFF0C0A18), 64f, mid)
    drawCircle(b, 60f, mid, alpha = 0.22f)
    drawCircle(grad, 65f, mid, style = Stroke(7f))
    drawCircle(b, 58f, mid, style = Stroke(2f))
    drawCircle(Color.White, 65f, mid, style = Stroke(3f, pathEffect = dash(44f, 365f, t * 150f)))
    translate(100f, 100f) { symbol(title, t, a) }
    orbit(94, 28, -22f, 0, 4f, 190f)
    orbit(88, 20, -10f, 0, 2f, 130f)

    star(100f, 35f, 10f + p * 4f, a)
    star(100f, 165f, 14f - p * 4f, a)
    listOf(Offset(24f, 44f), Offset(178f, 56f), Offset(38f, 164f), Offset(170f, 150f)).forEachIndexed { k, o ->
        star(o.x, o.y, 6f, a.copy(alpha = max(0f, sin(t * 4f + k * 1.7f + i))))
    }
}

private fun DrawScope.symbol(title: ListenerTitle, t: Float, c: Color) {
    val o = Offset.Zero
    when (title) {
        ListenerTitle.NewListener -> {
            drawPath(svg("M-30 10V0A30 30 0 0 1 30 0V10"), c, style = line(7f))
            drawPath(svg("M-37 12Q-37 4 -28 4Q-20 4 -20 12V26Q-20 34 -28 34Q-37 34 -37 26Z"), c)
            drawPath(svg("M20 12Q20 4 29 4Q37 4 37 12V26Q37 34 29 34Q20 34 20 26Z"), c)
        }
        ListenerTitle.TuneLover -> note(c, sin(t * 4f) * 3f)
        ListenerTitle.BeatSeeker -> intArrayOf(3, 4, 6, 7, 5, 4, 3).forEachIndexed { x, h ->
            val n = max(1, (h + sin(t * 7f + x * 1.7f) * 1.4f).roundToInt())
            repeat(n) { y -> drawRect(c, Offset(-36f + x * 11f, 26f - y * 8f), Size(8f, 6f)) }
        }
        ListenerTitle.SongHunter -> {
            rotate(t * 30f, o) {
                drawCircle(c, 34f, o, style = Stroke(4f))
                drawPath(svg("M0 -44V-28M0 44V28M-44 0H-28M44 0H28"), c, style = line(4f))
            }
            scale(0.7f, 0.7f, o) { note(c, 0f) }
        }
        ListenerTitle.GrooveFinder ->
            drawPath(svg("M-42 2H-28L-20 -14L-12 20L-3 -36L6 30L14 -16L22 10L28 2H42"), c, style = line(6f, dash(70f, 14f, t * 120f)))
        ListenerTitle.MelodyCollector -> {
            rotate(-14f + sin(t * 2f) * 4f, o) { drawPath(svg("M-32 -24H12V22H-32Z"), c, alpha = 0.45f) }
            rotate(8f, o) { drawPath(svg("M-18 -24H28V26H-18Z"), c) }
            translate(5f, 2f) { scale(0.55f, 0.55f, o) { note(Color(0xFF3B0D8F), 0f) } }
        }
        ListenerTitle.RhythmKeeper -> {
            drawPath(svg("M-12 -38H12L28 34H-28Z"), c, style = line(6f))
            drawPath(svg("M-21 20H21"), c, style = line(5f))
            rotate(sin(t * 5f) * 26f, Offset(0f, 14f)) { drawPath(svg("M0 14V-32"), c, style = line(4f)) }
        }
        ListenerTitle.PlaylistLegend -> {
            drawPath(svg("M-36 -18L-17 2L0 -30L17 2L36 -18L28 20H-28Z"), c)
            drawRect(c, Offset(-28f, 25f), Size(56f, 8f))
            listOf(Offset(-36f, -22f), Offset(0f, -35f), Offset(36f, -22f)).forEachIndexed { k, s ->
                star(s.x, s.y, 7f + sin(t * 5f + k * 2) * 3f, Color.White)
            }
        }
        ListenerTitle.VinylMaster -> rotate(t * 140f, o) {
            drawCircle(Color(0xFF17070B), 42f, o)
            drawCircle(c, 42f, o, style = Stroke(3f))
            drawPath(svg("M-32 0A32 32 0 0 1 0 -32M32 0A32 32 0 0 1 0 32M-24 0A24 24 0 0 1 0 -24M24 0A24 24 0 0 1 0 24"), c, style = line(2f))
            drawCircle(c, 14f, o)
            drawCircle(Color(0xFF17070B), 4f, o)
        }
        ListenerTitle.HarmonySage -> listOf(Offset(0f, -16f), Offset(-18f, 14f), Offset(18f, 14f)).forEachIndexed { k, s ->
            drawCircle(c, 22f + sin(t * 3f + k * 2.1f) * 2f, s, style = Stroke(5f))
        }
        ListenerTitle.SonicMaestro -> {
            drawPath(svg("M-36 -13H-20L0 -32V32L-20 13H-36Z"), c)
            listOf("M10 -12Q22 0 10 12", "M21 -21Q35 0 21 21", "M32 -30Q48 0 32 30").forEachIndexed { k, d ->
                drawPath(svg(d), c, alpha = 0.35f + 0.65f * max(0f, sin(t * 6f - k * 1.3f)), style = line(6f))
            }
        }
        ListenerTitle.MusicVirtuoso -> {
            drawPath(svg("M-24 -26H24L40 -6L0 36L-40 -6Z"), c)
            drawPath(svg("M-40 -6H40M-24 -26L-14 -6L0 36L14 -6L24 -26M-14 -6L0 -26L14 -6"), Color.White, alpha = 0.55f, style = line(2f))
            star(-14f, -16f, 9f * abs(sin(t * 3f)), Color.White)
        }
        ListenerTitle.EternalEcho -> {
            val q = (t / 3f) % 1f
            drawPath(svg("M-24 -38H24M-24 38H24"), c, style = line(7f))
            drawPath(svg("M-18 -34C-18 -10 -4 -8 -4 0S-18 10 -18 34M18 -34C18 -10 4 -8 4 0S18 10 18 34"), c, style = line(4f))
            val top = Path().apply { moveTo(-13f * (1 - q), -22f + q * 18f); lineTo(13f * (1 - q), -22f + q * 18f); lineTo(0f, -2f); close() }
            val bottom = Path().apply { moveTo(-15f * q - 2f, 33f); lineTo(0f, 33f - q * 20f); lineTo(15f * q + 2f, 33f); close() }
            drawPath(top, c)
            drawPath(bottom, c)
            drawPath(svg("M0 -2V30"), c, style = line(2f, dash(3f, 5f, t * 30f)))
        }
        ListenerTitle.CosmicVerse -> {
            drawCircle(c, 26f, o)
            rotate(-18f, o) { drawPath(svg("M-44 0A44 11 0 1 0 44 0A44 11 0 1 0 -44 0"), c, style = line(5f, dash(90f, 12f, 1020f - (t * 60f) % 102f))) }
        }
        ListenerTitle.Infinity -> {
            val loop = svg("M0 0C-12 -20 -40 -22 -40 0S-12 20 0 0S40 -22 40 0S12 20 0 0Z")
            drawPath(loop, c, style = line(9f))
            drawPath(loop, Color.White, style = line(4f, dash(30f, 210f, t * 100f)))
        }
    }
}
