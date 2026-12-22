package id.my.aurely.shared.data.dto

import id.my.aurely.shared.core.text.trimJs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

const val DEFAULT_SUGGESTION_LIMIT = 8

private const val MUSICBRAINZ_MIN_SCORE = 60

private fun JsonElement?.orElse(other: () -> JsonElement?): JsonElement? =
    if (this == null || this is JsonNull) other() else this

private fun suggestionText(renderer: JsonElement?): String? {
    val suggestion = renderer.asObjectOrNull()?.get("suggestion").asObjectOrNull()
    val runs = suggestion?.get("runs") as? JsonArray ?: return null
    return runs.joinToString("") { run -> run.asObjectOrNull()?.get("text").stringOrNull() ?: "" }.trimJs()
}

fun parseYtmSuggestions(
    body: JsonElement?,
    limit: Int = DEFAULT_SUGGESTION_LIMIT,
): List<String> {
    val contents = body.asObjectOrNull()?.get("contents") as? JsonArray ?: return emptyList()
    val first = contents.firstOrNull().asObjectOrNull() ?: return emptyList()
    val section = first["searchSuggestionsSectionRenderer"].asObjectOrNull()
    val items = section?.get("contents") as? JsonArray ?: return emptyList()
    val out = mutableListOf<String>()
    for (item in items) {
        val record = item.asObjectOrNull() ?: continue
        val renderer = record["searchSuggestionRenderer"].orElse { record["historySuggestionRenderer"] }
        val text = suggestionText(renderer) ?: continue
        if (text.isNotEmpty() && text !in out) out.add(text)
        if (out.size >= limit) break
    }
    return out
}

fun parseItunesSuggestions(
    body: JsonElement?,
    limit: Int = DEFAULT_SUGGESTION_LIMIT,
): List<String> {
    val results = body.asObjectOrNull()?.get("results") as? JsonArray ?: return emptyList()
    val out = mutableListOf<String>()
    val seen = mutableSetOf<String>()
    for (item in results) {
        val record = item.asObjectOrNull() ?: continue
        val title = record["trackName"].stringOrNull()?.trimJs().orEmpty()
        if (title.isEmpty()) continue
        val artist = record["artistName"].stringOrNull()?.trimJs().orEmpty()
        val text = if (artist.isNotEmpty()) "$title $artist" else title
        if (!seen.add(text.lowercase())) continue
        out.add(text)
        if (out.size >= limit) break
    }
    return out
}

private fun creditText(credit: List<JsonElement>): String =
    credit
        .mapIndexed { index, element ->
            val part = element.asObjectOrNull()
            val name =
                part?.get("name").stringOrNull()
                    ?: part?.get("artist").asObjectOrNull()?.get("name").stringOrNull()
                    ?: ""
            val join = part?.get("joinphrase").stringOrNull() ?: ""
            if (index < credit.size - 1) "$name$join" else name
        }.joinToString("")
        .trimJs()

fun parseMusicBrainzSuggestions(
    body: JsonElement?,
    limit: Int = DEFAULT_SUGGESTION_LIMIT,
): List<String> {
    val recordings = body.asObjectOrNull()?.get("recordings") as? JsonArray ?: return emptyList()
    val out = mutableListOf<String>()
    val seen = mutableSetOf<String>()
    for (item in recordings) {
        val record = item.asObjectOrNull() ?: continue
        val title = record["title"].stringOrNull()?.trimJs().orEmpty()
        if (title.isEmpty()) continue
        val score = record["score"].numberOrNull()
        if (score != null && score < MUSICBRAINZ_MIN_SCORE) continue
        val artist = creditText((record["artist-credit"] as? JsonArray).orEmpty())
        val text = if (artist.isNotEmpty()) "$title $artist" else title
        if (!seen.add(text.lowercase())) continue
        out.add(text)
        if (out.size >= limit) break
    }
    return out
}

private const val LUCENE_SPECIAL = "+-&|!(){}[]^\"~*?:\\/"

fun escapeLucene(text: String): String {
    val out = StringBuilder(text.length + 8)
    for (ch in text) {
        if (ch in LUCENE_SPECIAL) out.append('\\')
        out.append(ch)
    }
    return out.toString()
}

fun mergeSuggestions(
    lists: List<List<String>>,
    query: String,
    limit: Int,
): List<String> {
    val seen = mutableSetOf(query.trimJs().lowercase())
    val out = mutableListOf<String>()
    for (list in lists) {
        for (text in list) {
            val trimmed = text.trimJs()
            val key = trimmed.lowercase()
            if (key.isEmpty() || !seen.add(key)) continue
            out.add(trimmed)
            if (out.size >= limit) return out
        }
    }
    return out
}
