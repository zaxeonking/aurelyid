package id.my.aurely.shared.home

import id.my.aurely.shared.domain.player.radioTrackKey
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.history.recentKey
import id.my.aurely.shared.domain.player.SimilarTrackSource
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

const val QUICK_PICK_RECENT_SEEDS = 5
const val QUICK_PICK_WEEK_SEEDS = 5
const val QUICK_PICK_ALL_TIME_SEEDS = 10
const val QUICK_PICK_WEEK_DAYS = 7
const val QUICK_PICK_MAX = 100

const val QUICK_PICK_MAX_SEEDS = 9
private const val QUICK_PICK_CONCURRENCY = 5

const val FORGOTTEN_WINDOW_DAYS = 30
const val FORGOTTEN_MAX = 100

const val FORGOTTEN_RATIO = 0.2

const val CLASSIC_FORGOTTEN_TAKE = 8
const val CLASSIC_PICK_COUNT = 20

private fun events(
    log: List<PlayLogEntry>,
    timed: List<PlayTimeEntry>,
): List<PlayTimeEntry> =
    if (timed.isEmpty()) {
        log.map { PlayTimeEntry(it.at, recentKey(it.track), 1L) }
    } else {
        timed
    }

private fun trackByKey(log: List<PlayLogEntry>): Map<String, Track> {
    val out = HashMap<String, Track>()
    for (entry in log.sortedByDescending { it.at }) out.putIfAbsent(recentKey(entry.track), entry.track)
    return out
}

fun quickPickSeeds(
    log: List<PlayLogEntry>,
    timed: List<PlayTimeEntry>,
    nowMs: Long,
): List<Track> {
    if (log.isEmpty()) return emptyList()
    val tracks = trackByKey(log)
    val out = LinkedHashMap<String, Track>()

    for (entry in log.sortedByDescending { it.at }.take(QUICK_PICK_RECENT_SEEDS)) {
        out.putIfAbsent(recentKey(entry.track), entry.track)
    }

    val all = events(log, timed).sortedByDescending { it.at }
    val weekStart = nowMs - QUICK_PICK_WEEK_DAYS * DAY_MS
    for (key in topByTime(all.filter { it.at > weekStart }, QUICK_PICK_WEEK_SEEDS)) tracks[key]?.let { out.putIfAbsent(key, it) }
    for (key in topByTime(all, QUICK_PICK_ALL_TIME_SEEDS)) tracks[key]?.let { out.putIfAbsent(key, it) }
    return out.values.toList()
}

private fun topByTime(
    newestFirst: List<PlayTimeEntry>,
    limit: Int,
): List<String> {
    val sums = LinkedHashMap<String, Long>()
    for (e in newestFirst) sums[e.key] = (sums[e.key] ?: 0L) + e.ms
    return sums.entries.filter { it.value > 0L }.sortedByDescending { it.value }.take(limit).map { it.key }
}

fun voteQuickPicks(
    relatedBySeed: List<List<Track>>,
    limit: Int = QUICK_PICK_MAX,
    exclude: (Track) -> Boolean = { false },
    excludeKeys: Set<String> = emptySet(),
): List<Track> {
    class Vote(
        val track: Track,
        var votes: Int = 0,
    )

    val map = LinkedHashMap<String, Vote>()
    for (related in relatedBySeed) {
        val seenForSeed = HashSet<String>()
        for (track in related) {
            val key = recentKey(track)
            if (key in excludeKeys || exclude(track) || !seenForSeed.add(key)) continue
            map.getOrPut(key) { Vote(track) }.votes += 1
        }
    }
    return map.values.sortedByDescending { it.votes }.take(limit).map { it.track }
}

suspend fun loadQuickPicks(
    seeds: List<Track>,
    source: SimilarTrackSource,
    exclude: (Track) -> Boolean = { false },
    excludeKeys: Set<String> = emptySet(),
    maxSeeds: Int = QUICK_PICK_MAX_SEEDS,
): List<Track> {
    val chosen = seeds.take(maxSeeds)
    if (chosen.isEmpty()) return emptyList()
    val gate = Semaphore(QUICK_PICK_CONCURRENCY)
    val related =
        coroutineScope {
            chosen
                .map { seed ->
                    async {
                        gate.withPermit {
                            try {
                                withContext(Dispatchers.Default) { source.similarTo(seed) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                emptyList()
                            }
                        }
                    }
                }.awaitAll()
        }
    return voteQuickPicks(related, QUICK_PICK_MAX, exclude, excludeKeys)
}

fun forgottenFavorites(
    log: List<PlayLogEntry>,
    timed: List<PlayTimeEntry>,
    nowMs: Long,
): List<Track> {
    class Group(
        var oldMs: Long = 0,
        var recentMs: Long = 0,
        var oldRows: Int = 0,
    )

    val tracks = trackByKey(log)
    val cutoff = nowMs - FORGOTTEN_WINDOW_DAYS * DAY_MS
    val map = LinkedHashMap<String, Group>()
    for (e in events(log, timed).sortedByDescending { it.at }) {
        val g = map.getOrPut(e.key) { Group() }
        if (e.at < cutoff) {
            g.oldMs += e.ms
            g.oldRows += 1
        } else {
            g.recentMs += e.ms
        }
    }
    return map.entries
        .filter { it.value.oldRows > 0 && FORGOTTEN_RATIO * it.value.oldMs > it.value.recentMs }
        .sortedBy { it.value.oldMs }
        .mapNotNull { tracks[it.key] }
        .take(FORGOTTEN_MAX)
}

fun classicQuickPicks(
    quick: List<Track>,
    forgotten: List<Track>,
    random: Random = Random.Default,
    exclude: (Track) -> Boolean = { false },
): List<Track> {
    val seen = HashSet<String>()
    return (quick + forgotten.take(CLASSIC_FORGOTTEN_TAKE))
        .filter { !exclude(it) && seen.add(recentKey(it)) }
        .shuffled(random)
        .take(CLASSIC_PICK_COUNT)
}

private const val SURPRISE_WINDOW_DAYS = 30
private const val SURPRISE_MOST_PLAYED = 20
private const val SURPRISE_RECENT_EVENTS = 15

fun surpriseHistory(
    log: List<PlayLogEntry>,
    timed: List<PlayTimeEntry>,
    forgotten: List<Track>,
    nowMs: Long,
): List<Track> {
    val tracks = trackByKey(log)
    val all = events(log, timed)
    val cutoff = nowMs - SURPRISE_WINDOW_DAYS * DAY_MS
    val mostPlayed =
        all
            .filter { it.at >= cutoff }
            .groupBy { it.key }
            .entries
            .sortedByDescending { entry -> entry.value.sumOf { it.ms } }
            .mapNotNull { tracks[it.key] }
            .take(SURPRISE_MOST_PLAYED)
    val recent = all.sortedByDescending { it.at }.mapNotNull { tracks[it.key] }.take(SURPRISE_RECENT_EVENTS)
    return mostPlayed + forgotten + recent
}

fun surprisePoolOf(
    history: List<Track>,
    recommendations: List<Track>,
    blockedKeys: Set<String>,
): List<Track> =
    (history + recommendations)
        .filter { !it.coverUrl.isNullOrBlank() && radioTrackKey(it) !in blockedKeys }
        .distinctBy(::radioTrackKey)
