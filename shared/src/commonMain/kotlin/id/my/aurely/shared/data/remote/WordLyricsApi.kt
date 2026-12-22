package id.my.aurely.shared.data.remote

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.policy.TimeoutPolicy
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.result.map
import id.my.aurely.shared.core.text.encodeUriComponent
import id.my.aurely.shared.data.dto.LyricsPlusLineDto
import id.my.aurely.shared.data.dto.firstBinimumLyricsUrl
import id.my.aurely.shared.data.dto.normalizeIsrc
import id.my.aurely.shared.data.dto.parseBetterLyricsTtml
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.dto.parseLyricsPlusLines
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlin.math.floor

internal val LYRICSPLUS_DEFAULT_MIRRORS =
    listOf(
        "https://lyricsplus.prjktla.my.id",
        "https://lyricsplus.binimum.org",
        "https://lyricsplus.atomix.one",
    )
internal const val BETTERLYRICS_BASE_URL = "https://lyrics-api.boidu.dev"
internal const val BINIMUM_BASE_URL = "https://lyrics-api.binimum.org"

val WORD_LYRICS_TIMEOUTS = TimeoutPolicy(perRequestMs = 4_000L, totalMs = 7_000L)

private val JSON_HEADERS = mapOf("Accept" to "application/json")

data class WordLyricsQuery(
    val title: String,
    val artist: String,
    val album: String? = null,
    val isrc: String? = null,
    val durationSeconds: Double?,
)

class WordLyricsApi(
    private val http: ApiHttp,
    lyricsPlusMirrors: List<String> = LYRICSPLUS_DEFAULT_MIRRORS,
    betterLyricsBaseUrl: String = BETTERLYRICS_BASE_URL,
    binimumBaseUrl: String = BINIMUM_BASE_URL,
) {
    private val mirrors: List<String> = lyricsPlusMirrors.map { it.trim().trimEnd('/') }.filter { it.isNotEmpty() }
    private val betterLyricsBase: String = betterLyricsBaseUrl.trim().trimEnd('/')
    private val binimumBase: String = binimumBaseUrl.trim().trimEnd('/')

    suspend fun lyricsPlusLines(query: WordLyricsQuery): AppResult<List<LyricsPlusLineDto>?> {
        if (query.title.isEmpty()) return Outcome.Ok(null)
        if (mirrors.isEmpty()) return Outcome.Err(MvError.Unsupported)
        val params =
            queryString(
                "title" to query.title,
                "artist" to query.artist,
                "album" to query.album,
                "duration" to durationParam(query.durationSeconds),
            )
        var firstError: MvError? = null
        for (mirror in mirrors) {
            when (val result = getJson("$mirror/v2/lyrics/get?$params")) {
                is Outcome.Err -> if (firstError == null) firstError = result.error
                is Outcome.Ok -> return Outcome.Ok(result.value?.let { parseLyricsPlusLines(it) })
            }
        }
        return Outcome.Err(firstError ?: MvError.Unsupported)
    }

    suspend fun betterLyricsTtml(query: WordLyricsQuery): AppResult<String?> {
        if (query.title.isEmpty()) return Outcome.Ok(null)
        if (betterLyricsBase.isEmpty()) return Outcome.Err(MvError.Unsupported)
        val params =
            queryString(
                "s" to query.title,
                "a" to query.artist,
                "al" to query.album,
                "d" to durationParam(query.durationSeconds),
            )
        return when (val result = getJson("$betterLyricsBase/getLyrics?$params")) {
            is Outcome.Err -> result
            is Outcome.Ok -> Outcome.Ok(parseBetterLyricsTtml(result.value))
        }
    }

    suspend fun binimumTtml(query: WordLyricsQuery): AppResult<String?> {
        if (query.title.isEmpty()) return Outcome.Ok(null)
        if (binimumBase.isEmpty()) return Outcome.Err(MvError.Unsupported)
        val isrc = normalizeIsrc(query.isrc)
        val byMetadata =
            queryString(
                "track" to query.title,
                "artist" to query.artist,
                "album" to query.album,
                "duration" to durationParam(query.durationSeconds),
            )
        val searches = if (isrc != null) listOf(queryString("isrc" to isrc), byMetadata) else listOf(byMetadata)

        var firstError: MvError? = null
        for (search in searches) {
            val body =
                when (val result = getJson("$binimumBase/?$search")) {
                    is Outcome.Err -> {
                        if (firstError == null) firstError = result.error
                        continue
                    }
                    is Outcome.Ok -> result.value
                }
            val url = firstBinimumLyricsUrl(body) ?: continue
            return http.getText(url, WORD_LYRICS_TIMEOUTS.perRequestMs).map { text -> text.takeIf { it.isNotEmpty() } }
        }
        val failed = firstError
        return if (failed != null) Outcome.Err(failed) else Outcome.Ok(null)
    }

    private suspend fun getJson(url: String): AppResult<JsonElement?> =
        when (val result = http.getText(url, WORD_LYRICS_TIMEOUTS.perRequestMs, JSON_HEADERS)) {
            is Outcome.Err ->
                if (result.error == MvError.BadResponse("http_404")) Outcome.Ok(null) else result
            is Outcome.Ok ->
                parseJsonText(result.value).map { if (it is JsonNull) null else it }
        }
}

private fun queryString(vararg params: Pair<String, String?>): String =
    params
        .mapNotNull { (name, value) ->
            if (value.isNullOrEmpty()) null else "${encodeUriComponent(name)}=${encodeUriComponent(value)}"
        }.joinToString("&")

private fun durationParam(seconds: Double?): String? {
    if (seconds == null || seconds == 0.0 || seconds.isNaN() || seconds.isInfinite()) return null
    return floor(seconds + 0.5).toLong().toString()
}
