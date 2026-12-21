package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.player.radioTrackKey
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.domain.playlist.LIKED_PODCASTS_ID
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.playlist.isPodcastEpisodeTrack
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Kunci KV baru (fitur baru): lagu yang sudah dicoba diisi liriknya (kunci lagu -> waktu coba, ms). */
const val LYRIC_BACKFILL_TRIED_KEY: String = "mv2:lyric-index-tried:v1"

/** Lagu yang gagal (tak ada lirik, galat jaringan) dicoba lagi setelah ini. */
const val LYRIC_BACKFILL_RETRY_MS: Long = 14L * 86_400_000L

/** Maks. lagu per putaran. */
const val LYRIC_BACKFILL_BATCH: Int = 120

/** Jeda antar permintaan supaya tidak membanjiri penyedia lirik. */
const val LYRIC_BACKFILL_PAUSE_MS: Long = 400L

private const val TRIED_MAX_ENTRIES = 3000

/**
 * Pilih lagu yang perlu diisi: belum terindeks dan belum dicoba dalam [LYRIC_BACKFILL_RETRY_MS]. Jumlah dibatasi
 * [limit] DAN sisa tempat indeks ([LYRIC_INDEX_MAX_TRACKS] dikurangi yang sudah ada), supaya pengisian tidak
 * menyingkirkan lirik yang baru dibuka pengguna. Urutan kandidat dipertahankan; lagu kembar (kunci sama) sekali.
 */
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

/**
 * Daftar kandidat pengisian indeks, berurutan menurut kemungkinan dibuka lagi: "Lagu Disukai", lalu unduhan, lalu
 * playlist lain (yang disematkan dulu, sisanya sesuai urutan simpan). Episode podcast dan playlist "Podcast Disukai"
 * dibuang (tak ada lirik); lagu kembar (kunci sama) hanya sekali. Hanya lagu unduhan bila [includePlaylists] false.
 */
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
                .sortedByDescending { it.pinned } // sortedBy stabil: urutan simpan terjaga di dalam kelompok
                .flatMap { it.tracks }
        } else {
            emptyList()
        }
    val seen = HashSet<String>()
    return (liked + downloads + others).filter { !isPodcastEpisodeTrack(it) && seen.add(radioTrackKey(it)) }
}

/** Ringkasan satu putaran [LyricIndexBackfill.run]. */
data class LyricBackfillReport(
    val attempted: Int,
    val indexed: Int,
    /** Lagu yang masih menunggu (belum terindeks, belum dicoba) setelah putaran ini. */
    val remaining: Int,
)

/**
 * Mengisi indeks lirik untuk lagu yang belum pernah dibuka (mis. unduhan), dipanggil pekerja latar belakang saat HP
 * mengisi daya. [prefetch] = `LyricsLoader.prefetch` (membaca salinan offline/cache, kalau tak ada baru mencari ke
 * jaringan, lalu mencatat ke indeks). Berhenti lebih awal bila [shouldContinue] false (waktu kerja habis, batal).
 */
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
