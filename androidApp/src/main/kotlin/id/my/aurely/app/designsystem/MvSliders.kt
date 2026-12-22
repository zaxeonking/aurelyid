package id.my.aurely.app.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.random.Random

private class SliderRow(val y: Float, val gap: Float, val knobOff: Float) {
    val minD get() = 3f - gap
    val maxD get() = 17f - gap
}

private val SLIDER_ROWS =
    listOf(
        SliderRow(y = 4f, gap = 10f, knobOff = 4f),
        SliderRow(y = 12f, gap = 8f, knobOff = 0f),
        SliderRow(y = 20f, gap = 12f, knobOff = 4f),
    )

private const val SLIDER_GAP = 4f
private const val SLIDER_MIN_TRAVEL = 5f

@Composable
fun MvSlidersButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MvTheme.colors.inkMuted,
    boxSize: Dp = MvTheme.dims.touch,
    iconSize: Dp = MvTheme.dims.iconLarge,
) {
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.control
    var tick by remember { mutableIntStateOf(0) }
    Box(
        modifier =
            modifier
                .mvPressScale(source, pressedScale = 0.9f)
                .size(boxSize)
                .clip(shape)
                .mvFocusRing(source, shape)
                .mvClickable(source, true) {
                    tick++
                    onClick()
                },
        contentAlignment = Alignment.Center,
    ) {
        MvSlidersGlyph(tick = tick, tint = tint, size = iconSize, contentDescription = contentDescription)
    }
}

@Composable
fun MvSlidersGlyph(
    tick: Int,
    tint: Color,
    size: Dp,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val offsets = remember { List(SLIDER_ROWS.size) { Animatable(0f) } }
    val slideMs = MvTheme.motion.ms(190)
    LaunchedEffect(tick, slideMs) {
        if (tick == 0 || slideMs == 0) {
            offsets.forEach { it.snapTo(0f) }
            return@LaunchedEffect
        }
        coroutineScope {
            SLIDER_ROWS.forEachIndexed { i, row ->
                launch {
                    delay(i * 70L)
                    var last = offsets[i].value
                    repeat(2) {
                        var target: Float
                        do {
                            target = row.minD + Random.nextFloat() * (row.maxD - row.minD)
                        } while (abs(target - last) < SLIDER_MIN_TRAVEL)
                        last = target
                        offsets[i].animateTo(target, tween(slideMs, easing = FastOutSlowInEasing))
                    }
                    offsets[i].animateTo(0f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium))
                }
            }
        }
    }
    val semantic =
        if (contentDescription == null) Modifier else Modifier.semantics { this.contentDescription = contentDescription }
    Canvas(modifier.size(size).then(semantic)) {
        val s = this.size.width / 24f
        val stroke = 2f * s
        fun line(
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
        ) = drawLine(tint, Offset(x1 * s, y1 * s), Offset(x2 * s, y2 * s), strokeWidth = stroke, cap = StrokeCap.Round)
        SLIDER_ROWS.forEachIndexed { i, row ->
            val d = offsets[i].value.coerceIn(row.minD, row.maxD)
            val gapStart = row.gap + d
            if (gapStart - 3f > 0.01f) line(3f, row.y, gapStart, row.y)
            if (21f - (gapStart + SLIDER_GAP) > 0.01f) line(gapStart + SLIDER_GAP, row.y, 21f, row.y)
            val knobX = gapStart + row.knobOff
            line(knobX, row.y - 2f, knobX, row.y + 2f)
        }
    }
}
