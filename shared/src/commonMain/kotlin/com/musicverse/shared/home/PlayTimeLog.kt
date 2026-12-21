package com.musicverse.shared.home

import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Lama dengar satu putaran (padanan kolom `playTime` di tabel `event` Metrolist). [key] = `recentKey` lagu. */
data class PlayTimeEntry(
    val at: Long,
    val key: String,
    val ms: Long,
)

private const val PLAYTIME_KEY = "mv2:playtime:v1"
const val MAX_PLAYTIME_ENTRIES = 3000

/** Penyimpan [PlayTimeEntry] (larik `[at, key, ms]`, terbaru di belakang, maks. [MAX_PLAYTIME_ENTRIES]). */
class PlayTimeLog(
    private val store: KeyValueStore,
) {
    private val lock = Mutex()

    suspend fun read(): List<PlayTimeEntry> = lock.withLock { load() }

    suspend fun add(entry: PlayTimeEntry) {
        if (entry.ms <= 0L || entry.key.isEmpty()) return
        lock.withLock {
            val all = (load() + entry).takeLast(MAX_PLAYTIME_ENTRIES)
            store.set(PLAYTIME_KEY, JsonArray(all.map { JsonArray(listOf(JsonPrimitive(it.at), JsonPrimitive(it.key), JsonPrimitive(it.ms))) }).toString())
        }
    }

    private suspend fun load(): List<PlayTimeEntry> {
        val text = store.get(PLAYTIME_KEY) ?: return emptyList()
        return try {
            (Json.parseToJsonElement(text) as? JsonArray).orEmpty().mapNotNull { row ->
                val r = row as? JsonArray ?: return@mapNotNull null
                val at = (r.getOrNull(0) as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
                val key = (r.getOrNull(1) as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                val ms = (r.getOrNull(2) as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
                PlayTimeEntry(at, key, ms)
            }
        } catch (e: IllegalArgumentException) {
            emptyList()
        }
    }
}
