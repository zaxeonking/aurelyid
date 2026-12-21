package com.musicverse.app.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState

/**
 * Gulir ke paling atas dengan satu gerak mulus (kurva melambat di ujung), bukan `animateScrollToItem(0)` yang
 * menggulir per item lalu melompat saat jauh. Jarak diperkirakan dari rata-rata tinggi item yang terlihat;
 * durasi mengikuti jarak (320-650 ms). Sisa selisih kecil di akhir dirapikan tanpa terasa. Sentuhan pengguna
 * di tengah jalan membatalkan gerakan (prioritas gulir biasa).
 */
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
            // Negatif = ke atas. Item bisa lebih pendek dari perkiraan: berhenti saja bila sudah mentok.
            scrollBy(-d)
        }
    }
    if (firstVisibleItemIndex != 0 || firstVisibleItemScrollOffset != 0) scrollToItem(0)
}
