package id.my.aurely.app.designsystem

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.floor

@Stable
class MvScrollTrack {
    var top by mutableFloatStateOf(Float.NaN)
        internal set

    var height by mutableFloatStateOf(0f)
        internal set
}

private fun Modifier.mvTrack(track: MvScrollTrack): Modifier =
    onGloballyPositioned { c ->
        if (c.isAttached) {
            track.top = c.positionInWindow().y
            track.height = c.size.height.toFloat()
        }
    }

private fun entryProgress(top: Float, winH: Float, zone: Float, lag: Float): Float {
    if (top.isNaN() || winH <= 0f) return 1f
    val raw = (winH - top) / (winH * zone)
    return (raw - lag).coerceIn(0f, 1f)
}

private fun easeOut(p: Float): Float {
    val q = 1f - p
    return 1f - q * q * q
}

@Composable
private fun windowHeightPx(): Float {
    val cfg = LocalConfiguration.current
    val density = LocalDensity.current
    return with(density) { cfg.screenHeightDp.dp.toPx() }
}

@Composable
fun Modifier.mvFadeUp(
    distance: Dp = 28.dp,
    zone: Float = 0.16f,
    lag: Float = 0f,
): Modifier {
    if (MvTheme.motion.reduce) return this
    val track = remember { MvScrollTrack() }
    val winH = windowHeightPx()
    val distPx = with(LocalDensity.current) { distance.toPx() }
    return this
        .mvTrack(track)
        .graphicsLayer {
            val p = easeOut(entryProgress(track.top, winH, zone, lag))
            alpha = p
            translationY = (1f - p) * distPx
        }
}

@Composable
fun Modifier.mvStagger(
    stepIndex: Int,
    step: Float = 0.22f,
    distance: Dp = 24.dp,
    zone: Float = 0.2f,
): Modifier = mvFadeUp(distance = distance, zone = zone, lag = stepIndex.coerceAtLeast(0) * step)

@Composable
fun Modifier.mvScaleIn(
    from: Float = 0.86f,
    zone: Float = 0.24f,
): Modifier {
    if (MvTheme.motion.reduce) return this
    val track = remember { MvScrollTrack() }
    val winH = windowHeightPx()
    return this
        .mvTrack(track)
        .graphicsLayer {
            val p = easeOut(entryProgress(track.top, winH, zone, 0f))
            val s = from + (1f - from) * p
            scaleX = s
            scaleY = s
            alpha = 0.35f + 0.65f * p
        }
}

@Composable
fun Modifier.mvDriftX(
    distance: Dp = 48.dp,
    direction: Int = 1,
    zone: Float = 0.3f,
): Modifier {
    if (MvTheme.motion.reduce) return this
    val track = remember { MvScrollTrack() }
    val winH = windowHeightPx()
    val distPx = with(LocalDensity.current) { distance.toPx() }
    val sign = if (direction >= 0) 1f else -1f
    return this
        .mvTrack(track)
        .graphicsLayer {
            val p = easeOut(entryProgress(track.top, winH, zone, 0f))
            translationX = sign * (1f - p) * distPx
            alpha = 0.4f + 0.6f * p
        }
}

@Composable
fun Modifier.mvParallax(
    scrollPx: () -> Float,
    factor: Float = 0.3f,
    maxShift: Dp = 90.dp,
    fadeOver: Dp = 240.dp,
): Modifier {
    if (MvTheme.motion.reduce) return this
    val density = LocalDensity.current
    val maxPx = with(density) { maxShift.toPx() }
    val fadePx = with(density) { fadeOver.toPx() }
    return this.graphicsLayer {
        val s = scrollPx().coerceAtLeast(0f)
        translationY = (s * factor).coerceAtMost(maxPx)
        if (fadePx > 0f) alpha = (1f - s / fadePx).coerceIn(0f, 1f)
    }
}

fun Modifier.mvStickyBar(
    progress: () -> Float,
    background: Color,
    line: Color,
): Modifier =
    this.drawBehind {
        val p = progress().coerceIn(0f, 1f)
        if (p > 0f) {
            drawRect(background.copy(alpha = background.alpha * p))
            drawRect(line.copy(alpha = line.alpha * p), topLeft = Offset(0f, size.height - 1f), size = Size(size.width, 1f))
        }
    }

@Composable
fun MvScrollProgressBar(
    progress: () -> Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 2.dp,
    track: Color = Color.Transparent,
) {
    if (MvTheme.motion.reduce) return
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .drawBehind {
                if (track.alpha > 0f) drawRect(track)
                val p = progress().coerceIn(0f, 1f)
                if (p > 0f) drawRect(color, size = Size(size.width * p, size.height))
            },
    )
}

@Composable
fun MvWordReveal(
    text: String,
    style: TextStyle,
    litColor: Color,
    dimColor: Color,
    modifier: Modifier = Modifier,
    zone: Float = 0.45f,
    maxLines: Int = Int.MAX_VALUE,
) {
    val words = remember(text) { text.split(' ').filter { it.isNotEmpty() } }
    if (MvTheme.motion.reduce || words.isEmpty()) {
        BasicText(text, style = style.copy(color = litColor), modifier = modifier, maxLines = maxLines)
        return
    }
    val track = remember { MvScrollTrack() }
    val winH = windowHeightPx()
    val lit by remember(words.size, winH, zone) {
        derivedStateOf {
            val p = entryProgress(track.top, winH, zone, 0f)
            floor(p * words.size).toInt().coerceIn(0, words.size)
        }
    }
    val annotated: AnnotatedString =
        remember(words, lit, litColor, dimColor) {
            buildAnnotatedString {
                words.forEachIndexed { i, w ->
                    withStyle(SpanStyle(color = if (i < lit) litColor else dimColor)) { append(w) }
                    if (i != words.lastIndex) append(' ')
                }
            }
        }
    BasicText(annotated, style = style, modifier = modifier.mvTrack(track), maxLines = maxLines)
}

fun LazyListState.mvScrollPx(): Float =
    if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset.toFloat() else 100_000f

fun LazyListState.mvProgress(): Float {
    val info = layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo
    if (total == 0 || visible.isEmpty()) return 0f
    val first = visible.first()
    val frac = if (first.size > 0) (-first.offset).coerceAtLeast(0).toFloat() / first.size else 0f
    val scrollable = (total - visible.size).coerceAtLeast(1)
    return ((first.index + frac) / scrollable).coerceIn(0f, 1f)
}

fun ScrollState.mvProgress(): Float = if (maxValue <= 0) 0f else (value.toFloat() / maxValue).coerceIn(0f, 1f)
