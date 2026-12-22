package id.my.aurely.shared.home

import id.my.aurely.shared.data.storage.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

const val SPEED_DIAL_LINKS_KEY = "mv2:speed-dial-links:v1"

const val SPEED_DIAL_LINK_REFRESH_KEY = "mv2:speed-dial-links-refresh:v1"

enum class LinkKind(
    val key: String,
) {
    Mine("mine"),

    Artist("artist"),

    Album("album"),

    Playlist("playlist"),

    Saved("saved"),
    ;

    companion object {
        fun fromKey(key: String?): LinkKind? = entries.firstOrNull { it.key == key }
    }
}

data class PinnedLink(
    val kind: LinkKind,
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val coverUrl: String? = null,
) {
    val key: String get() = "${kind.key}:${if (kind == LinkKind.Artist) id.trim().lowercase() else id}"
}

class SpeedDialLinks(
    private val store: KeyValueStore,
    private val gate: SpeedDialGate = SpeedDialGate(),
) {
    private val lock get() = gate.lock
    private val state = MutableStateFlow<List<PinnedLink>>(emptyList())
    private var loaded = false

    init {
        gate.linkCount = {
            ensureLoaded()
            state.value.size
        }
    }

    val links: StateFlow<List<PinnedLink>> get() = state

    suspend fun restore() = lock.withLock { ensureLoaded() }

    fun isPinned(link: PinnedLink): Boolean = state.value.any { it.key == link.key }

    suspend fun toggle(link: PinnedLink): PinResult =
        lock.withLock {
            ensureLoaded()
            if (link.id.isBlank() || link.title.isBlank()) return@withLock PinResult.Full
            val current = state.value
            val next: List<PinnedLink>
            val result: PinResult
            if (current.any { it.key == link.key }) {
                next = current.filterNot { it.key == link.key }
                result = PinResult.Unpinned
            } else {
                if (current.size + gate.trackCount() >= SPEED_DIAL_MAX_PINS) return@withLock PinResult.Full
                next = current + link
                result = PinResult.Pinned
            }
            state.value = next
            store.set(SPEED_DIAL_LINKS_KEY, linksText(next))
            result
        }

    suspend fun applyRefresh(updated: Map<String, PinnedLink>): Int =
        lock.withLock {
            ensureLoaded()
            var changed = 0
            val next =
                state.value.map { current ->
                    val fresh = updated[current.key] ?: return@map current
                    val merged = current.copy(title = fresh.title, subtitle = fresh.subtitle, coverUrl = fresh.coverUrl)
                    if (merged != current) changed++
                    merged
                }
            if (changed > 0) {
                state.value = next
                store.set(SPEED_DIAL_LINKS_KEY, linksText(next))
            }
            changed
        }

    suspend fun readRefreshTimes(): Map<String, Long> =
        lock.withLock { parseRefreshTimes(store.get(SPEED_DIAL_LINK_REFRESH_KEY)) }

    suspend fun writeRefreshTimes(times: Map<String, Long>) =
        lock.withLock {
            ensureLoaded()
            val keep = state.value.mapTo(HashSet()) { it.key }
            val kept = times.filterKeys { it in keep }
            if (kept.isEmpty()) store.remove(SPEED_DIAL_LINK_REFRESH_KEY) else store.set(SPEED_DIAL_LINK_REFRESH_KEY, refreshTimesText(kept))
        }

    private suspend fun ensureLoaded() {
        if (loaded) return
        state.value = parseLinks(store.get(SPEED_DIAL_LINKS_KEY))
        loaded = true
    }
}

fun refreshTimesText(times: Map<String, Long>): String =
    JsonObject(times.mapValues { JsonPrimitive(it.value) }).toString()

fun parseRefreshTimes(raw: String?): Map<String, Long> {
    if (raw == null) return emptyMap()
    val obj =
        try {
            Json.parseToJsonElement(raw) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return emptyMap()
    return obj.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.longOrNull?.let { k to it } }.toMap()
}

fun linksText(links: List<PinnedLink>): String =
    JsonArray(
        links.map {
            JsonObject(
                mapOf(
                    "k" to JsonPrimitive(it.kind.key),
                    "id" to JsonPrimitive(it.id),
                    "t" to JsonPrimitive(it.title),
                    "s" to (it.subtitle?.let { s -> JsonPrimitive(s) } ?: JsonNull),
                    "c" to (it.coverUrl?.let { c -> JsonPrimitive(c) } ?: JsonNull),
                ),
            )
        },
    ).toString()

fun parseLinks(raw: String?): List<PinnedLink> {
    if (raw == null) return emptyList()
    val array =
        try {
            Json.parseToJsonElement(raw) as? JsonArray
        } catch (_: Exception) {
            null
        } ?: return emptyList()
    return array
        .mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null

            fun str(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

            val kind = LinkKind.fromKey(str("k")) ?: return@mapNotNull null
            val id = str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = str("t")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            PinnedLink(kind, id, title, str("s")?.ifEmpty { null }, str("c")?.ifEmpty { null })
        }.distinctBy { it.key }
        .take(SPEED_DIAL_MAX_PINS)
}
