package id.my.aurely.shared.data.remote

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.text.encodeUriComponent
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.data.dto.SpotifyAccessToken
import id.my.aurely.shared.data.dto.SpotifyCollectionInfo
import id.my.aurely.shared.data.dto.SpotifyPlaylistDto
import id.my.aurely.shared.data.dto.SpotifyTrackDto
import id.my.aurely.shared.data.dto.SpotifyTrackMetaDto
import id.my.aurely.shared.data.dto.entityFromEmbedHtml
import id.my.aurely.shared.data.dto.infoFromEntity
import id.my.aurely.shared.data.dto.parseApiPlaylistInfo
import id.my.aurely.shared.data.dto.parseApiSearchTracks
import id.my.aurely.shared.data.dto.parseApiTrackPage
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.dto.parsePartnerLegacyPage
import id.my.aurely.shared.data.dto.parsePartnerPage
import id.my.aurely.shared.data.dto.tokenFromEmbedHtml
import id.my.aurely.shared.data.dto.trackMetaFromApi
import id.my.aurely.shared.data.dto.trackMetaFromEntity
import id.my.aurely.shared.data.dto.tracksFromEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.floor

private const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
private val SEED_PLAYLISTS = listOf("37i9dQZF1DXcBWIGoYBM5M", "37i9dQZEVXbMDoHDwVN2tF", "37i9dQZF1DWXRqgorJj26U")
private const val TRACK_FIELDS =
    "total,next,items(track(id,name,duration_ms,is_local,explicit,artists(name),album(name,images(url))))"
private const val TOKEN_MIN_REMAINING_S = 30.0
private const val TOKEN_ASSUMED_LIFETIME_S = 600L
private const val MAX_PAGES = 200
private const val PATHFINDER_URL = "https://api-partner.spotify.com/pathfinder/v1/query"
private const val DEFAULT_PLAYLIST_TITLE = "Spotify playlist"

internal const val SPOTIFY_GET_TIMEOUT_MS = 20_000L
internal const val SPOTIFY_POST_TIMEOUT_MS = 30_000L

object SpotifyDirectError {
    const val NOT_FOUND = "spotify_not_found"

    const val NO_RESULTS = "spotify_no_results"

    const val EMPTY_QUERY = "spotify_empty_query"

    const val NO_TOKEN = "spotify_no_token"
    const val FAILED = "spotify_failed"
    const val INCOMPLETE = "spotify_incomplete"
    const val UNKNOWN_STRUCTURE = "spotify_unknown_structure"
    const val NOT_JSON = "spotify_not_json"
}

fun isSpotifyRetryable(error: MvError): Boolean =
    !(
        error is MvError.BadResponse &&
            (
                error.detail == SpotifyDirectError.NOT_FOUND ||
                    error.detail == SpotifyDirectError.NO_RESULTS ||
                    error.detail == SpotifyDirectError.EMPTY_QUERY
            )
    )

internal fun httpStatusOf(error: MvError): Int? =
    (error as? MvError.BadResponse)?.detail?.removePrefix("http_")?.takeIf { it != error.detail }?.toIntOrNull()

private fun allDeterministic(failures: List<MvError>): Boolean =
    failures.isNotEmpty() && failures.all { httpStatusOf(it) in setOf(400, 403, 404) }

private class EmbedTarget(
    val kind: String,
    val id: String,
)

class SpotifyDirectApi(
    private val http: ApiHttp,
    private val clock: Clock,
    private val endpoints: ApiEndpoints = ApiEndpoints(),
) {
    private val tokenLock = Mutex()
    private var cachedToken: SpotifyAccessToken? = null

    suspend fun invalidateAccessToken() = tokenLock.withLock { cachedToken = null }

    private fun nowSeconds(): Double = clock.nowMs() / 1000.0

    private fun usable(
        token: SpotifyAccessToken?,
        nowS: Double,
    ): Boolean = token != null && (token.expiresAtS == null || token.expiresAtS - nowS > TOKEN_MIN_REMAINING_S)

    private suspend fun embedHtml(
        kind: String,
        id: String,
    ): AppResult<String> =
        http.getText(
            "https://open.spotify.com/embed/$kind/$id",
            SPOTIFY_GET_TIMEOUT_MS,
            mapOf(
                "User-Agent" to USER_AGENT,
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                "Accept-Language" to "en-US,en;q=0.9",
                "Referer" to "https://open.spotify.com/",
            ),
        )

    private fun parseJson(body: String): AppResult<JsonElement> = parseJsonText(body, SpotifyDirectError.NOT_JSON)

    private suspend fun apiGet(
        url: String,
        token: String,
    ): AppResult<JsonElement> {
        val result =
            http.getText(
                url,
                SPOTIFY_GET_TIMEOUT_MS,
                mapOf("Authorization" to "Bearer $token", "Accept" to "application/json"),
            )
        if (result is Outcome.Err) {
            if (httpStatusOf(result.error) == 401 || httpStatusOf(result.error) == 403) invalidateAccessToken()
            return result
        }
        return parseJson((result as Outcome.Ok).value)
    }

    private suspend fun tokenFromEmbed(
        kind: String,
        id: String,
    ): SpotifyAccessToken? = (embedHtml(kind, id) as? Outcome.Ok)?.value?.let { tokenFromEmbedHtml(it) }

    private suspend fun tokenFromAnonymousEndpoint(): SpotifyAccessToken? {
        for (reason in listOf("transport", "init")) {
            val body =
                http.getText(
                    "https://open.spotify.com/get_access_token?reason=$reason&productType=web_player",
                    SPOTIFY_GET_TIMEOUT_MS,
                    mapOf("Accept" to "*/*", "Referer" to "https://open.spotify.com/", "User-Agent" to USER_AGENT),
                )
            val text = (body as? Outcome.Ok)?.value ?: continue
            val obj = (parseJson(text) as? Outcome.Ok)?.value as? JsonObject ?: continue
            val token = obj["accessToken"].nonBlankString() ?: continue
            val ms = obj["accessTokenExpirationTimestampMs"].numberOrNull()
            return SpotifyAccessToken(token, ms?.let { floor(it / 1000.0).toLong() })
        }
        return null
    }

    private fun JsonElement?.nonBlankString(): String? {
        val p = this as? JsonPrimitive ?: return null
        return if (p !is JsonNull && p.isString && p.content.trimJs().isNotEmpty()) p.content else null
    }

    private fun JsonElement?.numberOrNull(): Double? {
        val p = this as? JsonPrimitive ?: return null
        return if (p is JsonNull || p.isString) null else p.content.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private suspend fun accessToken(target: EmbedTarget?): AppResult<String> {
        val nowS = nowSeconds()
        tokenLock.withLock { cachedToken }?.takeIf { usable(it, nowS) }?.let { return Outcome.Ok(it.token) }
        val sources = mutableListOf<suspend () -> SpotifyAccessToken?>()
        if (target != null) sources.add { tokenFromEmbed(target.kind, target.id) }
        for (seed in SEED_PLAYLISTS) sources.add { tokenFromEmbed("playlist", seed) }
        sources.add { tokenFromAnonymousEndpoint() }
        val token =
            firstValid(sources) { usable(it, nowS) }
                ?: return Outcome.Err(MvError.BadResponse(SpotifyDirectError.NO_TOKEN))
        val expiresAt = token.expiresAtS ?: (floor(nowS).toLong() + TOKEN_ASSUMED_LIFETIME_S)
        val stored = SpotifyAccessToken(token.token, expiresAt)
        tokenLock.withLock { cachedToken = stored }
        return Outcome.Ok(token.token)
    }

    private suspend fun tracksViaApi(
        id: String,
        token: String,
    ): AppResult<List<SpotifyTrackDto>> {
        val tracks = mutableListOf<SpotifyTrackDto>()
        val fields = encodeUriComponent(TRACK_FIELDS)
        var next: String? = "https://api.spotify.com/v1/playlists/$id/tracks?offset=0&limit=100&fields=$fields"
        var page = 0
        while (next != null && page < MAX_PAGES) {
            val data =
                when (val r = apiGet(next, token)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return r
                }
            val parsed = parseApiTrackPage(data)
            if (parsed.itemCount == 0) break
            tracks.addAll(parsed.tracks)
            next = parsed.next
            page += 1
        }
        return Outcome.Ok(tracks)
    }

    private suspend fun infoViaApi(
        id: String,
        token: String,
    ): AppResult<SpotifyCollectionInfo> {
        val fields = encodeUriComponent("name,owner(display_name),images")
        return when (val r = apiGet("https://api.spotify.com/v1/playlists/$id?fields=$fields", token)) {
            is Outcome.Ok -> Outcome.Ok(parseApiPlaylistInfo(r.value))
            is Outcome.Err -> r
        }
    }

    private suspend fun pathfinderPost(
        body: String,
        token: String,
    ): AppResult<JsonElement> {
        val result =
            http.postJson(
                PATHFINDER_URL,
                body,
                SPOTIFY_POST_TIMEOUT_MS,
                mapOf(
                    "Authorization" to "Bearer $token",
                    "Accept" to "application/json",
                    "Referer" to "https://open.spotify.com/",
                    "User-Agent" to USER_AGENT,
                ),
            )
        return when (result) {
            is Outcome.Ok -> parseJson(result.value)
            is Outcome.Err -> result
        }
    }

    private fun partnerQuery(
        hash: String,
        id: String,
        offset: Int,
    ): String =
        buildJsonObject {
            put("operationName", "fetchPlaylist")
            putJsonObject("variables") {
                put("uri", "spotify:playlist:$id")
                put("offset", offset)
                put("limit", 100)
                put("enableWatchFeedEntrypoint", false)
            }
            putJsonObject("extensions") {
                putJsonObject("persistedQuery") {
                    put("version", 1)
                    put("sha256Hash", hash)
                }
            }
        }.toString()

    private class PartnerResult(
        val tracks: List<SpotifyTrackDto>,
        val declaredTotal: Int?,
        val info: SpotifyCollectionInfo?,
    )

    private suspend fun tracksViaPartner(
        hash: String,
        id: String,
        token: String,
    ): AppResult<PartnerResult> {
        val tracks = mutableListOf<SpotifyTrackDto>()
        var offset = 0
        var declaredTotal: Int? = null
        var info: SpotifyCollectionInfo? = null
        for (page in 0 until MAX_PAGES) {
            val data =
                when (val r = pathfinderPost(partnerQuery(hash, id, offset), token)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return r
                }
            val parsed =
                parsePartnerPage(data)
                    ?: return Outcome.Err(MvError.BadResponse(SpotifyDirectError.UNKNOWN_STRUCTURE))
            if (page == 0) {
                declaredTotal = parsed.declaredTotal
                info = parsed.info
            }
            tracks.addAll(parsed.tracks)
            val next = parsed.nextOffset ?: (offset + parsed.itemCount)
            if (parsed.itemCount == 0 || next <= offset) break
            offset = next
            if (declaredTotal != null && declaredTotal > 0 && offset >= declaredTotal) break
        }
        return Outcome.Ok(PartnerResult(tracks, declaredTotal, info))
    }

    private suspend fun tracksViaPartnerLegacy(
        hash: String,
        id: String,
        token: String,
    ): AppResult<List<SpotifyTrackDto>> {
        val tracks = mutableListOf<SpotifyTrackDto>()
        val limit = 50
        var offset = 0
        for (page in 0 until MAX_PAGES) {
            val body =
                buildJsonObject {
                    putJsonObject("variables") {
                        put("uri", "spotify:playlist:$id")
                        put("offset", offset)
                        put("limit", limit)
                    }
                    put("operationName", "queryPlaylist")
                    putJsonObject("extensions") {
                        putJsonObject("persistedQuery") {
                            put("version", 1)
                            put("sha256Hash", hash)
                        }
                    }
                }.toString()
            val data =
                when (val r = pathfinderPost(body, token)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return r
                }
            val parsed = parsePartnerLegacyPage(data)
            if (parsed.itemCount == 0) break
            tracks.addAll(parsed.tracks)
            offset += parsed.itemCount
            if (parsed.itemCount < limit) break
        }
        return Outcome.Ok(tracks)
    }

    suspend fun importPlaylist(playlistId: String): AppResult<SpotifyPlaylistDto> {
        val failures = mutableListOf<MvError>()
        var tracks: List<SpotifyTrackDto> = emptyList()
        var info: SpotifyCollectionInfo? = null

        when (val tokenResult = accessToken(EmbedTarget("playlist", playlistId))) {
            is Outcome.Err -> failures.add(tokenResult.error)
            is Outcome.Ok -> {
                val token = tokenResult.value
                var declaredTotal: Int? = null
                endpoints.fetchPlaylistHash()?.let { hash ->
                    when (val r = tracksViaPartner(hash, playlistId, token)) {
                        is Outcome.Ok -> {
                            tracks = r.value.tracks
                            declaredTotal = r.value.declaredTotal
                            info = r.value.info
                        }
                        is Outcome.Err -> failures.add(r.error)
                    }
                }
                if (tracks.isEmpty()) {
                    endpoints.queryPlaylistHash()?.let { hash ->
                        when (val r = tracksViaPartnerLegacy(hash, playlistId, token)) {
                            is Outcome.Ok -> tracks = r.value
                            is Outcome.Err -> failures.add(r.error)
                        }
                    }
                }
                val total = declaredTotal
                val partnerComplete = tracks.isNotEmpty() && total != null && total > 0 && tracks.size >= total
                if (!partnerComplete) {
                    when (val r = tracksViaApi(playlistId, token)) {
                        is Outcome.Ok -> if (r.value.size > tracks.size) tracks = r.value
                        is Outcome.Err -> failures.add(r.error)
                    }
                }
                if (info?.title.isNullOrEmpty()) {
                    when (val r = infoViaApi(playlistId, token)) {
                        is Outcome.Ok -> info = r.value
                        is Outcome.Err -> failures.add(r.error)
                    }
                }
            }
        }

        if (tracks.isEmpty() || info?.title.isNullOrEmpty()) {
            when (val html = embedHtml("playlist", playlistId)) {
                is Outcome.Err -> failures.add(html.error)
                is Outcome.Ok ->
                    when (val entity = entityFromEmbedHtml(html.value)) {
                        is Outcome.Err -> failures.add(entity.error)
                        is Outcome.Ok -> {
                            val embedInfo = infoFromEntity(entity.value)
                            if (info?.title.isNullOrEmpty()) {
                                info = embedInfo.copy(cover = info?.cover?.ifEmpty { null } ?: embedInfo.cover)
                            }
                            if (tracks.isEmpty()) {
                                tracks = tracksFromEntity(entity.value)
                            }
                        }
                    }
            }
        }

        if (tracks.isEmpty()) {
            val code = if (allDeterministic(failures)) SpotifyDirectError.NOT_FOUND else SpotifyDirectError.FAILED
            return Outcome.Err(MvError.BadResponse(code))
        }
        val finalInfo = info
        return Outcome.Ok(
            SpotifyPlaylistDto(
                author = finalInfo?.author,
                title = finalInfo?.title?.trimJs()?.ifEmpty { null } ?: DEFAULT_PLAYLIST_TITLE,
                cover = finalInfo?.cover ?: "",
                tracks = tracks,
            ),
        )
    }

    suspend fun importTrack(trackId: String): AppResult<SpotifyTrackMetaDto> {
        val failures = mutableListOf<MvError>()
        when (val token = accessToken(EmbedTarget("track", trackId))) {
            is Outcome.Err -> failures.add(token.error)
            is Outcome.Ok ->
                when (val r = apiGet("https://api.spotify.com/v1/tracks/$trackId", token.value)) {
                    is Outcome.Err -> failures.add(r.error)
                    is Outcome.Ok ->
                        trackMetaFromApi(r.value)?.let { return Outcome.Ok(it) }
                            ?: failures.add(MvError.BadResponse(SpotifyDirectError.INCOMPLETE))
                }
        }
        when (val html = embedHtml("track", trackId)) {
            is Outcome.Err -> failures.add(html.error)
            is Outcome.Ok ->
                when (val entity = entityFromEmbedHtml(html.value)) {
                    is Outcome.Err -> failures.add(entity.error)
                    is Outcome.Ok ->
                        trackMetaFromEntity(entity.value, trackId)?.let { return Outcome.Ok(it) }
                            ?: failures.add(MvError.BadResponse(SpotifyDirectError.INCOMPLETE))
                }
        }
        val code = if (allDeterministic(failures)) SpotifyDirectError.NOT_FOUND else SpotifyDirectError.FAILED
        return Outcome.Err(MvError.BadResponse(code))
    }

    private suspend fun searchItems(
        query: String,
        limit: Int,
    ): AppResult<List<SpotifyTrackMetaDto>?> {
        val token =
            when (val r = accessToken(null)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val url = "https://api.spotify.com/v1/search?q=${encodeUriComponent(query)}&type=track&limit=$limit"
        return when (val r = apiGet(url, token)) {
            is Outcome.Ok -> Outcome.Ok(parseApiSearchTracks(r.value))
            is Outcome.Err -> r
        }
    }

    suspend fun searchTrack(query: String): AppResult<SpotifyTrackMetaDto> {
        val text = query.trimJs()
        if (text.isEmpty()) return Outcome.Err(MvError.BadResponse(SpotifyDirectError.EMPTY_QUERY))
        val failures = mutableListOf<MvError>()
        when (val r = searchItems(text, 5)) {
            is Outcome.Err -> failures.add(r.error)
            is Outcome.Ok -> {
                val found = r.value
                if (found != null) {
                    val first = found.firstOrNull()
                    if (first != null) return Outcome.Ok(first)
                    return Outcome.Err(MvError.BadResponse(SpotifyDirectError.NO_RESULTS))
                }
                failures.add(MvError.BadResponse(SpotifyDirectError.UNKNOWN_STRUCTURE))
            }
        }
        val code = if (allDeterministic(failures)) SpotifyDirectError.NOT_FOUND else SpotifyDirectError.FAILED
        return Outcome.Err(MvError.BadResponse(code))
    }

    suspend fun searchTracks(
        query: String,
        limit: Int = 10,
    ): AppResult<List<SpotifyTrackMetaDto>> {
        val text = query.trimJs()
        if (text.isEmpty()) return Outcome.Ok(emptyList())
        return when (val r = searchItems(text, limit.coerceIn(1, 10))) {
            is Outcome.Ok -> Outcome.Ok(r.value ?: emptyList())
            is Outcome.Err -> r
        }
    }
}
