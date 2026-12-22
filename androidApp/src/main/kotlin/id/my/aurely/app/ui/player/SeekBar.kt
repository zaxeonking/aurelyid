package id.my.aurely.app.ui.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.shared.domain.track.formatDuration
import kotlin.math.roundToInt

private val Thumb = 12.dp
private val TrackHeight = 4.dp
private val TimeWidth = 40.dp

@Composable
fun MvSeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fullPlayer: Boolean = false,
    thumbColor: Color = if (MvTheme.colors.isDark) Color.White else MvTheme.colors.ink,
    touchHeight: Dp? = null,
) {
    val c = MvTheme.colors
    val thumb = if (fullPlayer) 10.dp else Thumb
    val trackHeight = TrackHeight
    val seekable = enabled && durationMs > 0
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var widthPx by remember { mutableIntStateOf(0) }
    val shownMs = dragFraction?.let { (it * durationMs).toLong() } ?: positionMs
    val rawFraction =
        dragFraction ?: if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val motion = MvTheme.motion
    val dragging = dragFraction != null
    val smooth by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = if (dragging || motion.reduce) tween(0) else tween(durationMillis = motion.ms(90), easing = LinearEasing),
        label = "seekFraction",
    )
    val fraction = if (dragging) rawFraction else smooth
    val thumbSize by animateDpAsState(
        targetValue = if (dragging) thumb * 1.5f else thumb,
        animationSpec = if (motion.reduce) tween(0) else spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMedium),
        label = "seekThumb",
    )
    val trackNow by animateDpAsState(
        targetValue = if (dragging) trackHeight + 2.dp else trackHeight,
        animationSpec = tween(motion.ms(140), easing = motion.standard),
        label = "seekTrack",
    )
    val seekLabel = stringResource(R.string.player_seek)
    val timeStyle = MvTheme.type.caption.copy(color = c.inkMuted)
    val stateText =
        stringResource(R.string.player_seek_state, formatMs(shownMs), formatMs(durationMs))

    fun fractionAt(x: Float): Float = if (widthPx > 0) (x / widthPx).coerceIn(0f, 1f) else 0f

    Column(modifier = modifier.fillMaxWidth()) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!fullPlayer) {
            BasicText(
                formatMs(shownMs),
                style = timeStyle.copy(textAlign = TextAlign.Start),
                modifier = Modifier.width(TimeWidth),
            )
        }
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .height(touchHeight ?: if (fullPlayer) 32.dp else MvTheme.dims.touch)
                    .onSizeChanged { widthPx = it.width }
                    .semantics {
                        contentDescription = seekLabel
                        stateDescription = stateText
                        progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                        if (seekable) {
                            setProgress { target ->
                                onSeek((target.coerceIn(0f, 1f) * durationMs).toLong())
                                true
                            }
                        }
                    }
                    .pointerInput(seekable, durationMs) {
                        if (seekable) {
                            detectTapGestures { offset -> onSeek((fractionAt(offset.x) * durationMs).toLong()) }
                        }
                    }
                    .pointerInput(seekable, durationMs) {
                        if (seekable) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset -> dragFraction = fractionAt(offset.x) },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    dragFraction = fractionAt(change.position.x)
                                },
                                onDragEnd = {
                                    dragFraction?.let { onSeek((it * durationMs).toLong()) }
                                    dragFraction = null
                                },
                                onDragCancel = { dragFraction = null },
                            )
                        }
                    },
            contentAlignment = Alignment.CenterStart,
        ) {
            val shape = MvTheme.shapes.control
            val trackAlpha = if (enabled) 1f else 0.45f
            Box(Modifier.fillMaxWidth().height(trackNow).clip(shape).alpha(trackAlpha).background(c.veil(0.15f)))
            Box(Modifier.fillMaxWidth(fraction).height(trackNow).clip(shape).alpha(trackAlpha).background(c.accent))
            if (seekable) {
                val density = LocalDensity.current
                val thumbPx = with(density) { thumbSize.toPx() }
                val restPx = with(density) { thumb.toPx() }
                Box(
                    Modifier
                        .offset { IntOffset(((widthPx - restPx) * fraction - (thumbPx - restPx) / 2f).roundToInt(), 0) }
                        .size(thumbSize)
                        .clip(shape)
                        .background(thumbColor),
                )
            }
        }
        if (!fullPlayer) {
            BasicText(
                formatMs(durationMs),
                style = timeStyle.copy(textAlign = TextAlign.End),
                modifier = Modifier.width(TimeWidth),
            )
        }
    }
    if (fullPlayer) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BasicText(formatMs(shownMs), style = timeStyle)
            BasicText(formatMs(durationMs), style = timeStyle)
        }
    }
    }
}

private fun formatMs(ms: Long): String = formatDuration(ms / 1000.0)
