package id.my.aurely.shared.home

import id.my.aurely.shared.data.storage.KeyValueStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

data class PlayTimeEntry(
    val at: Long,
    val key: String,
    val ms: Long,
)

internal const val PLAYTIME_KEY = "mv2:playtime:v1"
const val MAX_PLAYTIME_ENTRIES = Int.MAX_VALUE

// Dipakai bersama semua instance, supaya pemutar dan sinkron tidak saling menimpa.
private val lock = Mutex()

class PlayTimeLog(
    private val store: KeyValueStore,
) {
    suspend fun read(): List<PlayTimeEntry> = lock.withLock { load() }

    suspend fun add(entry: PlayTimeEntry) {
        if (entry.ms <= 0L || entry.key.isEmpty()) return
        lock.withLock {
            val all = (load() + entry).takeLast(MAX_PLAYTIME_ENTRIES)
            store.set(PLAYTIME_KEY, JsonArray(all.map { JsonArray(listOf(JsonPrimitive(it.at), JsonPrimitive(it.key), JsonPrimitive(it.ms))) }).toString())
        }
    }

    /** Gabung dengan isi cloud; hasilnya disimpan lokal dan dikembalikan untuk diunggah. */
    suspend fun mergeForSync(incoming: String?): String =
        lock.withLock {
            val local = store.get(PLAYTIME_KEY)
            val merged = mergePlayTimeRaw(local, incoming)
            if (merged != local && merged != "[]") store.set(PLAYTIME_KEY, merged)
            merged
        }

    private suspend fun load(): List<PlayTimeEntry> {
        return parsePlayTimes(store.get(PLAYTIME_KEY))
    }
}

private fun parsePlayTimes(text: String?): List<PlayTimeEntry> {
    if (text == null) return emptyList()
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

internal fun mergePlayTimeRaw(
    mine: String?,
    theirs: String?,
): String {
    val all = (parsePlayTimes(mine) + parsePlayTimes(theirs)).distinctBy { it.at to it.key }.sortedBy { it.at }
    return JsonArray(all.map { JsonArray(listOf(JsonPrimitive(it.at), JsonPrimitive(it.key), JsonPrimitive(it.ms))) }).toString()
}
