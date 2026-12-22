package id.my.aurely.shared.domain.player

import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

const val DISLIKES_KEY: String = "mv2:dislikes:v1"

const val MAX_DISLIKES: Int = 2000

class DislikedTracks(
    private val store: KeyValueStore,
) {
    private val keys = MutableStateFlow<List<String>>(emptyList())
    private var loaded = false

    val blocked: StateFlow<List<String>> get() = keys

    suspend fun restore() {
        keys.value = parseDislikes(store.get(DISLIKES_KEY))
        loaded = true
    }

    suspend fun keySet(): Set<String> {
        if (!loaded) restore()
        return keys.value.toHashSet()
    }

    fun isDisliked(track: Track): Boolean = radioTrackKey(track) in keys.value

    suspend fun set(
        track: Track,
        disliked: Boolean,
    ) {
        if (!loaded) restore()
        val key = radioTrackKey(track)
        if (key.isBlank() || key == "|") return
        val current = keys.value
        val next =
            if (disliked) {
                if (key in current) return
                (current + key).takeLast(MAX_DISLIKES)
            } else {
                if (key !in current) return
                current - key
            }
        keys.value = next
        store.set(DISLIKES_KEY, dislikesText(next))
    }

    suspend fun clear() {
        keys.value = emptyList()
        loaded = true
        store.remove(DISLIKES_KEY)
    }
}

fun parseDislikes(raw: String?): List<String> {
    if (raw == null) return emptyList()
    val array =
        try {
            Json.parseToJsonElement(raw) as? JsonArray
        } catch (_: Exception) {
            null
        } ?: return emptyList()
    val seen = LinkedHashSet<String>()
    for (e in array) (e as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }?.let { seen += it }
    return seen.toList().takeLast(MAX_DISLIKES)
}

fun dislikesText(keys: List<String>): String = JsonArray(keys.map { JsonPrimitive(it) }).toString()
