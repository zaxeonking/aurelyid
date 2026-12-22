package id.my.aurely.shared.data.remote

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.result.map
import id.my.aurely.shared.core.text.encodeUriComponent
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.normalizeIsrc
import id.my.aurely.shared.data.dto.numberOrNull
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.dto.stringOrNull
import id.my.aurely.shared.domain.lyrics.AttributedLines
import id.my.aurely.shared.domain.lyrics.LyricAttribution
import id.my.aurely.shared.domain.lyrics.LyricLine
import id.my.aurely.shared.domain.lyrics.MAX_DURATION_DIFF_S
import id.my.aurely.shared.domain.lyrics.matchesTrack
import id.my.aurely.shared.domain.lyrics.parseLrc
import id.my.aurely.shared.domain.lyrics.parseTtml
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlin.math.abs
import kotlin.math.floor

internal const val UNISON_BASE_URL = "https://unison.betterlyrics.org"
internal const val QQ_LYRICS_BASE_URL = "https://c.y.qq.com"

private val JSON_HEADERS = mapOf("Accept" to "application/json")
private val QQ_HEADERS = mapOf("Accept" to "application/json", "Referer" to "https://y.qq.com/")

class ExtraLyricsApi(
    private val http: ApiHttp,
    unisonBaseUrl: String = UNISON_BASE_URL,
    qqBaseUrl: String = QQ_LYRICS_BASE_URL,
) {
    private val unisonBase = unisonBaseUrl.trim().trimEnd('/')
    private val qqBase = qqBaseUrl.trim().trimEnd('/')

    suspend fun unisonLines(query: WordLyricsQuery): AppResult<AttributedLines?> {
        if (query.title.isEmpty()) return Outcome.Ok(null)
        if (unisonBase.isEmpty()) return Outcome.Err(MvError.Unsupported)
        val params =
            buildList {
                add("song=${encodeUriComponent(query.title)}")
                if (query.artist.isNotEmpty()) add("artist=${encodeUriComponent(query.artist)}")
                if (!query.album.isNullOrEmpty()) add("album=${encodeUriComponent(query.album)}")
                query.durationSeconds?.takeIf { it > 0.0 && it.isFinite() }?.let { add("duration=${floor(it + 0.5).toLong()}") }
                normalizeIsrc(query.isrc)?.let { add("isrc=$it") }
            }.joinToString("&")
        val body =
            when (val result = getJson("$unisonBase/lyrics?$params", JSON_HEADERS)) {
                is Outcome.Err -> return result
                is Outcome.Ok -> result.value
            }
        val root = body.asObjectOrNull() ?: return Outcome.Ok(null)
        if ((root["success"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "false") return Outcome.Ok(null)
        val data = root["data"].asObjectOrNull() ?: return Outcome.Ok(null)
        val text = data["lyrics"].stringOrNull()?.takeIf { it.isNotBlank() } ?: return Outcome.Ok(null)
        val lines =
            when (data["format"].stringOrNull()?.lowercase()) {
                "ttml" -> parseTtml(text)
                "lrc" -> parseLrc(text)
                else -> emptyList()
            }
        if (lines.isEmpty() || !hasRealTimes(lines)) return Outcome.Ok(null)
        return Outcome.Ok(AttributedLines(lines, unisonAttribution(data)))
    }

    private fun unisonAttribution(data: JsonObject): LyricAttribution {
        val videoId = data["videoId"].stringOrNull()?.takeIf { it.isNotBlank() }
        val submitter = data["submitter"].asObjectOrNull()
        val name = submitter?.get("displayName").stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val keyId = submitter?.get("keyId").stringOrNull()?.takeIf { it.isNotBlank() }
        return LyricAttribution(
            songUrl = videoId?.let { "$UNISON_BASE_URL/song/${encodeUriComponent(it)}" } ?: UNISON_BASE_URL,
            submitterName = name,
            submitterUrl = keyId?.let { "$UNISON_BASE_URL/curator/${encodeUriComponent(it)}" },
        )
    }

    suspend fun qqMusicLines(query: WordLyricsQuery): AppResult<List<LyricLine>?> {
        if (query.title.isEmpty()) return Outcome.Ok(null)
        if (qqBase.isEmpty()) return Outcome.Err(MvError.Unsupported)
        val keyword = listOf(query.title, query.artist).filter { it.isNotEmpty() }.joinToString(" ")
        val search =
            when (val result = getJson("$qqBase/soso/fcgi-bin/client_search_cp?w=${encodeUriComponent(keyword)}&format=json&p=1&n=8", QQ_HEADERS)) {
                is Outcome.Err -> return result
                is Outcome.Ok -> result.value
            }
        val list = search.asObjectOrNull()?.get("data").asObjectOrNull()?.get("song").asObjectOrNull()?.get("list") as? JsonArray
        val mid =
            list
                ?.mapNotNull { it.asObjectOrNull() }
                ?.firstOrNull { song ->
                    val name = song["songname"].stringOrNull() ?: return@firstOrNull false
                    val singer = (song["singer"] as? JsonArray)?.mapNotNull { it.asObjectOrNull()?.get("name").stringOrNull() }?.joinToString(", ").orEmpty()
                    val interval = song["interval"].numberOrNull()
                    matchesTrack(name, singer, query.title, query.artist) &&
                        (interval == null || query.durationSeconds == null || abs(interval - query.durationSeconds) <= MAX_DURATION_DIFF_S)
                }?.get("songmid").stringOrNull()
                ?: return Outcome.Ok(null)
        val lyricBody =
            when (val result = getJson("$qqBase/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=${encodeUriComponent(mid)}&format=json&nobase64=1", QQ_HEADERS)) {
                is Outcome.Err -> return result
                is Outcome.Ok -> result.value
            }
        val raw = lyricBody.asObjectOrNull()?.get("lyric").stringOrNull()?.takeIf { it.isNotBlank() } ?: return Outcome.Ok(null)
        val lines = parseLrc(decodeHtmlEntities(raw))
        return Outcome.Ok(lines.takeIf { it.isNotEmpty() && hasRealTimes(it) })
    }

    private fun hasRealTimes(lines: List<LyricLine>): Boolean = lines.map { it.time }.distinct().size > 1

    private fun decodeHtmlEntities(s: String): String =
        s.replace("&#58;", ":").replace("&#46;", ".").replace("&#10;", "\n").replace("&#13;", "")
            .replace("&apos;", "'").replace("&quot;", "\"").replace("&amp;", "&")

    private suspend fun getJson(
        url: String,
        headers: Map<String, String>,
    ): AppResult<JsonElement?> =
        when (val result = http.getText(url, WORD_LYRICS_TIMEOUTS.perRequestMs, headers)) {
            is Outcome.Err -> if (result.error == MvError.BadResponse("http_404")) Outcome.Ok(null) else result
            is Outcome.Ok -> parseJsonText(result.value).map { if (it is JsonNull) null else it }
        }
}
