package id.my.aurely.shared.data.remote

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.result.map
import id.my.aurely.shared.core.text.encodeUriComponent
import id.my.aurely.shared.core.text.stripLyricCredits
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.data.dto.LyricsRecordDto
import id.my.aurely.shared.data.dto.LyricsSource
import id.my.aurely.shared.data.dto.NeteaseSongDto
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.dto.parseLrclibList
import id.my.aurely.shared.data.dto.parseLrclibRecord
import id.my.aurely.shared.data.dto.parseNeteaseLyric
import id.my.aurely.shared.data.dto.parseNeteaseSongs
import id.my.aurely.shared.data.dto.parseOvhLyrics
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlin.math.floor

internal const val LRCLIB_BASE_URL = "https://lrclib.net/api"
internal const val LYRICS_OVH_BASE_URL = "https://api.lyrics.ovh/v1"
internal const val NETEASE_BASE_URL = "https://music.163.com"

internal const val LYRICS_TIMEOUT_MS = 12_000L

internal const val NETEASE_MAX_LYRIC_REQUESTS = 3

private val JSON_HEADERS = mapOf("Accept" to "application/json")

data class LyricsQuery(
    val baseTitle: String,
    val title: String,
    val artists: String,
    val primaryArtist: String,
    val album: String?,
    val durationSeconds: Double?,
)

class LyricsApi(
    private val http: ApiHttp,
    neteaseBaseUrl: String = NETEASE_BASE_URL,
) {
    private val neteaseBase: String = neteaseBaseUrl.trim().trimEnd('/')

    suspend fun lrclibRecords(query: LyricsQuery): AppResult<List<LyricsRecordDto>> =
        coroutineScope<AppResult<List<LyricsRecordDto>>> {
            val exactParams = mutableListOf("track_name" to query.baseTitle, "artist_name" to query.artists)
            val album = query.album
            if (!album.isNullOrEmpty()) exactParams += "album_name" to album
            val duration = query.durationSeconds
            if (duration != null && duration != 0.0 && !duration.isNaN()) {
                exactParams += "duration" to roundHalfUp(duration).toString()
            }
            val fieldParams =
                if (query.primaryArtist.isNotEmpty()) {
                    listOf("track_name" to query.title, "artist_name" to query.primaryArtist)
                } else {
                    listOf("track_name" to query.title)
                }
            val freeText = "${query.title} ${query.primaryArtist}".trimJs()

            val requests =
                listOf(
                    async { getJson(LRCLIB_BASE_URL, "/get", exactParams) },
                    async { getJson(LRCLIB_BASE_URL, "/search", fieldParams) },
                    async { getJson(LRCLIB_BASE_URL, "/search", listOf("q" to freeText)) },
                )
            val results = requests.awaitAll()

            val records = mutableListOf<LyricsRecordDto>()
            (results[0] as? Outcome.Ok)?.value?.let { parseLrclibRecord(it) }?.let { records += it }
            for (result in results.drop(1)) {
                val body = (result as? Outcome.Ok)?.value
                if (body is JsonArray) records += parseLrclibList(body)
            }
            val failed = results.firstOrNull { it is Outcome.Err } as? Outcome.Err
            if (failed != null && records.isEmpty()) Outcome.Err(failed.error) else Outcome.Ok(records)
        }

    suspend fun searchNetease(
        title: String,
        artist: String,
    ): AppResult<List<NeteaseSongDto>> {
        val params =
            listOf("s" to "$title $artist".trimJs(), "type" to "1", "limit" to "8", "offset" to "0")
        return when (val result = getJson(neteaseBase, "/api/search/get", params)) {
            is Outcome.Ok -> Outcome.Ok(parseNeteaseSongs(result.value))
            is Outcome.Err -> result
        }
    }

    suspend fun neteaseSyncedLyric(songId: String): AppResult<String?> {
        val params = listOf("id" to songId, "lv" to "-1", "kv" to "-1", "tv" to "-1")
        return when (val result = getJson(neteaseBase, "/api/song/lyric", params)) {
            is Outcome.Ok -> Outcome.Ok(parseNeteaseLyric(result.value))
            is Outcome.Err -> result
        }
    }

    suspend fun neteaseRecords(
        title: String,
        artist: String,
        isMatch: (NeteaseSongDto) -> Boolean,
    ): AppResult<List<LyricsRecordDto>> {
        val found =
            when (val search = searchNetease(title, artist)) {
                is Outcome.Ok -> search.value
                is Outcome.Err -> return search
            }
        val songs = found.filter(isMatch).take(NETEASE_MAX_LYRIC_REQUESTS)
        val lyrics = coroutineScope { songs.map { song -> async { neteaseSyncedLyric(song.id) } }.awaitAll() }

        val records = mutableListOf<LyricsRecordDto>()
        lyrics.forEachIndexed { index, result ->
            val lrc = (result as? Outcome.Ok)?.value ?: return@forEachIndexed
            val song = songs[index]
            records +=
                LyricsRecordDto(
                    trackName = song.name,
                    artistName = song.artist,
                    durationSeconds = song.durationSeconds,
                    instrumental = false,
                    plainLyrics = null,
                    syncedLyrics = stripLyricCredits(lrc),
                    source = LyricsSource.Netease,
                )
        }
        val failed = lyrics.firstOrNull { it is Outcome.Err } as? Outcome.Err
        return if (failed != null && records.isEmpty() && songs.isNotEmpty()) {
            Outcome.Err(failed.error)
        } else {
            Outcome.Ok(records)
        }
    }

    suspend fun ovhRecords(
        title: String,
        artist: String,
    ): AppResult<List<LyricsRecordDto>> {
        if (artist.isEmpty()) return Outcome.Ok(emptyList())
        val path = "/${encodeUriComponent(artist)}/${encodeUriComponent(title)}"
        return when (val result = getJson(LYRICS_OVH_BASE_URL, path, emptyList())) {
            is Outcome.Err -> result
            is Outcome.Ok -> {
                val lyrics = parseOvhLyrics(result.value)
                Outcome.Ok(
                    if (lyrics == null) {
                        emptyList()
                    } else {
                        listOf(
                            LyricsRecordDto(
                                trackName = title,
                                artistName = artist,
                                durationSeconds = null,
                                instrumental = false,
                                plainLyrics = lyrics,
                                syncedLyrics = null,
                                source = LyricsSource.Ovh,
                            ),
                        )
                    },
                )
            }
        }
    }

    private suspend fun getJson(
        base: String,
        path: String,
        params: List<Pair<String, String>>,
    ): AppResult<JsonElement?> {
        val query = if (params.isEmpty()) "" else params.joinToString("&", prefix = "?") { formPair(it) }
        return when (val result = http.getText("$base$path$query", LYRICS_TIMEOUT_MS, JSON_HEADERS)) {
            is Outcome.Err ->
                if (result.error == MvError.BadResponse("http_404")) Outcome.Ok(null) else result
            is Outcome.Ok ->
                parseJsonText(result.value).map { if (it is JsonNull) null else it }
        }
    }
}

private fun formPair(pair: Pair<String, String>): String =
    "${encodeUriComponent(pair.first)}=${encodeUriComponent(pair.second)}"

private fun roundHalfUp(value: Double): Long = floor(value + 0.5).toLong()
