package id.my.aurely.shared.domain.player

import id.my.aurely.shared.domain.track.Track

const val MAX_SAVED_QUEUE: Int = 500

data class SavedSession(
    val queue: List<Track>,
    val index: Int,
    val shuffleOrder: List<Int>?,
    val positionSeconds: Double,
)

fun isValidIndex(
    size: Int,
    index: Int?,
): Boolean = index != null && index >= 0 && index < size

fun isOrderUsable(
    order: List<Int>?,
    length: Int,
    index: Int?,
): Boolean = order != null && order.size == length && index != null && order.contains(index)

data class SaveWindow(
    val queue: List<Track>,
    val index: Int,
    val shuffleOrder: List<Int>?,
)

fun windowForSave(
    queue: List<Track>,
    index: Int,
    shuffleOrder: List<Int>?,
): SaveWindow {
    if (queue.size <= MAX_SAVED_QUEUE) return SaveWindow(queue, index, shuffleOrder)
    val start = maxOf(0, minOf(index - MAX_SAVED_QUEUE / 2, queue.size - MAX_SAVED_QUEUE))
    return SaveWindow(queue.subList(start, start + MAX_SAVED_QUEUE).toList(), index - start, null)
}
