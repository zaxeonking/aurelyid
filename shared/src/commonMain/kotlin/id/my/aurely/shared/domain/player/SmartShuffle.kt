package id.my.aurely.shared.domain.player

import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.history.recentKey
import id.my.aurely.shared.domain.track.Track
import kotlin.random.Random

const val SMART_SHUFFLE_LOG_LIMIT: Int = 1_500

fun playCountsOf(entries: List<PlayLogEntry>): Map<String, Int> {
    val counts = HashMap<String, Int>()
    for (entry in entries.take(SMART_SHUFFLE_LOG_LIMIT)) {
        counts.merge(recentKey(entry.track), 1, Int::plus)
    }
    return counts
}

internal fun leadArtist(track: Track): String = track.artistText.split(',').first().trimJs().lowercase()

class SmartShuffle(
    private val counts: () -> Map<String, Int>,
    private val random: Random = Random.Default,
    private val nextDouble: () -> Double = { random.nextDouble() },
) : ShuffleStrategy {
    override fun order(
        queue: List<Track>,
        startIndex: Int,
    ): List<Int> {
        if (queue.size < 3) return PlainShuffle(random).order(queue, startIndex)
        val played = counts()
        val hasFirst = startIndex in queue.indices
        val pool = queue.indices.filter { !hasFirst || it != startIndex }.toMutableList()
        fun weightOf(index: Int): Double = 1.0 / (1 + (played[recentKey(queue[index])] ?: 0))

        val order = ArrayList<Int>(queue.size)
        if (hasFirst) order += startIndex
        var previousArtist = if (hasFirst) leadArtist(queue[startIndex]) else ""
        while (pool.isNotEmpty()) {
            var candidates: List<Int> =
                if (previousArtist.isEmpty()) pool else pool.filter { leadArtist(queue[it]) != previousArtist }
            if (candidates.isEmpty()) candidates = pool
            val remaining = HashMap<String, Int>()
            for (index in pool) remaining.merge(leadArtist(queue[index]), 1, Int::plus)
            for ((artist, count) in remaining) {
                if (artist.isNotEmpty() && artist != previousArtist && count * 2 > pool.size) {
                    candidates = candidates.filter { leadArtist(queue[it]) == artist }
                    break
                }
            }
            val total = candidates.sumOf { weightOf(it) }
            var pick = nextDouble() * total
            var chosen = candidates.last()
            for (index in candidates) {
                pick -= weightOf(index)
                if (pick < 0) {
                    chosen = index
                    break
                }
            }
            pool.remove(chosen)
            order += chosen
            previousArtist = leadArtist(queue[chosen])
        }
        return order
    }
}

class SwitchableShuffle(
    private val smartEnabled: () -> Boolean,
    private val smart: ShuffleStrategy,
    private val plain: ShuffleStrategy = PlainShuffle(),
) : ShuffleStrategy {
    override fun order(
        queue: List<Track>,
        startIndex: Int,
    ): List<Int> = if (smartEnabled()) smart.order(queue, startIndex) else plain.order(queue, startIndex)
}
