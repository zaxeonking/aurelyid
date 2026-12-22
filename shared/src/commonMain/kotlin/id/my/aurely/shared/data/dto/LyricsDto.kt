package id.my.aurely.shared.data.dto

import id.my.aurely.shared.core.text.trimJs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

enum class LyricsSource { Lrclib, Netease, Ovh }

data class LyricsRecordDto(
    val trackName: String,
    val artistName: String,
    val durationSeconds: Double?,
    val instrumental: Boolean,
    val plainLyrics: String?,
    val syncedLyrics: String?,
    val source: LyricsSource,
)

data class NeteaseSongDto(
    val id: String,
    val name: String,
    val artist: String,
    val durationSeconds: Double?,
)

private fun JsonElement?.nonBlankTextOrNull(): String? = stringOrNull()?.takeIf { it.trimJs() != "" }

private fun JsonElement?.finiteNumberOrNull(): Double? = numberOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }

fun parseLrclibRecord(element: JsonElement?): LyricsRecordDto? {
    if (element == null || element is JsonNull) return null
    val obj = element as? JsonObject
    if (obj == null && element !is JsonArray) return null
    return LyricsRecordDto(
        trackName = obj?.get("trackName").text(),
        artistName = obj?.get("artistName").text(),
        durationSeconds = obj?.get("duration").finiteNumberOrNull(),
        instrumental = obj?.get("instrumental").isJsonTrue(),
        plainLyrics = obj?.get("plainLyrics").nonBlankTextOrNull(),
        syncedLyrics = obj?.get("syncedLyrics").nonBlankTextOrNull(),
        source = LyricsSource.Lrclib,
    )
}

fun parseLrclibList(element: JsonElement?): List<LyricsRecordDto> =
    (element as? JsonArray).orEmpty().mapNotNull { parseLrclibRecord(it) }

private fun JsonElement?.namesOf(): String =
    (this as? JsonArray)
        .orEmpty()
        .map { it.asObjectOrNull()?.get("name").text() }
        .filter { it != "" }
        .joinToString(", ")

fun parseNeteaseSongs(body: JsonElement?): List<NeteaseSongDto> {
    val result = body.asObjectOrNull()?.get("result").asObjectOrNull()
    val songs = result?.get("songs") as? JsonArray ?: return emptyList()
    return songs.mapNotNull { raw ->
        val item = raw.asObjectOrNull() ?: return@mapNotNull null
        val id = item["id"].let { if (it.numberOrNull() != null) it.idTextOrNull() else null }
        val name = item["name"].stringOrNull()
        if (id == null || name == null) return@mapNotNull null
        val artists = item["artists"] as? JsonArray ?: item["ar"] as? JsonArray
        val millis = item["duration"].numberOrNull() ?: item["dt"].numberOrNull()
        NeteaseSongDto(id, name, artists.namesOf(), millis?.let { it / 1000.0 })
    }
}

private val LRC_TIMESTAMP = Regex("\\[\\d{1,3}:\\d{2}")

fun parseNeteaseLyric(body: JsonElement?): String? {
    val obj = body as? JsonObject ?: return null
    val lyric = obj["lrc"].asObjectOrNull()?.get("lyric").stringOrNull() ?: return null
    return lyric.takeIf { LRC_TIMESTAMP.containsMatchIn(it) }
}

fun parseOvhLyrics(body: JsonElement?): String? =
    body.asObjectOrNull()?.get("lyrics").stringOrNull()?.trimJs()?.takeIf { it != "" }
