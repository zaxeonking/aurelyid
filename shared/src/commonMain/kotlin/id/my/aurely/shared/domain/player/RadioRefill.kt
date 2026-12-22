package id.my.aurely.shared.domain.player

import id.my.aurely.shared.core.text.normalizeSearchText
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.track.Track
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

object RadioPolicy {
    const val LOW_WATER: Int = 12

    const val BATCH: Int = 15

    const val RECENT_AVOID: Int = 20

    const val OTHER_SEEDS: Int = 5

    const val RECENT_PLAYED_PENALTY: Int = 40

    const val ARTIST_CAP: Int = 3
}

internal fun diversifyByArtist(
    candidates: List<Track>,
    limit: Int,
    cap: Int = RadioPolicy.ARTIST_CAP,
): List<Track> {
    val remaining = ArrayList(candidates)
    val out = ArrayList<Track>()
    val perArtist = HashMap<String, Int>()
    var previous = ""
    while (remaining.isNotEmpty() && out.size < limit) {
        fun artistOf(i: Int) = leadArtist(remaining[i])

        fun under(i: Int) = artistOf(i).let { it.isEmpty() || (perArtist[it] ?: 0) < cap }

        fun apart(i: Int) = artistOf(i).let { it.isEmpty() || it != previous }
        val pick =
            remaining.indices.firstOrNull { apart(it) && under(it) }
                ?: remaining.indices.firstOrNull { apart(it) }
                ?: remaining.indices.firstOrNull { under(it) }
                ?: 0
        val chosen = remaining.removeAt(pick)
        val artist = leadArtist(chosen)
        if (artist.isNotEmpty()) perArtist.merge(artist, 1, Int::plus)
        previous = artist
        out += chosen
    }
    return out
}

fun splitArtistNames(artistText: String): List<String> =
    artistText.split(',').map { it.trimJs() }.filter { it.isNotEmpty() }

fun radioTrackKey(track: Track): String =
    "${normalizeSearchText(track.title)}|${normalizeSearchText(splitArtistNames(track.artistText).firstOrNull() ?: "")}"

fun shouldRefillRadio(
    autoEnabled: Boolean,
    radioActive: Boolean,
    repeat: RepeatMode,
    stopAfterTrack: Boolean,
    currentIndex: Int?,
    upcomingCount: Int,
): Boolean =
    (autoEnabled || radioActive) &&
        repeat != RepeatMode.One &&
        !stopAfterTrack &&
        currentIndex != null &&
        upcomingCount <= RadioPolicy.LOW_WATER

fun interface SimilarTrackSource {
    suspend fun similarTo(seed: Track): List<Track>
}

class RadioFinder(
    private val online: SimilarTrackSource?,
    private val history: suspend () -> List<Track>,
    private val random: Random = Random.Default,
    private val blocked: suspend () -> Set<String> = { emptySet() },
    private val keepOnlineOrder: Boolean = false,
) {
    suspend fun findSimilar(
        seed: Track,
        exclude: Set<String>,
    ): List<Track> {
        var candidates: List<Track> = emptyList()
        var fromOnline = false
        if (online != null) {
            candidates =
                try {
                    online.similarTo(seed)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            fromOnline = candidates.isNotEmpty()
        }
        if (candidates.isEmpty()) candidates = historySimilar(seed, history())
        val seen = HashSet(exclude)
        seen += blockedKeys()
        seen += radioTrackKey(seed)
        var unique = candidates.filter { seen.add(radioTrackKey(it)) }
        if (fromOnline && keepOnlineOrder) return unique.take(RadioPolicy.BATCH)
        if (fromOnline) unique = demoteRecentlyPlayed(unique)
        return diversifyByArtist(unique, RadioPolicy.BATCH)
    }

    private suspend fun blockedKeys(): Set<String> =
        try {
            blocked()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptySet()
        }

    private suspend fun demoteRecentlyPlayed(candidates: List<Track>): List<Track> {
        val recent =
            try {
                history().take(RadioPolicy.RECENT_PLAYED_PENALTY).mapTo(HashSet()) { radioTrackKey(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return candidates
            }
        if (recent.isEmpty()) return candidates
        val (old, fresh) = candidates.partition { radioTrackKey(it) in recent }
        return fresh + old
    }

    suspend fun findEndless(
        seed: Track,
        queue: List<Track>,
    ): List<Track> {
        val exclude = queue.map(::radioTrackKey).toSet()
        var out = findSimilar(seed, exclude)
        if (out.isNotEmpty()) return out
        val seedKey = radioTrackKey(seed)
        for (other in queue.asReversed().filter { radioTrackKey(it) != seedKey }.take(RadioPolicy.OTHER_SEEDS)) {
            out = findSimilar(other, exclude)
            if (out.isNotEmpty()) return out
        }
        val recent = queue.takeLast(RadioPolicy.RECENT_AVOID).map(::radioTrackKey).toMutableSet()
        recent += seedKey
        val seen = HashSet<String>()
        recent += blockedKeys()
        val recycled = ArrayList<Track>()
        for (track in history().shuffled(random)) {
            val key = radioTrackKey(track)
            if (key in recent || !seen.add(key)) continue
            recycled += track
            if (recycled.size >= RadioPolicy.BATCH) break
        }
        return recycled
    }

    private fun historySimilar(
        seed: Track,
        log: List<Track>,
    ): List<Track> {
        val seedArtists = splitArtistNames(seed.artistText).map(::normalizeSearchText).toSet()
        val seen = HashSet<String>()
        val same = ArrayList<Track>()
        val other = ArrayList<Track>()
        for (track in log) {
            if (!seen.add(radioTrackKey(track))) continue
            val sameArtist = splitArtistNames(track.artistText).any { normalizeSearchText(it) in seedArtists }
            (if (sameArtist) same else other) += track
        }
        return same.shuffled(random) + other.shuffled(random)
    }
}
