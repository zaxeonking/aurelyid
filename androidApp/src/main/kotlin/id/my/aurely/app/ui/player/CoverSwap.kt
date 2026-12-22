package id.my.aurely.app.ui.player

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import id.my.aurely.app.designsystem.MvTheme

internal const val COVER_STIFFNESS = 324f

private const val BACK_WINDOW_MS = 1_500L

object CoverSlide {
    @Volatile
    private var backUntil = 0L

    fun markPrevious() {
        backUntil = SystemClock.uptimeMillis() + BACK_WINDOW_MS
    }

    fun markNext() {
        backUntil = 0L
    }

    fun dir(): Int = if (SystemClock.uptimeMillis() < backUntil) -1 else 1
}

@Composable
internal fun CoverSwap(
    key: String,
    modifier: Modifier = Modifier.fillMaxSize(),
    dir: () -> Int = CoverSlide::dir,
    dragX: () -> Float = { 0f },
    content: @Composable BoxScope.() -> Unit,
) {
    val reduce = MvTheme.motion.reduce
    val slots = remember { HashMap<String, MutableState<@Composable BoxScope.() -> Unit>>() }
    val latest = remember { HashMap<String, @Composable BoxScope.() -> Unit>() }
    val order = remember { ArrayList<String>() }
    if (order.lastOrNull() != key) {
        order.remove(key)
        order.add(key)
        while (order.size > 3) {
            val old = order.removeAt(0)
            slots.remove(old)
            latest.remove(old)
        }
    }
    val slot = slots.getOrPut(key) { mutableStateOf(content) }
    if (latest[key] !== content) {
        latest[key] = content
        slot.value = content
    }
    AnimatedContent(
        targetState = key,
        modifier = modifier,
        transitionSpec = {
            if (reduce) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                val d = dir()
                slideInHorizontally(spring(dampingRatio = 1f, stiffness = COVER_STIFFNESS)) { it * d } togetherWith
                    slideOutHorizontally(spring(dampingRatio = 1f, stiffness = COVER_STIFFNESS)) { -it * d }
            }
        },
        label = "coverSwap",
    ) { k ->
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = dragX() }) { slots[k]?.value?.invoke(this) }
    }
}
