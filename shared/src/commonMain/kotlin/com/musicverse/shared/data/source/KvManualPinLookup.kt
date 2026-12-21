package com.musicverse.shared.data.source

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.source.ManualPick
import com.musicverse.shared.domain.source.ResolveCache
import com.musicverse.shared.domain.source.SourceHit
import com.musicverse.shared.domain.source.WantedTrack
import com.musicverse.shared.library.ManualPinStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Kunci legacy `mv:manualPins:v1` (kelas Setting: dibawa mentah oleh impor, jadi pin lama tetap terbaca). */
const val MANUAL_PINS_KEY = "mv:manualPins:v1"

private const val MAX_PINS = 500

private class PinEntry(
    val pick: ManualPick,
    val at: Long,
)

/**
 * Pilihan manual pengguna per lagu (legacy `manualPins.ts`): bila pencarian otomatis gagal lalu pengguna memilih
 * hasil sendiri, pilihan itu dipakai lagi setiap lagu itu diputar atau diunduh. Kunci = judul + artis huruf kecil
 * (sama dengan cache resolve). Format JSON sama dengan legacy supaya data lama dari Cadangan terbaca.
 *
 * Tidak pernah melempar (data rusak = tidak ada pin); entri yang bentuknya salah dibuang diam-diam saat dibaca.
 * Paling banyak 500 pin; yang paling lama dipilih dibuang lebih dulu.
 */
class KvManualPinLookup(
    private val store: KeyValueStore,
    private val clock: Clock,
) : ManualPinStore {
    private val lock = Mutex()

    override suspend fun pinFor(wanted: WantedTrack): ManualPick? =
        lock.withLock { read()[ResolveCache.cacheKeyOf(wanted)]?.pick }

    /** Menyimpan pilihan untuk [wanted]. False bila penyimpanan gagal. */
    override suspend fun pin(
        wanted: WantedTrack,
        pick: ManualPick,
    ): Boolean =
        lock.withLock {
            val map = read()
            map[ResolveCache.cacheKeyOf(wanted)] = PinEntry(pick, clock.nowMs())
            write(map)
        }

    /** Melupakan pilihan untuk [wanted] (kembali ke pencarian otomatis). */
    override suspend fun forget(wanted: WantedTrack) {
        lock.withLock {
            val map = read()
            if (map.remove(ResolveCache.cacheKeyOf(wanted)) != null) write(map)
        }
    }

    private suspend fun read(): LinkedHashMap<String, PinEntry> {
        val out = LinkedHashMap<String, PinEntry>()
        val root: JsonObject =
            try {
                Json.parseToJsonElement(store.get(MANUAL_PINS_KEY) ?: return out) as? JsonObject ?: return out
            } catch (e: IllegalArgumentException) {
                return out // SerializationException adalah IllegalArgumentException
            }
        for ((key, entry) in root) {
            val obj = entry as? JsonObject ?: continue
            val pick = pickOf(obj["pick"] as? JsonObject ?: continue) ?: continue
            out[key] = PinEntry(pick, obj["at"].numberOrNull()?.toLong() ?: 0L)
        }
        return out
    }

    private suspend fun write(map: LinkedHashMap<String, PinEntry>): Boolean {
        if (map.size > MAX_PINS) {
            val oldest = map.entries.sortedBy { it.value.at }.take(map.size - MAX_PINS).map { it.key }
            for (key in oldest) map.remove(key)
        }
        val json =
            buildJsonObject {
                for ((key, entry) in map) {
                    putJsonObject(key) {
                        putJsonObject("pick") {
                            val hit = entry.pick.hit
                            put("id", hit.id)
                            put("title", hit.title)
                            put("artist", hit.artist)
                            put("album", hit.album)
                            put("durationSec", hit.durationSeconds)
                            put("cover", hit.coverUrl)
                            put("pluginId", entry.pick.pluginId)
                            put("pluginName", entry.pick.pluginName)
                        }
                        put("at", entry.at)
                    }
                }
            }
        return store.set(MANUAL_PINS_KEY, json.toString()) is Outcome.Ok
    }

    private fun pickOf(obj: JsonObject): ManualPick? {
        // Syarat legacy `isPick`: id, pluginId, title, artist berupa teks.
        val id = obj["id"].textOrNull() ?: return null
        val pluginId = obj["pluginId"].textOrNull() ?: return null
        val title = obj["title"].textOrNull() ?: return null
        val artist = obj["artist"].textOrNull() ?: return null
        return ManualPick(
            pluginId = pluginId,
            pluginName = obj["pluginName"].textOrNull() ?: pluginId,
            hit =
                SourceHit(
                    id = id,
                    title = title,
                    artist = artist,
                    album = obj["album"].textOrNull().orEmpty(),
                    durationSeconds = obj["durationSec"].numberOrNull(),
                    coverUrl = obj["cover"].textOrNull().orEmpty(),
                ),
        )
    }
}

private fun JsonElement?.textOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** Angka JSON; teks, null, dan nilai tak terhingga = null. */
private fun JsonElement?.numberOrNull(): Double? {
    val primitive = this as? JsonPrimitive ?: return null
    if (primitive.isString) return null
    return primitive.doubleOrNull?.takeIf { !it.isNaN() && !it.isInfinite() }
}
