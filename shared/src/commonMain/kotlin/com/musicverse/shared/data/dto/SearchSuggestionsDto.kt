package com.musicverse.shared.data.dto

import com.musicverse.shared.core.text.trimJs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

/** Jumlah saran bawaan (legacy `options.limit ?? 8`). */
const val DEFAULT_SUGGESTION_LIMIT = 8

private const val MUSICBRAINZ_MIN_SCORE = 60

private fun JsonElement?.orElse(other: () -> JsonElement?): JsonElement? =
    if (this == null || this is JsonNull) other() else this

/** `runs[].text` (hanya yang string) digabung lalu `trim()`; `runs` bukan array = `null`. */
private fun suggestionText(renderer: JsonElement?): String? {
    val suggestion = renderer.asObjectOrNull()?.get("suggestion").asObjectOrNull()
    val runs = suggestion?.get("runs") as? JsonArray ?: return null
    return runs.joinToString("") { run -> run.asObjectOrNull()?.get("text").stringOrNull() ?: "" }.trimJs()
}

/**
 * Padanan `parseYtmSuggestions` (`plugins/suggestions.ts`): hanya bagian PERTAMA `contents`
 * (`searchSuggestionsSectionRenderer.contents`) yang dibaca; tiap butir memakai `searchSuggestionRenderer`, kalau
 * tidak ada `historySuggestionRenderer` (riwayat pencarian akun ikut menjadi saran). Teks kosong dan duplikat
 * persis (peka huruf besar/kecil) dilewati; berhenti di [limit].
 */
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

/**
 * Padanan `parseItunesSuggestions`: "judul artis" dari `results[].trackName` + `artistName` (di-`trim()`), tanpa
 * duplikat (tak peka huruf besar/kecil); butir tanpa judul dilewati.
 */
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

/**
 * Padanan `parseMusicBrainzSuggestions`: "judul artis" dari `recordings[]` (`title` + `artist-credit`, gabung
 * `name` + `joinphrase`), tanpa duplikat. `score` angka < 60 dibuang (tanpa `score` tetap lolos).
 */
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

/**
 * Padanan `escapeLucene`: beri `\` di depan karakter khusus Lucene supaya judul seperti `Hello: (Live)` tidak
 * ditolak MusicBrainz (HTTP 400).
 */
fun escapeLucene(text: String): String {
    val out = StringBuilder(text.length + 8)
    for (ch in text) {
        if (ch in LUCENE_SPECIAL) out.append('\\')
        out.append(ch)
    }
    return out.toString()
}

/**
 * Padanan `mergeSuggestions`: gabungkan daftar berurutan tanpa duplikat (tak peka huruf besar/kecil), tanpa yang
 * sama dengan [query], dan tanpa teks kosong; tiap teks di-`trim()`; berhenti di [limit].
 */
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
