package id.my.aurely.shared.home

import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.history.recentKey
import id.my.aurely.shared.domain.track.Track

const val RECENTLY_MAX = 15

const val RECENTLY_SHOWN = 5

fun recentlyPlayed(recent: List<RecentPlay>): List<Track> {
    val seen = HashSet<String>()
    val out = ArrayList<Track>()
    for (entry in recent) {
        if (!seen.add(recentKey(entry.track))) continue
        out += entry.track
        if (out.size >= RECENTLY_MAX) break
    }
    return out
}

fun activeRowKey(
    current: Track?,
    playerIdle: Boolean,
): String? = if (current != null && !playerIdle) recentKey(current) else null
