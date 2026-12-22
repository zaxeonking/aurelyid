package id.my.aurely.shared.domain.player

import id.my.aurely.shared.domain.playlist.isPodcastEpisodeTrack
import id.my.aurely.shared.domain.playlist.trackIdentity
import id.my.aurely.shared.domain.track.Track
import kotlin.concurrent.Volatile

enum class QueueKind { Music, Podcast }

object PodcastQueueKnowledge {
    @Volatile
    var identities: Set<String> = emptySet()
}

fun Track.isPodcastForQueue(known: Set<String> = PodcastQueueKnowledge.identities): Boolean =
    isPodcastEpisodeTrack(this) ||
        externalUrl?.contains("open.spotify.com/episode/") == true ||
        (known.isNotEmpty() && trackIdentity(this) in known)

fun Track.queueKind(known: Set<String> = PodcastQueueKnowledge.identities): QueueKind =
    if (isPodcastForQueue(known)) QueueKind.Podcast else QueueKind.Music

data class FilteredQueue(
    val queue: List<Track>,
    val index: Int,
)

fun sameKindQueue(
    queue: List<Track>,
    index: Int,
    known: Set<String> = PodcastQueueKnowledge.identities,
): FilteredQueue {
    if (index !in queue.indices) return FilteredQueue(queue, index)
    val kind = queue[index].queueKind(known)
    if (queue.all { it.queueKind(known) == kind }) return FilteredQueue(queue, index)
    val kept = ArrayList<Track>(queue.size)
    var newIndex = 0
    for ((i, t) in queue.withIndex()) {
        if (i == index) newIndex = kept.size
        if (i == index || t.queueKind(known) == kind) kept += t
    }
    return FilteredQueue(kept, newIndex)
}
