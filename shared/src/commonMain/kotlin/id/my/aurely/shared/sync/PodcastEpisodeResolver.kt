package id.my.aurely.shared.sync

import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.search.PODCAST_TRACK_PREFIX
import id.my.aurely.shared.search.PodcastSearchSource
import id.my.aurely.shared.search.sameEpisode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

const val SPOTIFY_EPISODE_ID_PREFIX = "spotify-ep-"

private const val RESOLVE_PARALLEL = 4
private const val RESOLVE_TIMEOUT_MS = 8_000L

private const val RESOLVE_MAX_GAP_S = 120

class PodcastEpisodeResolver(
    private val catalog: PodcastSearchSource,
) {
    suspend fun resolve(
        track: Track,
        claimed: MutableSet<String> = HashSet(),
        claimLock: Mutex = Mutex(),
    ): Track? {
        if (!track.id.value.startsWith(SPOTIFY_EPISODE_ID_PREFIX)) return null
        val show = track.artistText.trim()
        val queries = listOf("$show ${track.title}".trim().take(120), track.title.trim().take(120)).distinct().filter { it.isNotEmpty() }
        for (q in queries) {
            val hits =
                withTimeoutOrNull(RESOLVE_TIMEOUT_MS) { catalog.searchEpisodes(q) }
                    ?.let { (it as? Outcome.Ok)?.value }
                    .orEmpty()
            val hit =
                claimLock.withLock {
                    hits
                        .firstOrNull { h ->
                            h.id.value.startsWith(PODCAST_TRACK_PREFIX) && h.id.value !in claimed &&
                                sameEpisode(track, h) && durationsClose(track, h)
                        }?.also { claimed += it.id.value }
                } ?: continue
            return hit.copy(
                coverUrl = hit.coverUrl ?: track.coverUrl,
                durationSeconds = hit.durationSeconds ?: track.durationSeconds,
            )
        }
        return null
    }

    suspend fun resolveAll(tracks: List<Track>): List<Track> {
        if (tracks.none { it.id.value.startsWith(SPOTIFY_EPISODE_ID_PREFIX) }) return tracks
        val gate = Semaphore(RESOLVE_PARALLEL)
        return coroutineScope {
            val claimed = HashSet<String>()
            val claimLock = Mutex()
            tracks.map { t -> async { gate.withPermit { resolve(t, claimed, claimLock) } ?: t } }.map { it.await() }
        }
    }
}

private fun durationsClose(
    a: Track,
    b: Track,
): Boolean {
    val da = a.durationSeconds
    val db = b.durationSeconds
    return da == null || db == null || abs(da - db) <= RESOLVE_MAX_GAP_S
}
