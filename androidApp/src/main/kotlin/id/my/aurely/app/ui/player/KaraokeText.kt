package id.my.aurely.app.ui.player

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.shared.domain.lyrics.LyricWord
import id.my.aurely.shared.domain.lyrics.activeWordIndex
import id.my.aurely.shared.domain.lyrics.wordFill

private const val FEATHER = 0.2f

private const val FEATHER_EM = 0.9f

private const val ZOOM = 0.09f
private const val LIFT_EM = 0.16f

private const val WORD_EMPHASIS = false

private const val FRONT_TAU_S = 0.025f

private const val FRONT_LEAD_S = 0.02

private const val GLOW_TAIL_S = 0.35

@Composable
internal fun KaraokeText(
    words: List<LyricWord>,
    now: () -> Double,
    playing: Boolean,
    style: TextStyle,
    rest: Color,
    lit: Color,
    glow: Color,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    emphasis: Boolean = true,
    onActive: (Int) -> Unit = {},
    onTextLayout: (TextLayoutResult) -> Unit = {},
) {
    val reduce = MvTheme.motion.reduce
    val fancy = WORD_EMPHASIS && emphasis && !reduce
    val measurer = rememberTextMeasurer()
    val text = remember(words) { buildString { words.forEach { append(it.text) } } }
    val starts = remember(words) { IntArray(words.size).also { var at = 0; words.forEachIndexed { i, w -> it[i] = at; at += w.text.length } } }

    val nowState by rememberUpdatedState(now)
    val onActiveState by rememberUpdatedState(onActive)
    val onLayoutState by rememberUpdatedState(onTextLayout)

    val frozen = LocalMiniMotionFrozen.current
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(words, playing) {
        var last = -2
        while (true) {
            withFrameNanos { if (!frozen()) frame = it }
            val index = activeWordIndex(words, nowState()).coerceAtLeast(0)
            if (index != last) {
                last = index
                onActiveState(index)
            }
            if (!playing) break
        }
    }

    val holder = remember { LayoutBox() }
    val segs = remember(words) { Segments(words.size) }
    val fills = remember(words) { DoubleArray(words.size) }
    val smoother = remember(words) { FrontSmoother() }
    val restPath = remember { Path() }
    val litPath = remember { Path() }
    val wordStyle = style.copy(color = Color.White, textAlign = TextAlign.Start)
    val wordLayouts = remember(words, wordStyle) { arrayOfNulls<TextLayoutResult>(words.size) }

    BasicText(
        text = text,
        style = style.copy(color = Color.Transparent),
        maxLines = if (singleLine) 1 else Int.MAX_VALUE,
        softWrap = !singleLine,
        onTextLayout = {
            holder.layout = it
            onLayoutState(it)
        },
        modifier =
            modifier.drawBehind {
                if (frame < 0L) return@drawBehind
                val layout = holder.layout ?: return@drawBehind
                if (segs.layout !== layout) segs.build(layout, starts, words)
                val t = nowState() + (if (playing) FRONT_LEAD_S else 0.0)
                val fontPx = (if (style.fontSize.isSpecified) style.fontSize else 16.sp).toPx()

                val n = layout.lineCount
                if (segs.done.size != n) { segs.done = FloatArray(n); segs.front = FloatArray(n) }
                val done = segs.done
                val front = segs.front
                for (l in 0 until n) {
                    done[l] = layout.getLineLeft(l)
                    front[l] = done[l]
                }
                for (i in words.indices) {
                    val raw = wordFill(words[i], t)
                    val f = if (reduce) (if (raw > 0.0) 1.0 else 0.0) else raw
                    fills[i] = f
                    if (f <= 0.0) continue
                    val rects = segs.rects[i]
                    val ls = segs.lines[i]
                    val total = rects.sumOf { (it.right - it.left).toDouble() }.coerceAtLeast(1.0)
                    var before = 0.0
                    for (k in rects.indices) {
                        val r = rects[k]
                        val w = (r.right - r.left).toDouble().coerceAtLeast(1.0)
                        val local = ((f * total - before) / w).coerceIn(0.0, 1.0).toFloat()
                        before += w
                        val l = ls[k]
                        if (local >= 1f) {
                            if (r.right > done[l]) done[l] = r.right
                            if (r.right > front[l]) front[l] = r.right
                        } else if (local > 0f) {
                            val x = r.left + local * w.toFloat()
                            if (x > front[l]) front[l] = x
                        }
                    }
                }
                val featherPx = fontPx * FEATHER_EM
                val pad = fontPx
                smoother.step(front, done, snap = !playing || reduce, backSnapPx = fontPx * 2f)
                for (l in 0 until n) {
                    val top = layout.getLineTop(l)
                    val bottom = layout.getLineBottom(l)
                    val left = layout.getLineLeft(l)
                    val right = layout.getLineRight(l)
                    val lineL = left - pad
                    val lineR = right + pad
                    val x = front[l].coerceIn(left, right)
                    if (x <= left + 0.01f) {
                        clipRect(lineL, top, lineR, bottom) { drawText(layout, color = rest) }
                    } else {
                        val p = ((x - left) / (right - left).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val startX = x - featherPx * (1f - p)
                        val endX = startX + featherPx
                        clipRect(lineL, top, lineR, bottom) {
                            drawText(layout, brush = Brush.horizontalGradient(0f to lit, 1f to rest, startX = startX, endX = endX), alpha = 1f)
                        }
                    }
                }
            },
    )
}

private class FrontSmoother {
    private var stage1 = FloatArray(0)
    private var shown = FloatArray(0)
    private var lastNanos = 0L

    fun step(
        front: FloatArray,
        done: FloatArray,
        snap: Boolean,
        backSnapPx: Float,
    ) {
        val nowNanos = System.nanoTime()
        val dt = if (lastNanos == 0L) 0f else ((nowNanos - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
        lastNanos = nowNanos
        if (shown.size != front.size) {
            shown = front.copyOf()
            stage1 = front.copyOf()
        }
        val k = if (snap || dt <= 0f) 1f else 1f - kotlin.math.exp(-dt / FRONT_TAU_S)
        for (l in front.indices) {
            val target = front[l]
            if (snap || target < shown[l] - backSnapPx) {
                stage1[l] = target
                shown[l] = target
            } else {
                stage1[l] += (target - stage1[l]) * k
                shown[l] += (stage1[l] - shown[l]) * k
            }
            front[l] = shown[l]
            if (done[l] > shown[l]) done[l] = shown[l]
        }
    }
}

private class LayoutBox {
    var layout: TextLayoutResult? = null
}

private class Segments(
    count: Int,
) {
    var layout: TextLayoutResult? = null
    var rects: Array<Array<Rect>> = Array(count) { emptyArray() }
    var lines: Array<IntArray> = Array(count) { IntArray(0) }
    var done: FloatArray = FloatArray(0)
    var front: FloatArray = FloatArray(0)

    fun build(
        layout: TextLayoutResult,
        starts: IntArray,
        words: List<LyricWord>,
    ) {
        val len = layout.layoutInput.text.length
        lines =
            Array(words.size) { i ->
                val s = starts[i].coerceAtMost(len)
                val e = (starts[i] + words[i].text.length).coerceAtMost(len)
                if (e <= s) IntArray(0) else { val first = layout.getLineForOffset(s); IntArray(layout.getLineForOffset(e - 1) - first + 1) { first + it } }
            }
        rects =
            Array(words.size) { i ->
                val s = starts[i].coerceAtMost(len)
                val e = (starts[i] + words[i].text.length).coerceAtMost(len)
                if (e <= s) {
                    emptyArray()
                } else {
                    val first = layout.getLineForOffset(s)
                    val last = layout.getLineForOffset(e - 1)
                    Array(last - first + 1) { k ->
                        val line = first + k
                        val ls = maxOf(s, layout.getLineStart(line))
                        val le = minOf(e, layout.getLineEnd(line))
                        val a = layout.getHorizontalPosition(ls, true)
                        val b = if (le >= layout.getLineEnd(line)) layout.getLineRight(line) else layout.getHorizontalPosition(le, true)
                        Rect(minOf(a, b), layout.getLineTop(line), maxOf(a, b), layout.getLineBottom(line))
                    }
                }
            }
        this.layout = layout
    }
}

private fun smooth(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private fun envelope(f: Float): Float = minOf(smooth(f / 0.18f), smooth((1f - f) / 0.22f))

private fun sweepBrush(
    fill: Float,
    left: Float,
    right: Float,
    rest: Color,
    lit: Color,
): Brush {
    val end = (fill * (1f + FEATHER)).coerceIn(0f, 1f)
    val start = (fill * (1f + FEATHER) - FEATHER).coerceIn(0f, end)
    return Brush.horizontalGradient(0f to lit, start to lit, end to rest, 1f to rest, startX = left, endX = right)
}

private fun DrawScope.drawActiveWord(
    wordLayout: TextLayoutResult,
    seg: Rect,
    fill: Float,
    fontPx: Float,
    rest: Color,
    lit: Color,
    glow: Color,
    fancy: Boolean,
) {
    val w = (seg.right - seg.left).coerceAtLeast(1f)
    val e = if (fancy) envelope(fill) else 0f
    val zoom = 1f + ZOOM * e
    val lift = fontPx * LIFT_EM * e
    val pivot = Offset(w / 2f, (seg.bottom - seg.top) * 0.85f)
    withTransform({
        translate(seg.left, seg.top - lift)
        scale(zoom, zoom, pivot)
    }) {
        val shadow = if (e > 0.02f) Shadow(glow.copy(alpha = 0.9f * e), Offset.Zero, fontPx * 0.9f * e) else null
        drawText(wordLayout, brush = sweepBrush(fill, 0f, w, rest, lit), alpha = 1f, shadow = shadow)
    }
}

private fun DrawScope.drawGlow(
    rects: Array<Rect>,
    fill: Double,
    word: LyricWord,
    t: Double,
    fontPx: Float,
    glow: Color,
) {
    val seg = rects.lastOrNull() ?: return
    val w = (seg.right - seg.left).coerceAtLeast(1f)
    val alpha: Float
    val edge: Float
    if (fill < 1.0) {
        val f = fill.toFloat()
        edge = (f * (1f + FEATHER) - FEATHER / 2f).coerceIn(0f, 1f)
        alpha = 0.42f * minOf(1f, f * 6f)
    } else {
        edge = 1f
        alpha = 0.42f * (1.0 - (t - word.end) / GLOW_TAIL_S).coerceIn(0.0, 1.0).toFloat()
    }
    if (alpha <= 0.01f) return
    val h = seg.bottom - seg.top
    val center = Offset(seg.left + w * edge, seg.bottom - h * 0.12f)
    val rx = fontPx * 2.6f
    val ry = fontPx * 1.15f
    val brush = Brush.radialGradient(0f to glow.copy(alpha = alpha), 0.45f to glow.copy(alpha = alpha * 0.4f), 1f to Color.Transparent, center = center, radius = rx)
    scale(1f, ry / rx, center) { drawCircle(brush, radius = rx, center = center) }
}
