package id.my.aurely.shared.history

import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.history.recentKey
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.home.TopArtist
import id.my.aurely.shared.home.topArtistsOf

const val HISTORY_TOP_COUNT = 5

private const val DAY_MS = 86_400_000L

data class TopTrack(
    val track: Track,
    val count: Int,
)

data class HistoryStats(
    val total: Int,
    val unique: Int,
    val topTracks: List<TopTrack>,
    val topArtists: List<TopArtist>,
)

fun computeHistoryStats(
    log: List<PlayLogEntry>,
    top: Int = HISTORY_TOP_COUNT,
): HistoryStats {
    val counts = LinkedHashMap<String, TopTrack>()
    for (entry in log) {
        val key = recentKey(entry.track)
        val old = counts[key]
        counts[key] = if (old == null) TopTrack(entry.track, 1) else old.copy(count = old.count + 1)
    }
    return HistoryStats(
        total = log.size,
        unique = counts.size,
        topTracks = counts.values.sortedByDescending { it.count }.take(top),
        topArtists = topArtistsOf(log, top),
    )
}

data class HistoryDay(
    val daysAgo: Int?,
    val dayIndex: Long,
    val entries: List<PlayLogEntry>,
)

fun groupHistoryByDay(
    log: List<PlayLogEntry>,
    nowMs: Long,
    offsetMs: (Long) -> Long,
): List<HistoryDay> {
    fun dayOf(t: Long): Long = (t + offsetMs(t)).floorDiv(DAY_MS)
    val today = dayOf(nowMs)
    val groups = LinkedHashMap<Long, MutableList<PlayLogEntry>>()
    val undated = mutableListOf<PlayLogEntry>()
    for (e in log) {
        if (e.at <= 0L) undated += e else groups.getOrPut(dayOf(e.at)) { mutableListOf() } += e
    }
    val dated =
        groups.entries.map { (day, list) ->
            HistoryDay(daysAgo = (today - day).coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), dayIndex = day, entries = list)
        }
    return if (undated.isEmpty()) dated else dated + HistoryDay(null, 0L, undated)
}
