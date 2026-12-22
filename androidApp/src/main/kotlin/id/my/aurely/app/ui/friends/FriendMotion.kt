package id.my.aurely.app.ui.friends

import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import id.my.aurely.app.designsystem.MvTheme
import kotlinx.coroutines.delay

/**
 * Muncul dengan pegas: geser ([x]/[y] dp), membesar dari [scale], dan memudar masuk. [index] memberi jeda bertingkat.
 * Hanya graphicsLayer (tanpa ukur ulang), dan diam bila animasi dikurangi.
 */
@Composable
internal fun Modifier.friendEnter(
    index: Int = 0,
    x: Int = 0,
    y: Int = 22,
    scale: Float = 0.96f,
    origin: TransformOrigin = TransformOrigin.Center,
    play: Boolean = true,
): Modifier {
    if (MvTheme.motion.reduce) return this
    val p = remember { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (p.value == 1f) return@LaunchedEffect
        delay(if (index in 1..7) index * 40L else 0L)
        p.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 380f))
    }
    return graphicsLayer {
        val v = p.value
        alpha = v.coerceIn(0f, 1f)
        translationX = (1f - v) * x.dp.toPx()
        translationY = (1f - v) * y.dp.toPx()
        scaleX = scale + (1f - scale) * v
        scaleY = scaleX
        transformOrigin = origin
    }
}

/** Baris yang keluar dari tepi daftar mengecil dan meredup mengikuti gulir. */
@Composable
internal fun Modifier.friendScrollFx(state: LazyListState, key: Any): Modifier {
    if (MvTheme.motion.reduce) return this
    return graphicsLayer {
        val info = state.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return@graphicsLayer
        if (item.size <= 0) return@graphicsLayer
        val below = (item.offset + item.size - info.viewportEndOffset).toFloat() / item.size
        val above = (info.viewportStartOffset - item.offset).toFloat() / item.size
        val out = maxOf(below, above).coerceIn(0f, 1f)
        scaleX = 1f - 0.08f * out
        scaleY = scaleX
        alpha = 1f - 0.55f * out
    }
}

/** Denyut pelan untuk titik penanda. */
@Composable
internal fun Modifier.friendPulse(): Modifier {
    if (MvTheme.motion.reduce) return this
    val pulse by rememberInfiniteTransition(label = "friendPulse")
        .animateFloat(0.85f, 1.2f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "scale")
    return graphicsLayer {
        scaleX = pulse
        scaleY = pulse
    }
}

/** Gelembung tiga titik yang melompat bergantian: teman sedang mengetik. */
@Composable
internal fun TypingDots() {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    val t by rememberInfiniteTransition(label = "typing")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "phase")
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).clip(CircleShape).background(c.veil(0.08f)).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        repeat(3) { i ->
            Box(
                Modifier
                    .size(8.dp)
                    .graphicsLayer {
                        // Tiap titik tertinggal sedikit; naik-turun di paruh pertama gilirannya, lalu diam.
                        val p = (t - i * 0.15f + 1f) % 1f
                        val up = if (reduce || p > 0.5f) 0f else kotlin.math.sin(p * 2f * Math.PI.toFloat())
                        translationY = -5.dp.toPx() * up
                        alpha = 0.45f + 0.55f * up
                    }
                    .clip(CircleShape)
                    .background(c.ink),
            )
        }
    }
}
