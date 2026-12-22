package id.my.aurely.shared.sync.remote

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.data.remote.ApiHttp
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.sync.RemoteLibraryProvider
import id.my.aurely.shared.sync.RemotePlaylistRef
import id.my.aurely.shared.sync.RemoteTrack
import id.my.aurely.shared.sync.SpotifyTokenSource
import id.my.aurely.shared.sync.SyncProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.random.Random

private const val PARTNER_URL = "https://api-partner.spotify.com/pathfinder/v2/query"
private const val CLIENT_TOKEN_URL = "https://clienttoken.spotify.com/v1/clienttoken"
private const val PLAYER_URL = "https://open.spotify.com/"
private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
private const val GET_TIMEOUT_MS = 20_000L
private const val POST_TIMEOUT_MS = 30_000L
private const val LIBRARY_PAGE = 50
private const val LIBRARY_CACHE_MS = 60_000L
private const val ALBUM_PAGE = 300
private const val TRACK_PAGE = 100
private const val DISCOGRAPHY_PAGE = 50
private const val MAX_PAGES = 100
private const val ADD_CHUNK = 50
private const val CLIENT_TOKEN_SKEW_MS = 60_000L
private const val CLIENT_TOKEN_RETRY_MS = 60_000L

internal const val WEB_PLAYER_CLIENT_ID = "d8a5ed958d274c2e8ee717e6a4b0971d"
internal const val LIKED_ID = "liked"
private const val LIKED_COVER = "https://misc.scdn.co/liked-songs/liked-songs-640.png"

internal enum class PartnerOp(
    val operation: String,
    val known: List<String>,
) {
    LIBRARY(
        "libraryV3",
        listOf("390c78e5b951029bad359785e69b07b536a509c581cbcd0aded5e5067f187455", "973e511ca44261fda7eebac8b653155e7caee3675abb4fb110cc1b8c78b091c3"),
    ),
    PLAYLIST(
        "fetchPlaylist",
        listOf("21ea11a6ac75a5f3e01fd365d29c18e0a4a8b7dc09f89bbb5d73910190c6acaf", "346811f856fb0b7e4f6c59f8ebea78dd081c6e2fb01b77c954b26259d5fc6763"),
    ),
    LIKED("fetchLibraryTracks", listOf("087278b20b743578a6262c2b0b4bcd20d879c503cc359a2285baf083ef944240")),
    PROFILE("profileAttributes", listOf("08ffb4730af3746e04a8301396f20875dbbce10c75243803091a9274eacc8ac0")),

    SEARCH("searchDesktop", emptyList()),

    ADD_TO_PLAYLIST("addToPlaylist", emptyList()),

    ALBUM("getAlbum", emptyList()),

    ARTIST("queryArtistOverview", emptyList()),

    ARTIST_DISCOGRAPHY("queryArtistDiscographyAll", emptyList()),

    SHOW_EPISODES("queryPodcastEpisodes", emptyList()),

    CANVAS("canvas", listOf("575138ab27cd5c1b3e54da54d0a7cc8d85485402de26340c2145f0f6bb5e7a9f")),
}

data class SpotifyProfileInfo(
    val name: String,
    val avatarUrl: String?,
)

fun interface SpotifyProfileSource {
    suspend fun profile(): SpotifyProfileInfo?
}

internal class SpotifyPartnerHashes(
    private val http: ApiHttp,
) {
    private val lock = Mutex()
    private val live = HashMap<String, String>()

    suspend fun candidates(op: PartnerOp): List<String> = lock.withLock { (listOfNotNull(live[op.operation]) + op.known).distinct() }

    suspend fun refresh(): Boolean {
        val html =
            (http.getText(PLAYER_URL, GET_TIMEOUT_MS, mapOf("User-Agent" to DESKTOP_UA, "Accept" to "text/html")) as? Outcome.Ok)?.value
                ?: return false
        val scripts =
            SCRIPT_URL
                .findAll(html)
                .map { it.value }
                .distinct()
                .sortedBy { if (it.substringAfterLast('/').startsWith("web-player.")) 0 else 1 }
                .toList()
        val wanted = PartnerOp.entries.map { it.operation }.toSet()
        val found = HashMap<String, String>()
        for (url in scripts) {
            val js = (http.getText(url, GET_TIMEOUT_MS, mapOf("User-Agent" to DESKTOP_UA)) as? Outcome.Ok)?.value ?: continue
            for (m in DECLARATION.findAll(js)) {
                val name = m.groupValues[1]
                if (name in wanted) found.putIfAbsent(name, m.groupValues[2])
            }
            if (found.keys.containsAll(wanted)) break
        }
        if (found.isEmpty()) return false
        lock.withLock { live.putAll(found) }
        return true
    }

    private companion object {
        val SCRIPT_URL = Regex("""https://open\.spotifycdn\.com/cdn/build/web-player/[A-Za-z0-9._~-]+\.js""")
        val DECLARATION = Regex("""["'](\w+)["']\s*,\s*["'](?:query|mutation)["']\s*,\s*["']([0-9a-f]{64})["']""")
    }
}

class SpotifyPartnerLibraryProvider(
    private val http: ApiHttp,
    private val tokens: SpotifyTokenSource,
    private val clock: Clock,
    private val rest: RemoteLibraryProvider? = null,
) : RemoteLibraryProvider,
    SpotifyProfileSource {
    override val provider = SyncProvider.Spotify

    override var lastErrorDetail: String? = null
        private set

    private val hashes = SpotifyPartnerHashes(http)
    private val clientLock = Mutex()
    private var cachedClientToken: String? = null
    private var clientTokenFor: String? = null
    private var clientTokenExpiresAt = 0L
    private var clientTokenTriedAt = 0L
    private val deviceId: String by lazy { newDeviceId() }

    private fun fail(detail: String): AppResult<Nothing> {
        lastErrorDetail = detail
        return Outcome.Err(MvError.BadResponse(detail))
    }

    @OptIn(ExperimentalEncodingApi::class)
    private suspend fun clientToken(
        clientId: String,
        force: Boolean,
    ): String? =
        clientLock.withLock {
            val now = clock.nowMs()
            val cached = cachedClientToken
            if (!force && cached != null && clientTokenFor == clientId && now < clientTokenExpiresAt - CLIENT_TOKEN_SKEW_MS) return@withLock cached
            if (!force && cached == null && now - clientTokenTriedAt < CLIENT_TOKEN_RETRY_MS && clientTokenTriedAt != 0L) return@withLock null
            clientTokenTriedAt = now
            val html =
                (http.getText(PLAYER_URL, GET_TIMEOUT_MS, mapOf("User-Agent" to DESKTOP_UA, "Accept" to "text/html")) as? Outcome.Ok)?.value
                    ?: return@withLock null
            val version =
                CONFIG_BLOCK
                    .find(html)
                    ?.groupValues
                    ?.get(1)
                    ?.trim()
                    ?.let { runCatching { Base64.decode(it).decodeToString() }.getOrNull() }
                    ?.let { CLIENT_VERSION.find(it)?.groupValues?.get(1) }
                    ?: return@withLock null
            val body =
                buildJsonObject {
                    putJsonObject("client_data") {
                        put("client_version", version)
                        put("client_id", clientId)
                        putJsonObject("js_sdk_data") {
                            put("device_brand", "unknown")
                            put("device_model", "unknown")
                            put("os", "android")
                            put("os_version", "14")
                            put("device_id", deviceId)
                            put("device_type", "smartphone")
                        }
                    }
                }.toString()
            val text =
                (
                    http.postJson(
                        CLIENT_TOKEN_URL,
                        body,
                        POST_TIMEOUT_MS,
                        mapOf("Accept" to "application/json", "User-Agent" to DESKTOP_UA),
                    ) as? Outcome.Ok
                )?.value ?: return@withLock null
            val json = parseJsonOrNull(text) ?: return@withLock null
            if (json.at("response_type").str() != "RESPONSE_GRANTED_TOKEN_RESPONSE") return@withLock null
            val token = json.at("granted_token", "token").str()?.takeIf { it.isNotBlank() } ?: return@withLock null
            val ttlS = json.at("granted_token", "expires_after_seconds").let { (it as? JsonPrimitive)?.content?.toLongOrNull() } ?: 3_600L
            cachedClientToken = token
            clientTokenFor = clientId
            clientTokenExpiresAt = now + ttlS * 1_000L
            token
        }

    private fun body(
        op: PartnerOp,
        hash: String,
        variables: JsonObject,
    ): String =
        buildJsonObject {
            put("variables", variables)
            put("operationName", op.operation)
            putJsonObject("extensions") {
                putJsonObject("persistedQuery") {
                    put("version", 1)
                    put("sha256Hash", hash)
                }
            }
        }.toString()

    private suspend fun query(
        op: PartnerOp,
        variables: JsonObject,
    ): AppResult<JsonObject> {
        val access =
            when (val t = tokens.accessToken()) {
                is Outcome.Ok -> t.value
                is Outcome.Err -> return t
            }
        val first = queryWith(op, variables, access)
        if (first !is Outcome.Err || (first.error as? MvError.BadResponse)?.detail != "http_401") return first
        tokens.rejected(access)
        val fresh =
            when (val t = tokens.accessToken()) {
                is Outcome.Ok -> t.value
                is Outcome.Err -> return t
            }
        return if (fresh == access) first else queryWith(op, variables, fresh)
    }

    private suspend fun queryWith(
        op: PartnerOp,
        variables: JsonObject,
        access: String,
    ): AppResult<JsonObject> {
        val clientId = tokens.clientId() ?: WEB_PLAYER_CLIENT_ID
        var refreshed = false
        var forceClient = false
        while (true) {
            val client = clientToken(clientId, forceClient)
            forceClient = false
            var stale = false
            var sawForbidden = false
            val candidates = hashes.candidates(op)
            if (candidates.isEmpty()) {
                stale = true
                lastErrorDetail = "hash_unavailable"
            }
            for (hash in candidates) {
                val headers =
                    buildMap {
                        put("Authorization", "Bearer $access")
                        put("Accept", "application/json")
                        put("app-platform", "WebPlayer")
                        put("Origin", "https://open.spotify.com")
                        put("Referer", PLAYER_URL)
                        put("User-Agent", DESKTOP_UA)
                        if (client != null) put("Client-Token", client)
                    }
                when (val r = http.postJson(PARTNER_URL, body(op, hash, variables), POST_TIMEOUT_MS, headers)) {
                    is Outcome.Err -> {
                        val e = r.error
                        val detail = (e as? MvError.BadResponse)?.detail.orEmpty()
                        lastErrorDetail = detail.ifEmpty { if (e is MvError.Network) "network" else "error" }
                        when (detail) {
                            "http_401" -> return r
                            "http_403" -> sawForbidden = true
                            "http_400", "http_404" -> stale = true
                            else -> return r
                        }
                    }
                    is Outcome.Ok -> {
                        val json = parseJsonOrNull(r.value) as? JsonObject ?: return fail("not_json")
                        val errors = json.at("errors").arr().orEmpty().mapNotNull { it.at("message").str() }
                        val data = json.at("data") as? JsonObject
                        if (data != null && errors.isEmpty()) return Outcome.Ok(data)
                        if (errors.any { it.contains("PersistedQueryNotFound") }) {
                            stale = true
                            lastErrorDetail = "gql_stale_hash"
                        } else if (data != null) {
                            return Outcome.Ok(data)
                        } else {
                            return fail("gql_error")
                        }
                    }
                }
            }
            when {
                stale && !refreshed -> {
                    refreshed = true
                    if (!hashes.refresh()) return fail(lastErrorDetail ?: "hash_unavailable")
                }
                sawForbidden && !forceClient && client != null && !refreshed -> {
                    refreshed = true
                    forceClient = true
                }
                sawForbidden -> return Outcome.Err(MvError.BadResponse("http_403"))
                else -> return fail(lastErrorDetail ?: "hash_unavailable")
            }
        }
    }

    suspend fun trackCanvasUrl(trackId: String): AppResult<String?> {
        if (!SPOTIFY_TRACK_ID.matches(trackId)) return fail("bad_track_id")
        val vars = buildJsonObject { put("trackUri", "spotify:track:$trackId") }
        return when (val r = query(PartnerOp.CANVAS, vars)) {
            is Outcome.Ok -> Outcome.Ok(parseCanvasAnswer(r.value))
            is Outcome.Err -> r
        }
    }

    private suspend fun <T> viaPartnerOrRest(
        partner: suspend () -> AppResult<T>,
        fallback: suspend (RemoteLibraryProvider) -> AppResult<T>,
    ): AppResult<T> {
        val first = partner()
        if (first !is Outcome.Err || rest == null || first.error == MvError.Cancelled || first.error == MvError.PermissionDenied) return first
        if ((first.error as? MvError.BadResponse)?.detail == "http_401") return first
        val second = fallback(rest)
        return if (second is Outcome.Ok) second else first
    }

    override suspend fun listPlaylists(): AppResult<List<RemotePlaylistRef>> = viaPartnerOrRest({ partnerPlaylists() }) { it.listPlaylists() }

    private suspend fun partnerPlaylists(): AppResult<List<RemotePlaylistRef>> {
        val out = ArrayList<RemotePlaylistRef>()
        out.add(RemotePlaylistRef(LIKED_ID, "Liked Songs", null, LIKED_COVER))
        var offset = 0
        var pages = 0
        while (pages++ < MAX_PAGES) {
            val vars =
                buildJsonObject {
                    put("filters", buildJsonArray { add(JsonPrimitive("Playlists")) })
                    put("order", JsonNull)
                    put("textFilter", "")
                    put(
                        "features",
                        buildJsonArray { for (f in listOf("PRERELEASES", "EVENTS", "LIKED_SONGS", "YOUR_EPISODES_V2")) add(JsonPrimitive(f)) },
                    )
                    put("limit", LIBRARY_PAGE)
                    put("offset", offset)
                    put("flatten", true)
                    put("expandedFolders", JsonArray(emptyList()))
                    put("folderUri", JsonNull)
                    put("includeFoldersWhenFlattening", false)
                }
            val data =
                when (val r = query(PartnerOp.LIBRARY, vars)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return r
                }
            val lib = data.at("me", "libraryV3")
            val items = lib.at("items").arr()
            if (items == null) {
                if (pages == 1) return fail("library_shape")
                break
            }
            for (entry in items) parsePlaylistEntry(entry.at("item"))?.let(out::add)
            val total = lib.at("totalCount").int() ?: 0
            offset += LIBRARY_PAGE
            if (items.isEmpty() || offset >= total) break
        }
        return Outcome.Ok(out.distinctBy { it.id })
    }

    override val supportsAlbums: Boolean = true
    override val supportsArtists: Boolean = true
    override val supportsPodcasts: Boolean = true

    private var libraryCache: Pair<Long, List<JsonElement>>? = null

    private suspend fun libraryItems(): AppResult<List<JsonElement>> {
        libraryCache?.let { (at, items) -> if (clock.nowMs() - at < LIBRARY_CACHE_MS) return Outcome.Ok(items) }
        val out = ArrayList<JsonElement>()
        var offset = 0
        var pages = 0
        while (pages++ < MAX_PAGES) {
            val vars =
                buildJsonObject {
                    put("filters", JsonArray(emptyList()))
                    put("order", JsonNull)
                    put("textFilter", "")
                    put(
                        "features",
                        buildJsonArray { for (f in listOf("PRERELEASES", "EVENTS", "LIKED_SONGS", "YOUR_EPISODES_V2")) add(JsonPrimitive(f)) },
                    )
                    put("limit", LIBRARY_PAGE)
                    put("offset", offset)
                    put("flatten", true)
                    put("expandedFolders", JsonArray(emptyList()))
                    put("folderUri", JsonNull)
                    put("includeFoldersWhenFlattening", false)
                }
            val data =
                when (val r = query(PartnerOp.LIBRARY, vars)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return r
                }
            val lib = data.at("me", "libraryV3")
            val items = lib.at("items").arr()
            if (items == null) {
                if (pages == 1) return fail("library_shape")
                break
            }
            for (entry in items) entry.at("item")?.let(out::add)
            val total = lib.at("totalCount").int() ?: 0
            offset += LIBRARY_PAGE
            if (items.isEmpty() || offset >= total) break
        }
        libraryCache = clock.nowMs() to out
        return Outcome.Ok(out)
    }

    private suspend fun libraryRefs(
        kind: SpotifyKind,
        coverPath: List<Any>,
    ): AppResult<List<RemotePlaylistRef>> =
        when (val r = libraryItems()) {
            is Outcome.Err -> r
            is Outcome.Ok ->
                Outcome.Ok(
                    r.value
                        .mapNotNull { entry -> parseKindEntry(entry, kind, coverPath) }
                        .distinctBy { it.id },
                )
        }

    override suspend fun listAlbums(): AppResult<List<RemotePlaylistRef>> =
        viaPartnerOrRest({ libraryRefs(SpotifyKind.Album, listOf("coverArt", "sources")) }) { it.listAlbums() }

    override suspend fun listArtists(): AppResult<List<RemotePlaylistRef>> =
        viaPartnerOrRest({ libraryRefs(SpotifyKind.Artist, listOf("visuals", "avatarImage", "sources")) }) { it.listArtists() }

    override suspend fun listPodcasts(): AppResult<List<RemotePlaylistRef>> =
        viaPartnerOrRest({ libraryRefs(SpotifyKind.Show, listOf("coverArt", "sources")) }) { it.listPodcasts() }

    override suspend fun playlistTracks(playlistId: String): AppResult<List<RemoteTrack>> {
        if (playlistId == LIKED_ID) return likedTracks()
        val kind = spotifyKindOf(playlistId) ?: return viaPartnerOrRest({ playlistItems(playlistId) }) { it.playlistTracks(playlistId) }
        val raw = spotifyRawId(playlistId)
        return viaPartnerOrRest(
            {
                when (kind) {
                    SpotifyKind.Album -> albumItems(raw)
                    SpotifyKind.Artist -> artistSongs(raw)
                    SpotifyKind.Show -> showItems(raw)
                }
            },
        ) { it.playlistTracks(playlistId) }
    }

    private suspend fun albumItems(id: String): AppResult<List<RemoteTrack>> {
        val out = ArrayList<RemoteTrack>()
        var offset = 0
        var pages = 0
        while (pages++ < MAX_PAGES) {
            val vars =
                buildJsonObject {
                    put("uri", "spotify:album:$id")
                    put("locale", "")
                    put("offset", offset)
                    put("limit", ALBUM_PAGE)
                }
            val data =
                when (val r = query(PartnerOp.ALBUM, vars)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return r
                }
            val album = data.at("albumUnion")
            val typename = album.at("__typename").str()
            if (typename == "NotFound" || typename == "GenericError") return fail("http_404")
            val items = album.at("tracksV2", "items").arr() ?: return fail("album_shape")
            val name = album.at("name").str().orEmpty()
            val cover = tidyCoverUrl(pickImage(album.at("coverArt", "sources").arr()))
            for (entry in items) {
                val node = entry.at("track")
                val rt = parseTrackNode(node, node.at("uri").str()) ?: continue
                out.add(rt.copy(track = rt.track.copy(album = rt.track.album.ifEmpty { name }, coverUrl = rt.track.coverUrl ?: cover)))
            }
            val total = album.at("tracksV2", "totalCount").int() ?: 0
            offset += items.size
            if (items.isEmpty() || offset >= total) break
        }
        return Outcome.Ok(out)
    }

    private suspend fun artistSongs(id: String): AppResult<List<RemoteTrack>> {
        val vars =
            buildJsonObject {
                put("uri", "spotify:artist:$id")
                put("locale", "")
                put("includePrerelease", true)
            }
        val data =
            when (val r = query(PartnerOp.ARTIST, vars)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val artist = data.at("artistUnion")
        if (artist.at("__typename").str() == "NotFound") return fail("http_404")
        val items = artist.at("discography", "topTracks", "items").arr() ?: return fail("artist_shape")
        val top = items.mapNotNull { entry -> entry.at("track").let { parseTrackNode(it, it.at("uri").str()) } }
        val artistName = artist.at("profile", "name").str().orEmpty()

        val releaseIds =
            (fullDiscographyIds(id) ?: emptyList())
                .ifEmpty { discographyReleaseIds(artist.at("discography")) }
                .distinct()
                .take(MAX_ARTIST_RELEASES)
        if (releaseIds.isEmpty()) return Outcome.Ok(top)

        val groups = ArrayList<List<RemoteTrack>>()
        var failures = 0
        for (releaseId in releaseIds) {
            when (val r = albumItems(releaseId)) {
                is Outcome.Ok -> {
                    failures = 0
                    groups.add(r.value)
                }
                is Outcome.Err -> {
                    if (r.error == MvError.Cancelled) return r
                    if (++failures >= MAX_RELEASE_FAILURES) break
                }
            }
        }
        val merged = mergeArtistSongs(top, groups, artistName)
        return Outcome.Ok(merged.ifEmpty { top })
    }

    private suspend fun fullDiscographyIds(id: String): List<String>? {
        val out = ArrayList<String>()
        var offset = 0
        var pages = 0
        while (pages++ < MAX_PAGES && out.size < MAX_ARTIST_RELEASES) {
            val vars =
                buildJsonObject {
                    put("uri", "spotify:artist:$id")
                    put("offset", offset)
                    put("limit", DISCOGRAPHY_PAGE)
                }
            val data = (query(PartnerOp.ARTIST_DISCOGRAPHY, vars) as? Outcome.Ok)?.value ?: return out.ifEmpty { null }
            val disco = data.at("artistUnion", "discography") ?: return out.ifEmpty { null }
            val groups = disco.at("all", "items").arr() ?: return out.ifEmpty { null }
            out.addAll(releaseIdsOf(groups))
            val total = disco.at("all", "totalCount").int() ?: 0
            offset += groups.size
            if (groups.isEmpty() || offset >= total) break
        }
        return out
    }

    private fun discographyReleaseIds(discography: JsonElement?): List<String> {
        if (discography == null) return emptyList()
        val grouped = listOf("albums", "singles", "compilations").flatMap { key -> releaseIdsOf(discography.at(key, "items").arr().orEmpty()) }
        if (grouped.isNotEmpty()) return grouped
        return discography
            .at("popularReleasesAlbums", "items")
            .arr()
            .orEmpty()
            .mapNotNull { albumIdOf(it) }
    }

    private fun releaseIdsOf(groups: List<JsonElement>): List<String> =
        groups.flatMap { group ->
            val inner = group.at("releases", "items").arr()
            if (inner != null) inner.mapNotNull { albumIdOf(it) } else listOfNotNull(albumIdOf(group))
        }

    private fun albumIdOf(node: JsonElement): String? {
        val uri = node.at("uri").str()
        if (uri != null) return uri.takeIf { it.startsWith("spotify:album:") }?.substringAfterLast(':')?.takeIf { it.isNotEmpty() }
        return node.at("id").str()?.takeIf { it.isNotEmpty() }
    }

    private suspend fun showItems(id: String): AppResult<List<RemoteTrack>> {
        val out = ArrayList<RemoteTrack>()
        var offset = 0
        var pages = 0
        while (pages++ < MAX_PAGES) {
            val vars =
                buildJsonObject {
                    put("uri", "spotify:show:$id")
                    put("offset", offset)
                    put("limit", TRACK_PAGE)
                }
            val data =
                when (val r = query(PartnerOp.SHOW_EPISODES, vars)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return r
                }
            val show = data.at("podcastUnionV2")
            if (show.at("__typename").str() == "NotFound") return fail("http_404")
            val items = show.at("episodesV2", "items").arr() ?: return fail("show_shape")
            val showName = show.at("name").str().orEmpty()
            val showCover = tidyCoverUrl(pickImage(show.at("coverArt", "sources").arr()))
            for (entry in items) {
                val node = entry.at("entity", "data") ?: entry.at("data") ?: entry
                val uri = node.at("uri").str() ?: entry.at("entity", "_uri").str() ?: entry.at("uri").str()
                parseEpisodeNode(node, uri, showName, showCover)?.let(out::add)
            }
            val total = show.at("episodesV2", "totalCount").int() ?: 0
            offset += items.size
            if (items.isEmpty() || offset >= total) break
        }
        return Outcome.Ok(out)
    }

    private suspend fun playlistItems(id: String): AppResult<List<RemoteTrack>> {
        val out = ArrayList<RemoteTrack>()
        var offset = 0
        var pages = 0
        while (pages++ < MAX_PAGES) {
            val vars =
                buildJsonObject {
                    put("uri", "spotify:playlist:$id")
                    put("offset", offset)
                    put("limit", TRACK_PAGE)
                    put("enableWatchFeedEntrypoint", false)
                }
            val data =
                when (val r = query(PartnerOp.PLAYLIST, vars)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return r
                }
            val pl = data.at("playlistV2")
            val typename = pl.at("__typename").str()
            if (typename == "NotFound" || typename == "GenericError") return fail("http_404")
            val items = pl.at("content", "items").arr() ?: return fail("playlist_shape")
            for (entry in items) {
                val node = entry.at("itemV2", "data")
                val uri = node.at("uri").str() ?: entry.at("itemV2", "_uri").str()
                parseTrackNode(node, uri)?.let(out::add)
            }
            val total = pl.at("content", "totalCount").int() ?: 0
            offset += items.size
            if (items.isEmpty() || offset >= total) break
        }
        return Outcome.Ok(out)
    }

    private suspend fun likedTracks(): AppResult<List<RemoteTrack>> {
        val out = ArrayList<RemoteTrack>()
        var offset = 0
        var pages = 0
        while (pages++ < MAX_PAGES) {
            val vars =
                buildJsonObject {
                    put("limit", TRACK_PAGE)
                    put("offset", offset)
                }
            val data =
                when (val r = query(PartnerOp.LIKED, vars)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return r
                }
            val tracks = data.at("me", "library", "tracks")
            val items = tracks.at("items").arr() ?: return fail("liked_shape")
            for (entry in items) {
                val t = entry.at("track")
                parseTrackNode(t.at("data"), t.at("_uri").str())?.let(out::add)
            }
            val total = tracks.at("totalCount").int() ?: 0
            offset += items.size
            if (items.isEmpty() || offset >= total) break
        }
        return Outcome.Ok(out)
    }

    override suspend fun profile(): SpotifyProfileInfo? {
        val data = (query(PartnerOp.PROFILE, JsonObject(emptyMap())) as? Outcome.Ok)?.value ?: return null
        val me = data.at("me", "profile") ?: return null
        val name = me.at("name").str()?.trim()?.takeIf { it.isNotEmpty() } ?: me.at("username").str()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return SpotifyProfileInfo(name, pickImage(me.at("avatar", "sources").arr()))
    }

    override suspend fun createPlaylist(name: String): AppResult<RemotePlaylistRef> = rest?.createPlaylist(name) ?: Outcome.Err(MvError.Unsupported)

    override suspend fun addTracks(
        playlistId: String,
        providerIds: List<String>,
    ): AppResult<Unit> =
        viaPartnerOrRest({ partnerAdd(playlistId, providerIds) }) { it.addTracks(playlistId, providerIds) }

    override suspend fun searchCandidates(track: Track): AppResult<List<RemoteTrack>> =
        viaPartnerOrRest({ partnerSearch(track) }) { it.searchCandidates(track) }

    private suspend fun partnerSearch(track: Track): AppResult<List<RemoteTrack>> {
        val term = "${track.title} ${track.artistText.substringBefore(',')}".trim()
        val vars =
            buildJsonObject {
                put("searchTerm", term)
                put("offset", 0)
                put("limit", 10)
                put("numberOfTopResults", 5)
                put("includeAudiobooks", false)
                put("includeArtistHasConcertsField", false)
                put("includePreReleases", false)
                put("includeLocalConcertsField", false)
                put("includeAuthors", false)
            }
        val data =
            when (val r = query(PartnerOp.SEARCH, vars)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val items = data.at("searchV2", "tracksV2", "items").arr() ?: return fail("search_shape")
        return Outcome.Ok(
            items.mapNotNull { entry ->
                val node = entry.at("item", "data") ?: entry.at("data")
                parseTrackNode(node, node.at("uri").str() ?: entry.at("item", "_uri").str())
            },
        )
    }

    private suspend fun partnerAdd(
        playlistId: String,
        providerIds: List<String>,
    ): AppResult<Unit> {
        for (chunk in providerIds.chunked(ADD_CHUNK)) {
            val vars =
                buildJsonObject {
                    put("playlistUri", "spotify:playlist:$playlistId")
                    put("uris", buildJsonArray { for (id in chunk) add(JsonPrimitive("spotify:track:$id")) })
                    putJsonObject("newPosition") {
                        put("moveType", "BOTTOM_OF_PLAYLIST")
                        put("fromUid", JsonNull)
                    }
                }
            val data =
                when (val r = query(PartnerOp.ADD_TO_PLAYLIST, vars)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return r
                }
            val typename = data.firstValue("addItemsToPlaylist").at("__typename").str().orEmpty()
            if (typename.contains("Error") || typename.contains("Forbidden") || typename.contains("NotFound")) return fail("add_rejected")
        }
        return Outcome.Ok(Unit)
    }

    private fun parsePlaylistEntry(entry: JsonElement?): RemotePlaylistRef? {
        if (entry == null) return null
        val data = entry.at("data")
        val typename = data.at("__typename").str() ?: entry.at("__typename").str().orEmpty()
        if (!typename.contains("Playlist")) return null
        val uri = entry.at("_uri").str() ?: data.at("uri").str() ?: return null
        if (!uri.startsWith("spotify:playlist:")) return null
        val id = uri.substringAfterLast(':')
        val name = data.at("name").str()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val cover = pickImage(data.at("images", "items", 0, "sources").arr())
        return RemotePlaylistRef(id, name, null, tidyCoverUrl(cover))
    }

    private fun parseKindEntry(
        entry: JsonElement,
        kind: SpotifyKind,
        coverPath: List<Any>,
    ): RemotePlaylistRef? {
        val data = entry.at("data")
        val uri = entry.at("_uri").str() ?: data.at("uri").str() ?: return null
        val uriPrefix = "spotify:${kind.prefix.removeSuffix(":")}:"
        if (!uri.startsWith(uriPrefix)) return null
        val raw = uri.substringAfterLast(':').takeIf { it.isNotEmpty() } ?: return null
        val name = data.at("name").str()?.trim()?.takeIf { it.isNotEmpty() } ?: data.at("profile", "name").str()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val sources = data.at(*coverPath.toTypedArray()).arr() ?: data.at("images", "items", 0, "sources").arr()
        return RemotePlaylistRef(kind.prefix + raw, name, null, tidyCoverUrl(pickImage(sources)))
    }

    private fun parseEpisodeNode(
        node: JsonElement?,
        uri: String?,
        showName: String,
        showCover: String?,
    ): RemoteTrack? {
        if (node == null || uri == null || !uri.startsWith("spotify:episode:")) return null
        val title = node.at("name").str()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val id = uri.substringAfterLast(':').takeIf { it.isNotEmpty() } ?: return null
        val ms = ((node.at("duration", "totalMilliseconds") ?: node.at("trackDuration", "totalMilliseconds")) as? JsonPrimitive)?.content?.toLongOrNull()
        return RemoteTrack(
            providerId = id,
            track =
                Track(
                    id = TrackId("spotify-ep-$id"),
                    title = title,
                    artistText = showName,
                    album = showName,
                    durationSeconds = ms?.let { (it / 1000).toInt() },
                    coverUrl = tidyCoverUrl(pickImage(node.at("coverArt", "sources").arr())) ?: showCover,
                    externalUrl = "https://open.spotify.com/episode/$id",
                    isrc = null,
                ),
        )
    }

    private fun parseTrackNode(
        node: JsonElement?,
        uri: String?,
    ): RemoteTrack? {
        if (node == null || uri == null) return null
        if (uri.startsWith("spotify:local:") || uri.startsWith("spotify:episode:")) return null
        if (node.at("__typename").str() in NOT_A_SONG) return null
        val title = node.at("name").str()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val id = uri.substringAfterLast(':').takeIf { it.isNotEmpty() } ?: return null
        val artists = node.at("artists", "items").arr().orEmpty().mapNotNull { it.at("profile", "name").str()?.trim()?.takeIf(String::isNotEmpty) }
        val album = node.at("albumOfTrack")
        return RemoteTrack(
            providerId = id,
            track =
                Track(
                    id = TrackId("spotify-$id"),
                    title = title,
                    artistText = artists.joinToString(", "),
                    album = album.at("name").str().orEmpty(),
                    durationSeconds = ((node.at("trackDuration", "totalMilliseconds") ?: node.at("duration", "totalMilliseconds")) as? JsonPrimitive)?.content?.toLongOrNull()?.let { (it / 1000).toInt() },
                    coverUrl = tidyCoverUrl(pickImage(album.at("coverArt", "sources").arr())),
                    externalUrl = "https://open.spotify.com/track/$id",
                    isrc = null,
                ),
        )
    }

    private fun pickImage(sources: JsonArray?): String? {
        val list = sources.orEmpty().mapNotNull { s -> s.at("url").str()?.takeIf { it.isNotBlank() }?.let { it to (s.at("width").int() ?: 0) } }
        if (list.isEmpty()) return null
        val ok = list.filter { it.second in 1..640 }
        return (ok.maxByOrNull { it.second } ?: list.minByOrNull { it.second })?.first
    }

    private fun newDeviceId(): String {
        val h = Random.nextBytes(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        return "${h.substring(0, 8)}-${h.substring(8, 12)}-${h.substring(12, 16)}-${h.substring(16, 20)}-${h.substring(20)}"
    }

    private companion object {
        val NOT_A_SONG = setOf("Chapter", "RestrictedContent", "Episode", "NotFound", "LocalTrack", "Audiobook")
        val CONFIG_BLOCK = Regex("""<script id="appServerConfig" type="text/plain">([^<]+)</script>""")
        val CLIENT_VERSION = Regex(""""clientVersion"\s*:\s*"([^"]+)"""")
    }
}
