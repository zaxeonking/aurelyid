package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.dto.SpotifyAccessToken
import com.musicverse.shared.data.dto.SpotifyCollectionInfo
import com.musicverse.shared.data.dto.SpotifyPlaylistDto
import com.musicverse.shared.data.dto.SpotifyTrackDto
import com.musicverse.shared.data.dto.SpotifyTrackMetaDto
import com.musicverse.shared.data.dto.entityFromEmbedHtml
import com.musicverse.shared.data.dto.infoFromEntity
import com.musicverse.shared.data.dto.parseApiPlaylistInfo
import com.musicverse.shared.data.dto.parseApiSearchTracks
import com.musicverse.shared.data.dto.parseApiTrackPage
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.dto.parsePartnerLegacyPage
import com.musicverse.shared.data.dto.parsePartnerPage
import com.musicverse.shared.data.dto.tokenFromEmbedHtml
import com.musicverse.shared.data.dto.trackMetaFromApi
import com.musicverse.shared.data.dto.trackMetaFromEntity
import com.musicverse.shared.data.dto.tracksFromEntity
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

/** Legacy `getText`/`getJson`: 20 dtk; `pathfinderPost`: 30 dtk. */
internal const val SPOTIFY_GET_TIMEOUT_MS = 20_000L
internal const val SPOTIFY_POST_TIMEOUT_MS = 30_000L

/** Kode galat stabil untuk [MvError.BadResponse.detail]; padanan `ImporterError` legacy. */
object SpotifyDirectError {
    /** Semua jalur menjawab 400/403/404: playlist/lagu tidak ada atau privat. Mengulang percuma. */
    const val NOT_FOUND = "spotify_not_found"

    /** Pencarian sukses tetapi kosong. Mengulang percuma. */
    const val NO_RESULTS = "spotify_no_results"

    /** Kata kunci kosong. Mengulang percuma. */
    const val EMPTY_QUERY = "spotify_empty_query"

    const val NO_TOKEN = "spotify_no_token"
    const val FAILED = "spotify_failed"
    const val INCOMPLETE = "spotify_incomplete"
    const val UNKNOWN_STRUCTURE = "spotify_unknown_structure"
    const val NOT_JSON = "spotify_not_json"
}

/** Padanan `error.retryable` legacy: hanya tiga kode di atas yang pasti sama bila diulang. */
fun isSpotifyRetryable(error: MvError): Boolean =
    !(
        error is MvError.BadResponse &&
            (
                error.detail == SpotifyDirectError.NOT_FOUND ||
                    error.detail == SpotifyDirectError.NO_RESULTS ||
                    error.detail == SpotifyDirectError.EMPTY_QUERY
            )
    )

/** Status HTTP dari galat `ApiHttp` (`BadResponse("http_404")`); `null` bila bukan galat HTTP. */
internal fun httpStatusOf(error: MvError): Int? =
    (error as? MvError.BadResponse)?.detail?.removePrefix("http_")?.takeIf { it != error.detail }?.toIntOrNull()

private fun allDeterministic(failures: List<MvError>): Boolean =
    failures.isNotEmpty() && failures.all { httpStatusOf(it) in setOf(400, 403, 404) }

private class EmbedTarget(
    val kind: String,
    val id: String,
)

/**
 * Klien Spotify LANGSUNG (kelas B, tidak resmi; `plugins/spotifyImporter.ts`): token anonim dari halaman embed, API
 * partner (pathfinder), API resmi `api.spotify.com/v1`, dan halaman embed sebagai cadangan. Hasil = DTO yang sudah
 * ada (`SpotifyPlaylistDto`) atau [SpotifyTrackMetaDto]. Tanpa coba-ulang di sini (importer legacy diulang oleh
 * pemanggil; lihat [SpotifySourceApi]). Pembatalan korutin dilempar, bukan `Err`.
 *
 * Perbedaan sadar dari legacy: tidak ada cek `isNativeApp()` (selalu Android); hash persisted-query dari
 * [ApiEndpoints] (D9-4), kosong = jalur partner dilewati TANPA dicatat sebagai kegagalan; pesan galat = kode.
 */
class SpotifyDirectApi(
    private val http: ApiHttp,
    private val clock: Clock,
    private val endpoints: ApiEndpoints = ApiEndpoints(),
) {
    private val tokenLock = Mutex()
    private var cachedToken: SpotifyAccessToken? = null

    /** Buang token tersimpan (mis. setelah 401/403). */
    suspend fun invalidateAccessToken() = tokenLock.withLock { cachedToken = null }

    private fun nowSeconds(): Double = clock.nowMs() / 1000.0

    private fun usable(
        token: SpotifyAccessToken?,
        nowS: Double,
    ): Boolean = token != null && (token.expiresAtS == null || token.expiresAtS - nowS > TOKEN_MIN_REMAINING_S)

    /* ------------------------------------- jaringan dasar ------------------------------------- */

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
            // Token ditolak: jangan dipakai lagi pada percobaan berikutnya.
            if (httpStatusOf(result.error) == 401 || httpStatusOf(result.error) == 403) invalidateAccessToken()
            return result
        }
        return parseJson((result as Outcome.Ok).value)
    }

    /* ---------------------------------------- token ---------------------------------------- */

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
        // Semua sumber BERSAMAAN; yang pertama memberi token valid dipakai (legacy: Promise balapan).
        val token =
            firstValid(sources) { usable(it, nowS) }
                ?: return Outcome.Err(MvError.BadResponse(SpotifyDirectError.NO_TOKEN))
        val expiresAt = token.expiresAtS ?: (floor(nowS).toLong() + TOKEN_ASSUMED_LIFETIME_S)
        val stored = SpotifyAccessToken(token.token, expiresAt)
        tokenLock.withLock { cachedToken = stored }
        return Outcome.Ok(token.token)
    }

    /* ------------------------------------- API resmi ------------------------------------- */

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

    /* ------------------------------------- API partner ------------------------------------- */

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

    /** Kontrak `queryPlaylist` lawas (50 lagu per halaman); dipakai bila `fetchPlaylist` tidak memberi hasil. */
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

    /* ------------------------------------- titik masuk ------------------------------------- */

    /**
     * `importSpotifyPlaylist` legacy. Urutan: token -> partner (`fetchPlaylist`, lalu `queryPlaylist` bila kosong) ->
     * API resmi (dilewati bila partner sudah lengkap; yang lebih banyak dipakai) -> info via API bila judul kosong ->
     * embed sebagai cadangan lagu/judul. Gagal total: `BadResponse(NOT_FOUND)` bila SEMUA jalur 400/403/404, selain
     * itu `BadResponse(FAILED)`.
     */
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

    /** `importSpotifyTrack` legacy: API resmi `/v1/tracks/{id}`, lalu halaman embed lagu. */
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

    /**
     * `searchSpotifyTrack` legacy: hasil teratas dari 5 hasil. Kata kunci kosong = `EMPTY_QUERY`; pencarian sukses
     * tetapi tak ada lagu terbaca = `NO_RESULTS` (keduanya tidak layak diulang); respons tak dikenal atau galat =
     * `NOT_FOUND` bila semuanya 400/403/404, selain itu `FAILED`.
     */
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

    /** `searchSpotifyTracks` legacy: banyak lagu mirip ([limit] dijepit 1..10). Kata kunci kosong = daftar kosong. */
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
