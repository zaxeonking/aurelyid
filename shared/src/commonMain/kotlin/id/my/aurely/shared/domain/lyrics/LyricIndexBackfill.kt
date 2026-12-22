package id.my.aurely.shared.domain.lyrics

import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.player.radioTrackKey
import id.my.aurely.shared.domain.playlist.LIKED_ID
import id.my.aurely.shared.domain.playlist.LIKED_PODCASTS_ID
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.playlist.isPodcastEpisodeTrack
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

const val LYRIC_BACKFILL_TRIED_KEY: String = "mv2:lyric-index-tried:v1"

const val LYRIC_BACKFILL_RETRY_MS: Long = 14L * 86_400_000L

const val LYRIC_BACKFILL_BATCH: Int = 120

const val LYRIC_BACKFILL_PAUSE_MS: Long = 400L

private const val TRIED_MAX_ENTRIES = 3000

fun planLyricBackfill(
    candidates: List<Track>,
    indexedKeys: Set<String>,
    tried: Map<String, Long>,
    nowMs: Long,
    limit: Int = LYRIC_BACKFILL_BATCH,
): List<Track> {
    val room = (LYRIC_INDEX_MAX_TRACKS - indexedKeys.size).coerceAtLeast(0)
    val cap = minOf(limit, room)
    if (cap <= 0) return emptyList()
    val seen = HashSet<String>()
    val out = ArrayList<Track>()
    for (t in candidates) {
        val key = radioTrackKey(t)
        if (key in indexedKeys || !seen.add(key)) continue
        val at = tried[key]
        if (at != null && nowMs - at < LYRIC_BACKFILL_RETRY_MS) continue
        out += t
        if (out.size >= cap) break
    }
    return out
}

fun lyricBackfillCandidates(
    playlists: List<UserPlaylist>,
    downloads: List<Track>,
    includePlaylists: Boolean = true,
): List<Track> {
    val liked = if (includePlaylists) playlists.filter { it.id == LIKED_ID }.flatMap { it.tracks } else emptyList()
    val others =
        if (includePlaylists) {
            playlists
                .filter { it.id != LIKED_ID && it.id != LIKED_PODCASTS_ID }
                .sortedByDescending { it.pinned }
                .flatMap { it.tracks }
        } else {
            emptyList()
        }
    val seen = HashSet<String>()
    return (liked + downloads + others).filter { !isPodcastEpisodeTrack(it) && seen.add(radioTrackKey(it)) }
}

data class LyricBackfillReport(
    val attempted: Int,
    val indexed: Int,
    val remaining: Int,
)

class LyricIndexBackfill(
    private val store: KeyValueStore,
    private val index: LyricSearchIndex,
    private val prefetch: suspend (Track) -> Unit,
    private val nowMs: () -> Long,
    private val pauseMs: Long = LYRIC_BACKFILL_PAUSE_MS,
) {
    suspend fun run(
        candidates: List<Track>,
        limit: Int = LYRIC_BACKFILL_BATCH,
        shouldContinue: () -> Boolean = { true },
    ): LyricBackfillReport {
        val tried = readTried().toMutableMap()
        val indexedBefore = index.indexedKeys()
        val plan = planLyricBackfill(candidates, indexedBefore, tried, nowMs(), limit)
        var attempted = 0
        var indexed = 0
        for (track in plan) {
            if (!shouldContinue()) break
            attempted++
            try {
                prefetch(track)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
            }
            if (index.has(track)) indexed++
            tried[radioTrackKey(track)] = nowMs()
            if (pauseMs > 0) delay(pauseMs)
        }
        if (attempted > 0) writeTried(tried, nowMs())
        val indexedNow = indexedBefore + plan.take(attempted).filter { index.has(it) }.map { radioTrackKey(it) }
        val remaining = planLyricBackfill(candidates, indexedNow, tried, nowMs(), Int.MAX_VALUE).size
        return LyricBackfillReport(attempted, indexed, remaining)
    }

    private suspend fun readTried(): Map<String, Long> {
        val raw = store.get(LYRIC_BACKFILL_TRIED_KEY) ?: return emptyMap()
        return try {
            (Json.parseToJsonElement(raw) as? JsonObject)
                ?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.longOrNull?.let { k to it } }
                ?.toMap()
                .orEmpty()
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private suspend fun writeTried(
        tried: Map<String, Long>,
        now: Long,
    ) {
        try {
            val fresh = tried.filterValues { now - it < LYRIC_BACKFILL_RETRY_MS }
            val kept = if (fresh.size <= TRIED_MAX_ENTRIES) fresh else fresh.entries.sortedByDescending { it.value }.take(TRIED_MAX_ENTRIES).associate { it.key to it.value }
            store.set(LYRIC_BACKFILL_TRIED_KEY, JsonObject(kept.mapValues { JsonPrimitive(it.value) }).toString())
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
        }
    }
}
