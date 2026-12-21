package com.musicverse.app.ui.player

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvPressScale
import kotlinx.coroutines.launch

private val FlagEase = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0L) / 1000
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

/** Bar progres tebal tanpa titik; menebal saat diseret. Seek dikirim saat jari diangkat. */
@Composable
internal fun FlagshipSeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    badge: String? = null,
    onBadgeClick: () -> Unit = {},
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val duration by rememberUpdatedState(durationMs)
    val played = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val fraction = drag ?: played
    val height by animateDpAsState(if (drag != null) 12.dp else 8.dp, tween(MvTheme.motion.ms(150), easing = FlagEase), label = "seekHeight")
    Column(modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.4f)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(32.dp)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    if (enabled) setProgress { v -> seek((v.coerceIn(0f, 1f) * duration).toLong()); true }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        drag = (down.position.x / size.width).coerceIn(0f, 1f)
                        var cancelled = true
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                val up = !change.pressed
                                change.consume()
                                if (up) { cancelled = false; break }
                                drag = (change.position.x / size.width).coerceIn(0f, 1f)
                            }
                        } finally {
                            val target = drag
                            if (!cancelled && target != null && duration > 0) seek((target * duration).toLong())
                            drag = null
                        }
                    }
                },
        ) {
            val h = height.toPx()
            val top = (size.height - h) / 2f
            val round = CornerRadius(h / 2f)
            drawRoundRect(Color.White.copy(alpha = 0.24f), androidx.compose.ui.geometry.Offset(0f, top), Size(size.width, h), round)
            if (fraction > 0f) {
                drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(0f, top), Size(maxOf(h, size.width * fraction), h), round)
            }
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 24.dp)) {
            val style = MvTheme.type.label.copy(color = Color.White.copy(alpha = 0.82f), fontSize = 12.sp, fontFeatureSettings = "tnum")
            BasicText(clock(drag?.let { (it * durationMs).toLong() } ?: positionMs), modifier = Modifier.align(Alignment.CenterStart), style = style)
            // Badge format dikunci di tengah bar: tidak ikut bergeser saat lebar teks waktu berubah.
            if (badge != null) {
                val shape = RoundedCornerShape(8.dp)
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .clip(shape)
                        .border(1.dp, Color.White.copy(alpha = 0.55f), shape)
                        .clickable(role = Role.Button, onClick = onBadgeClick)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    BasicText(badge, style = MvTheme.type.caption.copy(color = Color.White.copy(alpha = 0.8f), fontWeight = FontWeight.Medium), maxLines = 1)
                }
            }
            BasicText(clock(durationMs), modifier = Modifier.align(Alignment.CenterEnd), style = style)
        }
    }
}

/** Segitiga bersudut tumpul; [dir] 1 = ke kanan, -1 = ke kiri; [double] = dua segitiga bertumpuk (lompat). */
@Composable
private fun SkipButton(dir: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val nudge = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val ms = MvTheme.motion.ms(220)
    Box(
        Modifier
            .size(66.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .mvPressScale(source, pressedScale = 0.88f)
            .mvClickable(source, enabled) {
                onClick()
                scope.launch {
                    nudge.animateTo(1f, tween(ms / 2, easing = FlagEase))
                    nudge.animateTo(0f, tween(ms, easing = FlagEase))
                }
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(42.dp, 31.dp)) {
            val join = 6.dp.toPx()
            val inset = join / 2f
            val w = size.width
            val h = size.height
            val half = w / 2f
            val shift = dir * nudge.value * 5.dp.toPx()
            fun x(v: Float) = (if (dir > 0) v else w - v) + shift
            listOf(0f, half - inset).forEach { start ->
                val path = Path().apply {
                    moveTo(x(start + inset), inset)
                    lineTo(x(start + half + inset), h / 2f)
                    lineTo(x(start + inset), h - inset)
                    close()
                }
                drawPath(path, Color.White)
                drawPath(path, Color.White, style = Stroke(join, join = StrokeJoin.Round))
            }
        }
    }
}

/** Sebelumnya, putar/jeda, berikutnya: ikon putih besar tanpa lingkaran. */
@Composable
internal fun FlagshipTransport(
    isPlaying: Boolean,
    isLoading: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    locked: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        SkipButton(-1, stringResource(R.string.action_previous), canGoPrevious && !locked, onPrevious)
        MvPlayPauseButton(isPlaying, isLoading, onPlayPause, 72.dp, 48.dp, container = Color.Transparent, content = Color.White, guestMute = locked)
        SkipButton(1, stringResource(R.string.action_next), canGoNext && !locked, onNext)
    }
}
