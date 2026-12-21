package com.musicverse.app.ui.image

import kotlin.math.cos
import kotlin.math.abs
import kotlin.math.PI
import com.musicverse.shared.history.ListenerTitle
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Outline
import androidx.compose.foundation.layout.padding
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.MvTheme
import kotlin.math.sin

/** Detik berjalan untuk efek; diam bila "kurangi gerak". Baca hanya di fase gambar. */
@Composable
internal fun rememberFxTime(): State<Float> {
    val time = remember { mutableStateOf(0.6f) }
    val reduce = MvTheme.motion.reduce
    LaunchedEffect(reduce) {
        if (!reduce) while (true) withInfiniteAnimationFrameMillis { time.value = (it % 3_600_000L) / 1000f }
    }
    return time
}

/** Bentuk plat nama: kiri bulat, kanan runcing. */
val TitlePlateShape = GenericShape { s, _ ->
    val r = s.height / 2
    moveTo(r, 0f)
    lineTo(s.width - r * 0.8f, 0f)
    lineTo(s.width, r)
    lineTo(s.width - r * 0.8f, s.height)
    lineTo(r, s.height)
    cubicTo(-r / 3, s.height, -r / 3, 0f, r, 0f)
    close()
}

/** Plat gelar (bentuk tetap) + hiasan yang menumpuk per tingkat; padanan remotion/src/platefx.js. */
@Composable
fun Modifier.titlePlate(title: ListenerTitle): Modifier {
    val time = rememberFxTime()
    val tint = title.tint()
    val i = title.ordinal
    // ruang untuk ekor/sayap supaya tidak terpotong induknya
    return this.padding(start = if (i >= 8) 14.dp else 0.dp, end = if (i >= 1) 18.dp else 0.dp).drawWithContent {
        val t = time.value
        val u = size.height / 52f
        val w = size.width / u
        val outline = TitlePlateShape.createOutline(size, layoutDirection, this) as? Outline.Generic
        // lapisan belakang
        scale(u, u, Offset.Zero) { plateBack(i, tint, t, w) }
        if (outline != null) {
            drawPath(outline.path, Color(0xFF0C0A18))
            drawPath(outline.path, Brush.horizontalGradient(listOf(Color(0xFF0C0A18), tint.copy(alpha = 0.75f))))
            clipPath(outline.path) {
                val x = ((t * 0.6f + i * 0.07f) % 1.6f - 0.3f) * size.width
                drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.35f), Color.Transparent), Offset(x, 0f), Offset(x + size.height, size.height)))
            }
            drawPath(outline.path, tint, style = Stroke((if (i >= 5) 2.5f else 1.8f).dp.toPx()))
            val k = (size.width + size.height) * 2f / 1000f
            if (i >= 7) drawPath(outline.path, Gold, style = Stroke(3.dp.toPx(), pathEffect = dash(70f * k, 430f * k, t * 260f * k)))
            if (i >= 14) listOf(Color(0xFF22D3EE), Color(0xFFE879F9), Color(0xFFFDE68A)).forEachIndexed { n, color ->
                drawPath(outline.path, color, style = Stroke(2.5.dp.toPx(), pathEffect = dash(160f * k, 840f * k, (t * 300f + n * 333f) * k)))
            }
        }
        drawContent()
        scale(u, u, Offset.Zero) { plateFront(i, tint, t, w) }
    }
}

private fun DrawScope.plateBack(i: Int, c: Color, t: Float, w: Float) {
    if (i >= 1) drawPath(Path().apply { moveTo(w - 14f, 4f); lineTo(w + 16f + sin(t * 3f) * 3f, 26f); lineTo(w - 14f, 48f); close() }, c, alpha = 0.5f)
    if (i >= 3) {
        val tip = w + 28f + sin(t * 3f - 0.8f) * 4f
        drawPath(Path().apply { moveTo(w - 6f, 0f); lineTo(tip, 26f); lineTo(w - 6f, 52f) }, c, style = Stroke(3f))
    }
    if (i >= 5) repeat(3) { k -> drawRect(c, Offset(w - 8f + k * 9f, 8f + k * 7f), Size(14f, 36f - k * 14f), alpha = 0.5f + 0.5f * sin(t * 5f - k)) }
    if (i >= 8) translate(14f, 26f) { scale(0.75f, 0.75f, Offset.Zero) { wing(if (i >= 12) Gold else c, t, if (i >= 11) 4 else 3) } }
    if (i >= 14) translate(w + 22f, 26f) { scale(-0.75f, 0.75f, Offset.Zero) { wing(Gold, t, 4) } }
}

private fun DrawScope.plateFront(i: Int, c: Color, t: Float, w: Float) {
    if (i >= 2) repeat(((w - 80f) / 14f).toInt().coerceIn(0, 12)) { k -> drawRect(c, Offset(62f + k * 14f, 53f), Size(7f, 3f + abs(sin(t * 6f + k)) * 7f)) }
    if (i >= 4) {
        val p = Path().apply { moveTo(30f, 0f) }
        var x = 40f
        var k = 0
        while (x < w - 20f) {
            p.lineTo(x, -3f + sin(t * 7f + k) * 3f)
            x += 11f
            k++
        }
        drawPath(p, Color.White, style = Stroke(1.5f))
    }
    if (i >= 6) gem(w, 26f, 10f + sin(t * 4f) * 2f, c)
    if (i >= 9) listOf(-18f, 0f, 18f).forEach { d -> drawCircle(c, 8f, Offset(w / 2 + d, 56f), style = Stroke(2.5f)) }
    if (i >= 10) repeat(2) { k ->
        val p = (t + k * 0.5f) % 1f
        val x = w + 6f + p * 22f
        drawPath(Path().apply { moveTo(x, 4f); quadraticTo(x + 16f, 26f, x, 48f) }, Color.White, alpha = 1f - p, style = Stroke(2f))
    }
    if (i >= 11) {
        gem(w / 2, -2f, 11f, c)
        gem(w / 2 - 40f, 0f, 6f, c)
        gem(w / 2 + 40f, 0f, 6f, c)
    }
    if (i >= 12) {
        translate(23f, -8f) { scale(0.65f, 0.65f, Offset.Zero) { crown(0f, sin(t * 2.5f) * 2f, c) } }
        repeat(14) { k ->
            val p = (t * 0.5f + k * 0.171f) % 1f
            drawCircle(Gold, 1.8f, Offset(30f + (k * 67) % w.toInt().coerceAtLeast(1), 70f - p * 80f), alpha = sin(p * PI.toFloat()))
        }
    }
    if (i >= 13) {
        rotate(-6f, Offset(w / 2, 26f)) { drawOval(c, Offset(-10f, -6f), Size(w + 20f, 64f), alpha = 0.6f, style = Stroke(1.5f)) }
        drawCircle(Color.White, 4f, Offset(w / 2 + (w / 2 + 10f) * cos(t * 2f), 26f + 32f * sin(t * 2f)))
    }
}

/** Progres ke gelar berikutnya: isi bergradasi, kilau berjalan, dan kepala bercahaya. */
@Composable
fun TitleProgressBar(fraction: Float, from: Color, to: Color, modifier: Modifier = Modifier) {
    val time = rememberFxTime()
    Canvas(modifier.fillMaxWidth().height(22.dp)) {
        val t = time.value
        val bar = 10.dp.toPx()
        val top = (size.height - bar) / 2
        val corner = CornerRadius(bar / 2)
        drawRoundRect(Color.White.copy(alpha = 0.08f), Offset(0f, top), Size(size.width, bar), corner)
        drawRoundRect(from.copy(alpha = 0.35f), Offset(0f, top), Size(size.width, bar), corner, style = Stroke(1.dp.toPx()))
        val end = (size.width * fraction).coerceIn(bar, size.width)
        drawRoundRect(Brush.horizontalGradient(listOf(from, to), 0f, end), Offset(0f, top), Size(end, bar), corner)
        val x = (t * 0.5f % 1f) * end
        drawRoundRect(
            Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent), x - bar * 2, x + bar * 2),
            Offset(0f, top), Size(end, bar), corner,
        )
        val head = Offset((end - bar / 2).coerceAtLeast(bar / 2), size.height / 2)
        val glow = bar * (1f + 0.25f * sin(t * 4f))
        drawCircle(Brush.radialGradient(listOf(to.copy(alpha = 0.8f), Color.Transparent), head, glow), glow, head)
        drawCircle(Color.White, bar * 0.36f, head)
    }
}
