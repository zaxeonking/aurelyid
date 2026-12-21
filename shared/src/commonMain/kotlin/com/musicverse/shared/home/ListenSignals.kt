package com.musicverse.shared.home

import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Sinyal "dilewati / diputar sampai habis" per artis utama, untuk [buildTasteProfile]. Dicatat dari pergantian lagu
 * di pemutar ([ListenTracker]) dan disimpan ringan di [KeyValueStore] ([ListenSignalStore]); tidak mengubah skema
 * `play_log`.
 */
enum class ListenOutcome { Skipped, Finished, Unknown }

/** Lagu yang berganti sebelum ini (mis. gagal diputar lalu lompat otomatis) bukan tanda tidak suka. */
const val LISTEN_MIN_MS = 3_000L

/** Dilewati = didengar kurang dari 30 detik DAN kurang dari 35% durasi (bila durasi diketahui). */
const val LISTEN_SKIP_MAX_MS = 30_000L
private const val SKIP_FRACTION = 0.35

/** Selesai = didengar >= 85% durasi; waktu jauh lewat durasi (dijeda lama) tidak dihitung supaya tidak keliru. */
private const val FINISH_FRACTION = 0.85
private const val FINISH_MAX_OVERSHOOT = 1.5
private const val FINISH_SLACK_MS = 15_000L

/**
 * Menilai satu pemutaran dari lama dengar (jam dinding, jadi dijeda = lebih lama) dan durasi lagu. Hanya hasil yang
 * jelas yang dihitung; selebihnya [ListenOutcome.Unknown].
 */
fun classifyListen(
    listenedMs: Long,
    durationSeconds: Int?,
): ListenOutcome {
    if (listenedMs < LISTEN_MIN_MS) return ListenOutcome.Unknown
    val durationMs = durationSeconds?.takeIf { it > 0 }?.let { it * 1000L }
    val skipped = listenedMs < LISTEN_SKIP_MAX_MS && (durationMs == null || listenedMs < durationMs * SKIP_FRACTION)
    if (skipped) return ListenOutcome.Skipped
    if (durationMs != null && listenedMs >= durationMs * FINISH_FRACTION &&
        listenedMs <= durationMs * FINISH_MAX_OVERSHOOT + FINISH_SLACK_MS
    ) {
        return ListenOutcome.Finished
    }
    return ListenOutcome.Unknown
}

/** Hasil satu pemutaran yang baru selesai: [startedAt] (epoch ms), [listenedMs] (jam dinding, sudah dibatasi), [outcome]. */
data class TimedListen(
    val track: Track,
    val startedAt: Long,
    val listenedMs: Long,
    val outcome: ListenOutcome,
)

/** Ingat lagu yang sedang jalan; saat lagu baru mulai, nilai lagu sebelumnya. Panggil dari satu urutan. */
class ListenTracker {
    private var current: Track? = null
    private var startedAt = 0L

    /** Hasil penilaian lagu SEBELUMNYA (null bila tidak ada atau belum jelas). */
    fun onStart(
        track: Track,
        nowMs: Long,
    ): Pair<Track, ListenOutcome>? {
        val done = onStartTimed(track, nowMs) ?: return null
        if (done.outcome == ListenOutcome.Unknown) return null
        return done.track to done.outcome
    }

    /**
     * Seperti [onStart] tetapi juga mengembalikan lama dengar lagu SEBELUMNYA (null hanya bila belum ada lagu
     * sebelumnya atau didengar < [LISTEN_MIN_MS], yaitu gagal putar). Lama dibatasi 1,5x durasi + 15 dtk supaya
     * jeda panjang tidak menggelembungkan waktu dengar.
     */
    fun onStartTimed(
        track: Track,
        nowMs: Long,
    ): TimedListen? {
        val previous = current
        val began = startedAt
        current = track
        startedAt = nowMs
        if (previous == null) return null
        val raw = nowMs - began
        if (raw < LISTEN_MIN_MS) return null
        val durationMs = previous.durationSeconds?.takeIf { it > 0 }?.let { it * 1000L }
        val capped = if (durationMs == null) raw else minOf(raw, durationMs * 3 / 2 + FINISH_SLACK_MS)
        return TimedListen(previous, began, capped, classifyListen(raw, previous.durationSeconds))
    }
}

data class ArtistSignal(
    val finishes: Int,
    val skips: Int,
)

data class ListenSignals(
    val byArtist: Map<String, ArtistSignal>,
) {
    /**
     * Pengali bobot artis, 0,3..1,4. Tanpa data = 1. Dilewati dihitung 1,5x lebih berat dari selesai; data sedikit
     * hanya menggeser sedikit (penyebut +3).
     */
    fun multiplier(artistKey: String): Double {
        val s = byArtist[artistKey] ?: return 1.0
        val net = (s.finishes - 1.5 * s.skips) / (s.finishes + s.skips + 3.0)
        return (1.0 + 0.4 * net).coerceIn(0.3, 1.4)
    }

    companion object {
        val EMPTY = ListenSignals(emptyMap())
    }
}

private const val SIGNALS_KEY = "mv:taste:signals:k1"
private const val MAX_SIGNAL_ARTISTS = 200
private const val HALVE_ABOVE = 40

/** Penyimpan [ListenSignals] (artis utama saja, kunci = nama ternormalisasi). Aman dipakai bersamaan. */
class ListenSignalStore(
    private val store: KeyValueStore,
) {
    private val lock = Mutex()

    suspend fun read(): ListenSignals = lock.withLock { load() }

    suspend fun add(
        track: Track,
        outcome: ListenOutcome,
    ) {
        if (outcome == ListenOutcome.Unknown) return
        val artist = splitArtists(track.artistText).firstOrNull()?.let { normalizeSearchText(it) }.orEmpty()
        if (artist.isEmpty()) return
        lock.withLock {
            val map = LinkedHashMap(load().byArtist)
            val old = map[artist] ?: ArtistSignal(0, 0)
            var f = old.finishes + if (outcome == ListenOutcome.Finished) 1 else 0
            var s = old.skips + if (outcome == ListenOutcome.Skipped) 1 else 0
            if (f + s > HALVE_ABOVE) {
                f /= 2
                s /= 2
            }
            map.remove(artist)
            map[artist] = ArtistSignal(f, s) // terbaru di belakang
            while (map.size > MAX_SIGNAL_ARTISTS) map.remove(map.keys.first())
            store.set(SIGNALS_KEY, encode(map))
        }
    }

    private suspend fun load(): ListenSignals {
        val text = store.get(SIGNALS_KEY) ?: return ListenSignals.EMPTY
        return try {
            val obj = Json.parseToJsonElement(text) as? JsonObject ?: return ListenSignals.EMPTY
            val out = LinkedHashMap<String, ArtistSignal>()
            for ((key, value) in obj) {
                val pair = value as? JsonArray ?: continue
                val f = pair.getOrNull(0)?.jsonPrimitive?.intOrNull ?: continue
                val s = pair.getOrNull(1)?.jsonPrimitive?.intOrNull ?: continue
                if (f >= 0 && s >= 0) out[key] = ArtistSignal(f, s)
            }
            ListenSignals(out)
        } catch (e: IllegalArgumentException) {
            ListenSignals.EMPTY // JSON rusak (SerializationException turunan IllegalArgumentException)
        }
    }

    private fun encode(map: Map<String, ArtistSignal>): String =
        buildJsonObject {
            for ((key, v) in map) {
                put(key, JsonArray(listOf(JsonPrimitive(v.finishes), JsonPrimitive(v.skips))))
            }
        }.toString()
}
