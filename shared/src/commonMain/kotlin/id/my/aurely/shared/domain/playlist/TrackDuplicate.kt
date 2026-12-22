package id.my.aurely.shared.domain.playlist

import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.library.songKey
import kotlin.math.abs

const val SAME_SONG_DURATION_TOLERANCE_SECONDS = 3

class TrackDedupIndex(
    initial: Iterable<Track> = emptyList(),
) {
    private val identities = HashSet<String>()
    private val durationsByKey = HashMap<String, MutableList<Int>>()

    init {
        for (t in initial) add(t)
    }

    private fun keyOf(track: Track): String? {
        val key = songKey(track)
        val (title, artist) = key.split('|', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        return if (title.isEmpty() || artist.isEmpty()) null else key
    }

    fun contains(track: Track): Boolean {
        if (trackIdentity(track) in identities) return true
        val seconds = track.durationSeconds ?: return false
        val key = keyOf(track) ?: return false
        return durationsByKey[key]?.any { abs(it - seconds) <= SAME_SONG_DURATION_TOLERANCE_SECONDS } == true
    }

    fun add(track: Track): Boolean {
        if (contains(track)) return false
        identities += trackIdentity(track)
        val seconds = track.durationSeconds
        val key = keyOf(track)
        if (seconds != null && key != null) durationsByKey.getOrPut(key) { ArrayList() } += seconds
        return true
    }
}

fun isSameTrack(
    a: Track,
    b: Track,
): Boolean = TrackDedupIndex(listOf(a)).contains(b)

fun dedupeTracks(tracks: List<Track>): List<Track> {
    val index = TrackDedupIndex()
    return tracks.filter { index.add(it) }
}
