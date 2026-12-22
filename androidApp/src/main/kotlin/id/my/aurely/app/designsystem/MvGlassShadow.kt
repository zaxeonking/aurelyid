package id.my.aurely.app.designsystem

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max

class MvShadowLayer(val offsetY: Dp, val blur: Dp, val color: Color)

private const val STEP_DP = 1.5f

private fun erf(x: Float): Float {
    val a = abs(x)
    val t = 1f / (1f + 0.3275911f * a)
    val y = 1f - (((((1.061405429f * t - 1.453152027f) * t) + 1.421413741f) * t - 0.284496736f) * t + 0.254829592f) * t * exp(-a * a)
    return if (x < 0f) -y else y
}

private fun tail(z: Float): Float = 0.5f * (1f - erf(z / 1.4142135f))

private fun roundedPath(left: Float, top: Float, right: Float, bottom: Float, radius: Float): Path =
    Path().apply {
        val r = max(radius, 0f)
        addRoundRect(RoundRect(left, top, right, bottom, r, r))
    }

private fun softLayers(sigma: Float, start: Float, end: Float, peak: Float, steps: Int): List<Pair<Float, Float>> {
    val ds = FloatArray(steps + 1) { start + (end - start) * it / steps }
    val t = FloatArray(steps + 2) { if (it > steps) 0f else peak * tail(ds[it] / sigma) }
    return List(steps + 1) { j -> ds[j] to (1f - (1f - t[j]) / (1f - t[j + 1])).coerceIn(0f, 1f) }
}

fun DrawScope.drawOuterShadows(radius: Dp, layers: List<MvShadowLayer>) {
    val w = size.width
    val h = size.height
    val r = radius.toPx()
    clipPath(roundedPath(0f, 0f, w, h, r), ClipOp.Difference) {
        for (layer in layers) {
            val sigma = layer.blur.toPx() / 2f
            if (sigma <= 0f) continue
            val dy = layer.offsetY.toPx()
            val steps = ceil(4f * sigma / STEP_DP.dp.toPx()).toInt().coerceIn(6, 28)
            for ((d, a) in softLayers(sigma, -2f * sigma, 2f * sigma, layer.color.alpha, steps)) {
                if (a <= 0.0005f) continue
                val lw = w + 2f * d
                val lh = h + 2f * d
                if (lw <= 0f || lh <= 0f) continue
                drawRoundRect(
                    color = layer.color.copy(alpha = a),
                    topLeft = Offset(-d, dy - d),
                    size = Size(lw, lh),
                    cornerRadius = CornerRadius(max(r + d, 0f)),
                )
            }
        }
    }
}

fun Modifier.mvLayeredShadow(radius: Dp, layers: List<MvShadowLayer>): Modifier =
    drawBehind { drawOuterShadows(radius, layers) }

fun DrawScope.drawInsetLine(radius: Dp, inset: Dp, dy: Dp, color: Color) {
    val w = size.width
    val h = size.height
    val i = inset.toPx()
    val r = radius.toPx() - i
    val d = dy.toPx()
    clipPath(roundedPath(i, i, w - i, h - i, r)) {
        clipPath(roundedPath(i, i + d, w - i, h - i + d, r), ClipOp.Difference) {
            drawRect(color)
        }
    }
}

fun DrawScope.drawInsetGlow(radius: Dp, inset: Dp, blur: Dp, color: Color) {
    val w = size.width
    val h = size.height
    val i = inset.toPx()
    val r = radius.toPx() - i
    val sigma = blur.toPx() / 2f
    if (sigma <= 0f) return
    val steps = ceil(2f * sigma / STEP_DP.dp.toPx()).toInt().coerceIn(4, 20)
    clipPath(roundedPath(i, i, w - i, h - i, r)) {
        for ((s, a) in softLayers(sigma, 0f, 2f * sigma, color.alpha, steps)) {
            if (a <= 0.0005f || s <= 0f) continue
            if (2f * (i + s) >= minOf(w, h)) continue
            clipPath(roundedPath(i + s, i + s, w - i - s, h - i - s, r - s), ClipOp.Difference) {
                drawRect(color.copy(alpha = a))
            }
        }
    }
}
