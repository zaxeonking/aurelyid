package id.my.aurely.app.ui.player

import id.my.aurely.app.designsystem.mvAnimatedColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import id.my.aurely.app.designsystem.MvTheme
import kotlinx.coroutines.delay

private const val MARQUEE_PAUSE_MS = 1600L

private const val MARQUEE_SPEED_DP_S = 42f
private const val MARQUEE_RETURN_MS = 700

private const val SHIFT_MS = 300

private const val FIT_SLACK_PX = 1

@Composable
internal fun MiniLyricStrip(
    lyric: MiniLyric,
    playing: Boolean,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 14.sp,
) {
    when (lyric) {
        is MiniLyric.Text -> TextStrip(lyric, modifier, fontSize)
        is MiniLyric.Words -> WordStrip(lyric, playing, modifier, fontSize)
    }
}

@Composable
private fun TextStrip(
    lyric: MiniLyric.Text,
    modifier: Modifier,
    fontSize: TextUnit,
) {
    val c = MvTheme.colors
    val style = MvTheme.type.bodyMedium.copy(color = mvAnimatedColor(if (lyric.dim) c.inkMuted else c.ink).value, fontSize = fontSize, textAlign = TextAlign.Center)
    if (MvTheme.motion.reduce) {
        BasicText(lyric.text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.fillMaxWidth())
        return
    }
    val density = LocalDensity.current.density
    var boxW by remember { mutableIntStateOf(0) }
    var textW by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    val x = remember { Animatable(0f) }
    LaunchedEffect(lyric.text, boxW, textW) {
        if (boxW == 0 || textW == 0) return@LaunchedEffect
        val overflow = (textW - boxW).toFloat()
        if (overflow <= FIT_SLACK_PX) {
            x.snapTo((boxW - textW) / 2f)
            ready = true
            return@LaunchedEffect
        }
        x.snapTo(0f)
        ready = true
        val scrollMs = (overflow / (MARQUEE_SPEED_DP_S * density) * 1000f).toInt().coerceAtLeast(1)
        while (true) {
            delay(MARQUEE_PAUSE_MS)
            x.animateTo(-overflow, tween(scrollMs, easing = LinearEasing))
            delay(MARQUEE_PAUSE_MS)
            x.animateTo(0f, tween(MARQUEE_RETURN_MS, easing = FastOutSlowInEasing))
        }
    }
    Box(modifier.fillMaxWidth().clipToBounds().onSizeChanged { boxW = it.width }) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .onSizeChanged { textW = it.width }
                .graphicsLayer {
                    translationX = x.value
                    alpha = if (ready) 1f else 0f
                },
        ) {
            BasicText(lyric.text, style = style, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun WordStrip(
    lyric: MiniLyric.Words,
    playing: Boolean,
    modifier: Modifier,
    fontSize: TextUnit,
) {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    val words = lyric.words
    val starts = remember(words) { IntArray(words.size).also { var at = 0; words.forEachIndexed { i, w -> it[i] = at; at += w.text.length } } }
    val style = MvTheme.type.bodyMedium.copy(color = c.ink, fontSize = fontSize, textAlign = TextAlign.Start)

    var index by remember(lyric) { mutableIntStateOf(0) }
    var boxW by remember { mutableIntStateOf(0) }
    var textW by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    val layoutHolder = remember { LayoutHolder() }
    val shift = remember { Animatable(0f) }
    LaunchedEffect(index, boxW, textW, words) {
        if (boxW == 0 || textW == 0) return@LaunchedEffect
        val active = index.coerceIn(0, words.lastIndex)
        val overflow = textW - boxW
        val target =
            if (overflow <= FIT_SLACK_PX) {
                (boxW - textW) / 2f
            } else {
                val layout = layoutHolder.layout
                if (layout == null) {
                    0f
                } else {
                    val len = layout.layoutInput.text.length
                    val left = layout.getHorizontalPosition(starts[active].coerceAtMost(len), true)
                    val right = layout.getHorizontalPosition((starts[active] + words[active].text.length).coerceAtMost(len), true)
                    (boxW / 2f - (left + right) / 2f).coerceIn(-overflow.toFloat(), 0f)
                }
            }
        if (!ready || reduce) shift.snapTo(target) else shift.animateTo(target, tween(SHIFT_MS, easing = EaseOut))
        ready = true
    }

    Box(modifier.fillMaxWidth().clipSides().onSizeChanged { boxW = it.width }) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .onSizeChanged { textW = it.width }
                .graphicsLayer {
                    translationX = shift.value
                    alpha = if (ready) 1f else 0f
                },
        ) {
            KaraokeText(
                words = words,
                now = lyric.now,
                playing = playing,
                style = style,
                rest = c.ink.copy(alpha = 0.45f),
                lit = c.ink,
                glow = c.accent,
                singleLine = true,
                onActive = { index = it },
                onTextLayout = { layoutHolder.layout = it },
            )
        }
    }
}

private fun Modifier.clipSides(): Modifier =
    drawWithContent {
        clipRect(left = 0f, top = -size.height * 2f, right = size.width, bottom = size.height * 3f) {
            this@drawWithContent.drawContent()
        }
    }

private class LayoutHolder {
    var layout: TextLayoutResult? = null
}
