package id.my.aurely.shared.domain.player

import id.my.aurely.shared.domain.track.Track

data class ResolvedQueue(
    val tracks: List<Track>,
    val index: Int,
)

data class IndexedTrack(
    val track: Track,
    val index: Int,
)

fun resolveQueueForTrack(
    playlist: List<Track>,
    track: Track,
    indexHint: Int,
): ResolvedQueue {
    if (playlist.getOrNull(indexHint)?.id == track.id) return ResolvedQueue(playlist, indexHint)
    val found = playlist.indexOfFirst { it.id == track.id }
    if (found != -1) return ResolvedQueue(playlist, found)
    return ResolvedQueue(listOf(track), 0)
}

fun resolveQueueForPlayAll(tracks: List<Track>): ResolvedQueue? =
    if (tracks.isNotEmpty()) ResolvedQueue(tracks, 0) else null

fun upcomingTracks(
    queue: List<Track>,
    current: Int?,
    order: List<Int>?,
): List<IndexedTrack> {
    if (!isValidIndex(queue.size, current) || current == null) return emptyList()
    if (order != null && isOrderUsable(order, queue.size, current)) {
        return order.drop(order.indexOf(current) + 1).map { IndexedTrack(queue[it], it) }
    }
    return queue.drop(current + 1).mapIndexed { offset, track -> IndexedTrack(track, current + 1 + offset) }
}
