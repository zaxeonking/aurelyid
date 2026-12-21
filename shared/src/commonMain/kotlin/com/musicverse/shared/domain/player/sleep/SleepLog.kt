package com.musicverse.shared.domain.player.sleep

import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.trackFromJson
import com.musicverse.shared.home.trackToJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** Kunci KV baru (fitur baru): larik catatan sleep timer, terbaru di belakang. */
const val SLEEP_LOG_KEY: String = "mv2:sleep-log:v1"

/** Maks. catatan; yang paling lama dibuang. */
const val SLEEP_LOG_MAX: Int = 120

/**
 * Satu kali sleep timer dipakai. [minutes] null = mode "akhir lagu". [endedAtMs] terisi saat timer habis dan musik
 * dijeda (= saat kamu kemungkinan sudah tidur); null = dibatalkan/ditinggal. [track] = lagu yang sedang diputar
 * (saat timer mulai, lalu diperbarui saat habis).
 */
data class SleepRecord(
    val startedAtMs: Long,
    val minutes: Int?,
    val endedAtMs: Long?,
    val track: Track?,
    /** Mode "akhir lagu": perkiraan waktu lagu habis (mulai + sisa lagu), dipakai bila [endedAtMs] tak tercatat. */
    val expectedEndMs: Long? = null,
) {
    /**
     * Perkiraan saat tertidur: waktu timer habis; bila tak tercatat, timer menit = mulai + menit, mode akhir lagu =
     * perkiraan lagu habis ([expectedEndMs]), dan terakhir waktu mulai.
     */
    val sleepAtMs: Long get() = endedAtMs ?: expectedEndMs ?: (startedAtMs + (minutes ?: 0) * 60_000L)
}

/**
 * Pencatat riwayat sleep timer untuk pelacak jam tidur. Mulai timer baru saat catatan sebelumnya belum selesai =
 * catatan lama diganti (malam yang sama). Dibatalkan = catatan yang belum selesai dibuang. Gagal menyimpan tidak
 * boleh mengganggu timer, jadi semua galat ditelan.
 */
class SleepLog(
    private val store: KeyValueStore,
) {
    private val lock = Mutex()

    suspend fun records(): List<SleepRecord> = lock.withLock { read() }

    suspend fun started(
        minutes: Int?,
        track: Track?,
        nowMs: Long,
        expectedEndMs: Long? = null,
    ) = edit { list ->
        val base = if (list.lastOrNull()?.endedAtMs == null) list.dropLast(1) else list
        base + SleepRecord(nowMs, minutes, null, track, expectedEndMs)
    }

    /** Timer diperpanjang (goyang/tombol): menit total bertambah supaya perkiraan tetap masuk akal bila tak sempat habis. */
    suspend fun extended(extraMinutes: Int) =
        edit { list ->
            val last = list.lastOrNull() ?: return@edit list
            if (last.endedAtMs != null || last.minutes == null) return@edit list
            list.dropLast(1) + last.copy(minutes = last.minutes + extraMinutes)
        }

    suspend fun fired(
        track: Track?,
        nowMs: Long,
    ) = edit { list ->
        val last = list.lastOrNull() ?: return@edit list
        if (last.endedAtMs != null) return@edit list
        list.dropLast(1) + last.copy(endedAtMs = nowMs, track = track ?: last.track)
    }

    suspend fun cancelled() =
        edit { list ->
            if (list.lastOrNull()?.endedAtMs == null) list.dropLast(1) else list
        }

    suspend fun clear() {
        lock.withLock {
            try {
                store.remove(SLEEP_LOG_KEY)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun edit(change: (List<SleepRecord>) -> List<SleepRecord>) {
        lock.withLock {
            try {
                val next = change(read()).takeLast(SLEEP_LOG_MAX)
                store.set(SLEEP_LOG_KEY, write(next))
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun read(): List<SleepRecord> {
        val raw = store.get(SLEEP_LOG_KEY) ?: return emptyList()
        return try {
            (Json.parseToJsonElement(raw) as? JsonArray).orEmpty().mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val start = (o["s"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
                SleepRecord(
                    startedAtMs = start,
                    minutes = (o["m"] as? JsonPrimitive)?.intOrNull,
                    endedAtMs = (o["e"] as? JsonPrimitive)?.longOrNull,
                    track = o["t"]?.takeIf { it !is JsonNull }?.let { trackFromJson(it) },
                    expectedEndMs = (o["x"] as? JsonPrimitive)?.longOrNull,
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun write(list: List<SleepRecord>): String =
        JsonArray(
            list.map { r ->
                JsonObject(
                    buildMap<String, JsonElement> {
                        put("s", JsonPrimitive(r.startedAtMs))
                        r.minutes?.let { put("m", JsonPrimitive(it)) }
                        r.endedAtMs?.let { put("e", JsonPrimitive(it)) }
                        r.track?.let { put("t", trackToJson(it)) }
                        r.expectedEndMs?.let { put("x", JsonPrimitive(it)) }
                    },
                )
            },
        ).toString()
}

/** Hanya malam hari yang dihitung: 20.00-06.59 waktu setempat. Timer siang (tidur sebentar) tidak. */
private const val NIGHT_START_MIN = 20 * 60
private const val NIGHT_END_MIN = 7 * 60
private const val DAY_MIN = 24 * 60

/** Hanya catatan dalam jendela ini yang dihitung. */
const val SLEEP_STATS_WINDOW_DAYS: Int = 60

/** Minimal malam supaya pola ditampilkan. */
const val SLEEP_STATS_MIN_NIGHTS: Int = 3

/**
 * Ringkasan kebiasaan tidur. Semua jam = menit sejak 00.00 waktu setempat (0..1439). [typicalMinute] = median,
 * [earlyMinute]/[lateMinute] = kuartil 25%/75% (jendela 20.00-07.00 digeser supaya 23.50 dan 00.20 berdekatan).
 */
data class SleepStats(
    val nights: Int,
    val typicalMinute: Int,
    val earlyMinute: Int,
    val lateMinute: Int,
    val avgTimerMinutes: Int?,
    val companions: List<SleepCompanion>,
)

data class SleepCompanion(
    val track: Track,
    val count: Int,
)

/**
 * Hitung [SleepStats] dari [records]. Null bila malam yang valid kurang dari [SLEEP_STATS_MIN_NIGHTS]. Satu malam
 * dihitung satu kali (catatan terakhir di malam itu). [offsetMs] = selisih zona waktu pada waktu itu.
 */
fun computeSleepStats(
    records: List<SleepRecord>,
    nowMs: Long,
    offsetMs: (Long) -> Long,
): SleepStats? {
    val since = nowMs - SLEEP_STATS_WINDOW_DAYS * 86_400_000L
    val perNight = LinkedHashMap<Long, Pair<SleepRecord, Int>>()
    for (r in records.sortedBy { it.sleepAtMs }) {
        val at = r.sleepAtMs
        if (at < since || at > nowMs + 60_000L) continue
        val local = at + offsetMs(at)
        val minute = (((local % 86_400_000L) + 86_400_000L) % 86_400_000L / 60_000L).toInt()
        if (minute < NIGHT_START_MIN && minute >= NIGHT_END_MIN) continue
        // Malam dihitung dari "hari tidur": jam dini hari masih milik malam sebelumnya.
        val nightKey = (local - NIGHT_END_MIN * 60_000L).floorDiv(86_400_000L)
        val shifted = if (minute < NIGHT_END_MIN) minute + DAY_MIN else minute
        perNight[nightKey] = r to shifted
    }
    if (perNight.size < SLEEP_STATS_MIN_NIGHTS) return null
    val minutes = perNight.values.map { it.second }.sorted()
    fun percentile(p: Double): Int = minutes[((minutes.size - 1) * p).toInt().coerceIn(0, minutes.lastIndex)] % DAY_MIN
    val timers = perNight.values.mapNotNull { it.first.minutes }
    val companions =
        perNight.values
            .mapNotNull { it.first.track }
            .groupBy { it.id.value }
            .values
            .map { SleepCompanion(it.first(), it.size) }
            .sortedWith(compareByDescending<SleepCompanion> { it.count }.thenBy { it.track.title.lowercase() })
            .take(3)
    return SleepStats(
        nights = perNight.size,
        typicalMinute = percentile(0.5),
        earlyMinute = percentile(0.25),
        lateMinute = percentile(0.75),
        avgTimerMinutes = if (timers.isEmpty()) null else timers.average().toInt(),
        companions = companions,
    )
}

/** "23.40" untuk menit sejak 00.00. */
fun formatClockMinute(minute: Int): String {
    val m = ((minute % DAY_MIN) + DAY_MIN) % DAY_MIN
    return "${(m / 60).toString().padStart(2, '0')}.${(m % 60).toString().padStart(2, '0')}"
}
