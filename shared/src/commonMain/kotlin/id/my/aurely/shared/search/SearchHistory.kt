package id.my.aurely.shared.search

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.text.collapseJsWhitespace
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.data.storage.KeyValueStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray

const val SEARCH_HISTORY_KEY = "aurely:search-history:v1"

const val PODCAST_SEARCH_HISTORY_KEY = "mv:podcastSearchHistory:v1"

const val MAX_SEARCH_HISTORY = Int.MAX_VALUE

private const val MIN_RECORDED_LENGTH = 2
private const val MAX_RECORDED_LENGTH = 80

fun parseSearchHistory(raw: String?): List<String> {
    if (raw == null) return emptyList()
    val array =
        try {
            Json.parseToJsonElement(raw) as? JsonArray
        } catch (_: Exception) {
            null
        } ?: return emptyList()
    return array
        .mapNotNull { el ->
            val p = el as? JsonPrimitive
            if (p != null && p.isString && p.content.trimJs() != "") p.content else null
        }.take(MAX_SEARCH_HISTORY)
}

fun recordSearchIn(
    history: List<String>,
    query: String,
): List<String>? {
    val text = query.trimJs().collapseJsWhitespace()
    if (text.length < MIN_RECORDED_LENGTH || text.length > MAX_RECORDED_LENGTH) return null
    val lower = text.lowercase()
    return (listOf(text) + history.filter { it.lowercase() != lower }).take(MAX_SEARCH_HISTORY)
}

class SearchHistoryStore(
    private val store: KeyValueStore,
    private val key: String = SEARCH_HISTORY_KEY,
) {
    suspend fun read(): List<String> = parseSearchHistory(store.get(key))

    suspend fun record(query: String): List<String> {
        val current = read()
        val next = recordSearchIn(current, query) ?: return current
        store.set(key, encode(next))
        return next
    }

    suspend fun clear(): AppResult<Unit> = store.set(key, encode(emptyList()))

    private fun encode(items: List<String>): String =
        buildJsonArray { items.forEach { add(JsonPrimitive(it)) } }.toString()
}
