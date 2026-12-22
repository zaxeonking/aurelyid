package id.my.aurely.shared.domain.player

import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId

fun interface ShuffleStrategy {
    fun order(
        queue: List<Track>,
        startIndex: Int,
    ): List<Int>
}

class PlainShuffle(
    private val random: kotlin.random.Random = kotlin.random.Random.Default,
) : ShuffleStrategy {
    override fun order(
        queue: List<Track>,
        startIndex: Int,
    ): List<Int> {
        val size = queue.size
        if (size <= 0) return emptyList()
        val rest = (0 until size).filter { it != startIndex }.shuffled(random)
        return if (startIndex in 0 until size) listOf(startIndex) + rest else rest
    }
}

fun nextIndex(
    size: Int,
    current: Int?,
    order: List<Int>?,
): Int? {
    if (!isValidIndex(size, current) || current == null) return null
    if (isOrderUsable(order, size, current) && order != null) {
        return order.getOrNull(order.indexOf(current) + 1)?.takeIf { isValidIndex(size, it) }
    }
    return (current + 1).takeIf { it < size }
}

fun previousIndex(
    size: Int,
    current: Int?,
    order: List<Int>?,
): Int? {
    if (!isValidIndex(size, current) || current == null) return null
    if (isOrderUsable(order, size, current) && order != null) {
        return order.getOrNull(order.indexOf(current) - 1)?.takeIf { isValidIndex(size, it) }
    }
    return (current - 1).takeIf { it >= 0 }
}

data class QueueSnapshot(
    val queue: List<Track>,
    val index: Int?,
    val shuffleOrder: List<Int>?,
)

data class QueueEdit(
    val queue: List<Track>,
    val index: Int?,
    val shuffleOrder: List<Int>?,
    val result: QueueAddResult? = null,
)

private fun withUniqueId(
    track: Track,
    queue: List<Track>,
): Track {
    if (!track.id.value.endsWith("-track")) return track
    if (queue.any { it.id == track.id && it.title == track.title && it.artistText == track.artistText }) return track
    val hash = "${track.title}|${track.artistText}".hashCode().toUInt().toString(16)
    return track.copy(id = TrackId("${track.id.value}-$hash"))
}

enum class QueuePosition { Next, End }

internal fun materialize(s: QueueSnapshot): QueueSnapshot {
    val order = s.shuffleOrder
    val idx = s.index
    if (order == null || !isOrderUsable(order, s.queue.size, idx) || idx == null) return s
    val q = order.map { s.queue[it] }
    return QueueSnapshot(q, order.indexOf(idx), List(q.size) { it })
}

fun addToQueue(
    snapshot: QueueSnapshot,
    incoming: Track,
    position: QueuePosition,
    @Suppress("UNUSED_PARAMETER") fromSearch: Boolean,
): QueueEdit {
    val track = withUniqueId(incoming, snapshot.queue)
    if (snapshot.queue.isEmpty() || !isValidIndex(snapshot.queue.size, snapshot.index)) {
        return QueueEdit(listOf(track), 0, null, QueueAddResult.Started)
    }

    val m = materialize(snapshot)
    val cur = m.index!!
    val q = m.queue.toMutableList()
    q.add(if (position == QueuePosition.Next) cur + 1 else q.size, track)
    return QueueEdit(q, cur, m.shuffleOrder?.let { List(q.size) { i -> i } }, QueueAddResult.Added)
}

fun moveUpcoming(
    snapshot: QueueSnapshot,
    from: Int,
    to: Int,
): QueueEdit? {
    if (!isValidIndex(snapshot.queue.size, snapshot.index)) return null
    val m = materialize(snapshot)
    val cur = m.index!!
    val upcoming = m.queue.size - cur - 1
    if (from !in 0 until upcoming || to !in 0 until upcoming) return null
    if (from == to) return QueueEdit(snapshot.queue, snapshot.index, snapshot.shuffleOrder)
    val q = m.queue.toMutableList()
    q.add(cur + 1 + to, q.removeAt(cur + 1 + from))
    return QueueEdit(q, cur, m.shuffleOrder?.let { List(q.size) { i -> i } })
}

fun removeUpcoming(
    snapshot: QueueSnapshot,
    at: Int,
): QueueEdit? {
    if (!isValidIndex(snapshot.queue.size, snapshot.index)) return null
    val m = materialize(snapshot)
    val cur = m.index!!
    val upcoming = m.queue.size - cur - 1
    if (at !in 0 until upcoming) return null
    val q = m.queue.toMutableList()
    q.removeAt(cur + 1 + at)
    return QueueEdit(q, cur, m.shuffleOrder?.let { List(q.size) { i -> i } })
}
