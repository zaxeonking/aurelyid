package id.my.aurely.app.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState

suspend fun LazyListState.smoothScrollToTop() {
    if (firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0) return
    val visible = layoutInfo.visibleItemsInfo
    val avg = if (visible.isEmpty()) 200f else visible.sumOf { it.size }.toFloat() / visible.size
    val distance = firstVisibleItemIndex * avg + firstVisibleItemScrollOffset
    val duration = (320 + distance / 6f).toInt().coerceIn(320, 650)
    var last = 0f
    scroll {
        animate(0f, distance, animationSpec = tween(duration, easing = FastOutSlowInEasing)) { value, _ ->
            val d = value - last
            last = value
            scrollBy(-d)
        }
    }
    if (firstVisibleItemIndex != 0 || firstVisibleItemScrollOffset != 0) scrollToItem(0)
}
