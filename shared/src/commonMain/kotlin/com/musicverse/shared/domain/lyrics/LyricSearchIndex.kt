package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.player.radioTrackKey
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.trackFromJson
import com.musicverse.shared.home.trackToJson
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** Awalan kunci KV baru (fitur baru): satu kunci per lagu, isinya lirik ringkas untuk dicari. */
const val LYRIC_INDEX_PREFIX: String = "mv2:lyric-index:v1:"

/** Maks. lagu terindeks; yang paling lama TERLIHAT dibuang bila lebih. */
const val LYRIC_INDEX_MAX_TRACKS: Int = 800

/** Maks. baris per lagu yang disimpan (lirik biasa panjangnya < 200 baris; batas ini menahan data aneh). */
const val LYRIC_INDEX_MAX_LINES: Int = 150

/** Kueri lebih pendek dari ini (setelah dinormalkan) tidak dicari: terlalu banyak hasil tak berguna. */
const val LYRIC_SEARCH_MIN_CHARS: Int = 3

/** Satu hasil: lagu, baris yang cocok, dan waktunya (detik; null untuk lirik tanpa waktu). */
data class LyricHit(
    val track: Track,
    val line: String,
    val atSeconds: Double?,
    val score: Int,
)

/** Pencatat hasil lirik ke indeks; [NoLyricIndex] = mati (tes lama dan platform tanpa penyimpanan). */
interface LyricIndexSink {
    suspend fun record(
        track: Track,
        result: LyricsResult,
        nowMs: Long,
    )
}

object NoLyricIndex : LyricIndexSink {
    override suspend fun record(
        track: Track,
        result: LyricsResult,
        nowMs: Long,
    ) = Unit
}

/** Huruf kecil, hanya huruf/angka/spasi (tanda baca dan simbol jadi spasi), spasi ganda dirapatkan. */
fun normalizeLyricText(text: String): String {
    val sb = StringBuilder(text.length)
    var lastSpace = true
    for (ch in text.lowercase()) {
        if (ch.isLetterOrDigit()) {
            sb.append(ch)
            lastSpace = false
        } else if (!lastSpace) {
            sb.append(' ')
            lastSpace = true
        }
    }
    return sb.toString().trimEnd()
}

private class Row(
    val at: Double?,
    val text: String,
    val norm: String,
)

/**
 * Cari lagu lewat potongan lirik, di seluruh lirik yang PERNAH dibuka/diprefetch di perangkat ini (dicatat saat
 * [LyricsLoader] menampilkan hasil). Lirik instrumental/tidak ditemukan tidak dicatat. Hanya satu kunci KV per lagu,
 * dibaca satu per satu saat mencari (<= [LYRIC_INDEX_MAX_TRACKS]).
 *
 * Skor per lagu = baris terbaik: 3 = frasa kueri utuh ada di satu baris; 2 = semua kata kueri ada di satu baris;
 * 1 = semua kata tersebar di beberapa baris (baris yang ditampilkan = baris dengan kata terbanyak). Seri diurut judul.
 */
class LyricSearchIndex(
    private val store: KeyValueStore,
) : LyricIndexSink {
    override suspend fun record(
        track: Track,
        result: LyricsResult,
        nowMs: Long,
    ) {
        val rows =
            when (result) {
                is LyricsResult.Synced -> result.lines.filter { it.text.isNotBlank() }.map { it.time to it.text }
                is LyricsResult.Plain -> result.lines.filter { it.isNotBlank() }.map { -1.0 to it }
                else -> return
            }.take(LYRIC_INDEX_MAX_LINES)
        if (rows.isEmpty()) return
        val key = LYRIC_INDEX_PREFIX + radioTrackKey(track)
        try {
            val body =
                JsonObject(
                    mapOf(
                        "at" to JsonPrimitive(nowMs),
                        "tr" to trackToJson(track),
                        "ln" to
                            JsonArray(
                                rows.map { (t, text) -> JsonArray(listOf(JsonPrimitive(t), JsonPrimitive(text.trim().take(300)))) },
                            ),
                    ),
                )
            store.set(key, body.toString())
            trimIfNeeded()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // indeks hanya kemudahan; gagal menyimpan tidak boleh mengganggu lirik
        }
    }

    private suspend fun trimIfNeeded() {
        val keys = store.keys(LYRIC_INDEX_PREFIX)
        if (keys.size <= LYRIC_INDEX_MAX_TRACKS + 40) return
        val aged = keys.map { it to (parse(store.get(it))?.first ?: 0L) }.sortedBy { it.second }
        aged.take(keys.size - LYRIC_INDEX_MAX_TRACKS).forEach { store.remove(it.first) }
    }

    suspend fun size(): Int = store.keys(LYRIC_INDEX_PREFIX).size

    /** Kunci lagu (`radioTrackKey`) yang sudah terindeks; dipakai pengisi latar belakang. */
    suspend fun indexedKeys(): Set<String> = store.keys(LYRIC_INDEX_PREFIX).mapTo(HashSet()) { it.removePrefix(LYRIC_INDEX_PREFIX) }

    suspend fun has(track: Track): Boolean = store.get(LYRIC_INDEX_PREFIX + radioTrackKey(track)) != null

    suspend fun clear() {
        store.keys(LYRIC_INDEX_PREFIX).forEach { store.remove(it) }
    }

    suspend fun search(
        query: String,
        limit: Int = 30,
    ): List<LyricHit> {
        val q = normalizeLyricText(query)
        if (q.length < LYRIC_SEARCH_MIN_CHARS) return emptyList()
        val tokens = q.split(' ').filter { it.isNotEmpty() }.distinct()
        val hits = ArrayList<LyricHit>()
        for (key in store.keys(LYRIC_INDEX_PREFIX)) {
            val (_, track, rows) = parse(store.get(key)) ?: continue
            bestMatch(q, tokens, rows)?.let { (row, score) -> hits += LyricHit(track, row.text, row.at?.takeIf { it >= 0 }, score) }
        }
        return hits.sortedWith(compareByDescending<LyricHit> { it.score }.thenBy { it.track.title.lowercase() }).take(limit)
    }

    private fun bestMatch(
        q: String,
        tokens: List<String>,
        rows: List<Row>,
    ): Pair<Row, Int>? {
        rows.firstOrNull { q in it.norm }?.let { return it to 3 }
        if (tokens.size > 1) rows.firstOrNull { r -> tokens.all { it in r.norm } }?.let { return it to 2 }
        if (tokens.size < 2) return null
        val joined = rows.joinToString(" ") { it.norm }
        if (!tokens.all { it in joined }) return null
        val best = rows.maxByOrNull { r -> tokens.count { it in r.norm } } ?: return null
        return best to 1
    }

    private fun parse(raw: String?): Triple<Long, Track, List<Row>>? {
        if (raw == null) return null
        return try {
            val o = Json.parseToJsonElement(raw) as? JsonObject ?: return null
            val track = trackFromJson(o["tr"] ?: return null) ?: return null
            val rows =
                (o["ln"] as? JsonArray)?.mapNotNull { e ->
                    val pair = e as? JsonArray ?: return@mapNotNull null
                    val text = (pair.getOrNull(1) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapNotNull null
                    Row((pair.getOrNull(0) as? JsonPrimitive)?.doubleOrNull, text, normalizeLyricText(text))
                } ?: return null
            Triple((o["at"] as? JsonPrimitive)?.longOrNull ?: 0L, track, rows)
        } catch (_: Exception) {
            null
        }
    }
}
