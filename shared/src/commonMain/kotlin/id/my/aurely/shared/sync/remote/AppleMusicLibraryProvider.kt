package id.my.aurely.shared.sync.remote

import id.my.aurely.shared.animatedcover.AppleTokenProvider
import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.text.encodeUriComponent
import id.my.aurely.shared.data.remote.ApiHttp
import id.my.aurely.shared.data.remote.AppleMusicLinkApi
import id.my.aurely.shared.data.remote.httpStatusOf
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.sync.AccountSessionStore
import id.my.aurely.shared.sync.RemoteLibraryProvider
import id.my.aurely.shared.sync.RemotePlaylistRef
import id.my.aurely.shared.sync.RemoteTrack
import id.my.aurely.shared.sync.SyncProvider
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private const val API = "https://amp-api.music.apple.com"
private const val ORIGIN = "https://music.apple.com"
private const val TIMEOUT_MS = 15_000L
private const val PAGE_SIZE = 100

private const val MAX_PAGES = 30

private const val ADD_CHUNK = 50

private const val ARTIST_TOP_SONGS = 200
private const val SEARCH_CANDIDATES = 8
private const val LIBRARY_SONG_PREFIX = "i."
private const val LIBRARY_ALBUM_PREFIX = "l."
private const val LIBRARY_ARTIST_PREFIX = "r."

class AppleMusicLibraryProvider(
    private val http: ApiHttp,
    private val sessions: AccountSessionStore,
    private val tokens: AppleTokenProvider,
    private val defaultStorefront: String = "us",
) : RemoteLibraryProvider,
    SpotifyProfileSource {
    override val provider = SyncProvider.AppleMusic

    override val supportsAlbums: Boolean = true
    override val supportsArtists: Boolean = true

    override var lastErrorDetail: String? = null
        private set

    private var droppedRows: Int = 0
    override val lastDroppedRows: Int get() = droppedRows

    private var storefrontCache: String? = null

    private suspend fun userToken(): String? = AppleMusicAuth.userToken(sessions.cookie(SyncProvider.AppleMusic))

    private suspend fun request(
        path: String,
        body: String? = null,
    ): AppResult<JsonElement?> {
        val user = userToken() ?: return noted(Outcome.Err(MvError.PermissionDenied))
        var last: AppResult<JsonElement?> = Outcome.Err(MvError.BadResponse("apple_token"))
        for (attempt in 0..1) {
            val dev = tokens.token(forceRefresh = attempt == 1) ?: return noted(Outcome.Err(MvError.BadResponse("apple_token")))
            val headers =
                mapOf(
                    "Authorization" to "Bearer $dev",
                    "Music-User-Token" to user,
                    "Origin" to ORIGIN,
                    "Accept" to "application/json",
                )
            val result =
                if (body == null) {
                    http.getText("$API$path", TIMEOUT_MS, headers)
                } else {
                    http.postJson("$API$path", body, TIMEOUT_MS, headers)
                }
            when (result) {
                is Outcome.Ok -> return Outcome.Ok(if (result.value.isBlank()) null else parseJsonOrNull(result.value))
                is Outcome.Err -> {
                    last = result
                    if (httpStatusOf(result.error) in setOf(401, 403) && attempt == 0) continue
                    return noted(result)
                }
            }
        }
        return noted(last)
    }

    private fun <T> noted(result: AppResult<T>): AppResult<T> {
        if (result is Outcome.Err) {
            lastErrorDetail =
                when (val e = result.error) {
                    is MvError.BadResponse -> e.detail
                    is MvError.Network -> if (e.timedOut) "timeout" else "network"
                    MvError.PermissionDenied -> "no_session"
                    else -> "error"
                }
        }
        return result
    }

    private suspend fun pages(
        firstPath: String,
        maxItems: Int = Int.MAX_VALUE,
    ): AppResult<List<JsonElement>> {
        val out = ArrayList<JsonElement>()
        val visited = HashSet<String>()
        var next: String? = firstPath
        var n = 0
        while (next != null && n++ < MAX_PAGES && out.size < maxItems) {
            if (!visited.add(next)) break
            val page =
                when (val r = request(next)) {
                    is Outcome.Ok -> r.value ?: return noted(Outcome.Err(MvError.BadResponse("not_json")))
                    is Outcome.Err -> return r
                }
            out += page.at("data").arr().orEmpty()
            next = page.at("next").str()?.takeIf { it.startsWith("/v1/") }
        }
        return Outcome.Ok(out)
    }

    override suspend fun profile(): SpotifyProfileInfo? {
        val savedDetail = lastErrorDetail
        try {
            for (path in PROFILE_PATHS) {
                val body = (request(path) as? Outcome.Ok)?.value ?: continue
                parseProfile(body)?.let { return it }
            }
            return null
        } finally {
            lastErrorDetail = savedDetail
        }
    }

    private suspend fun storefront(): String {
        storefrontCache?.let { return it }
        val found = ((request("/v1/me/storefront") as? Outcome.Ok)?.value).at("data", 0, "id").str()?.takeIf { it.isNotBlank() }
        val id = found ?: defaultStorefront
        if (found != null) storefrontCache = found
        return id
    }

    override suspend fun listPlaylists(): AppResult<List<RemotePlaylistRef>> =
        when (val r = pages("/v1/me/library/playlists?limit=$PAGE_SIZE")) {
            is Outcome.Err -> r
            is Outcome.Ok -> Outcome.Ok(r.value.mapNotNull(::parsePlaylistRef).distinctBy { it.id })
        }

    override suspend fun listAlbums(): AppResult<List<RemotePlaylistRef>> =
        when (val r = pages("/v1/me/library/albums?limit=$PAGE_SIZE")) {
            is Outcome.Err -> r
            is Outcome.Ok -> Outcome.Ok(r.value.mapNotNull(::parsePlaylistRef).distinctBy { it.id })
        }

    override suspend fun listArtists(): AppResult<List<RemotePlaylistRef>> =
        when (val r = pages("/v1/me/library/artists?limit=$PAGE_SIZE")) {
            is Outcome.Err -> r
            is Outcome.Ok -> Outcome.Ok(r.value.mapNotNull(::parsePlaylistRef).distinctBy { it.id })
        }

    override suspend fun playlistTracks(playlistId: String): AppResult<List<RemoteTrack>> {
        val id = encodeUriComponent(playlistId)
        droppedRows = 0
        return when {
            playlistId.startsWith(LIBRARY_ARTIST_PREFIX) -> artistTracks(id)
            playlistId.startsWith(LIBRARY_ALBUM_PREFIX) -> rows("/v1/me/library/albums/$id/tracks?limit=$PAGE_SIZE", Int.MAX_VALUE)
            else -> rows("/v1/me/library/playlists/$id/tracks?limit=$PAGE_SIZE", Int.MAX_VALUE)
        }
    }

    private suspend fun rows(
        path: String,
        maxItems: Int,
    ): AppResult<List<RemoteTrack>> =
        when (val r = pages(path, maxItems)) {
            is Outcome.Err -> r
            is Outcome.Ok -> {
                val parsed = r.value.mapNotNull(::parseTrackRow)
                droppedRows = r.value.size - parsed.size
                Outcome.Ok(parsed.distinctBy { it.providerId }.take(maxItems))
            }
        }

    private suspend fun artistTracks(libraryArtistId: String): AppResult<List<RemoteTrack>> {
        val catalog =
            when (val r = request("/v1/me/library/artists/$libraryArtistId/catalog")) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return if (httpStatusOf(r.error) == 404) Outcome.Ok(emptyList()) else r
            }
        val catalogId = catalog.at("data", 0, "id").str()?.takeIf { it.isNotBlank() } ?: return Outcome.Ok(emptyList())
        return rows("/v1/catalog/${storefront()}/artists/${encodeUriComponent(catalogId)}/view/top-songs", ARTIST_TOP_SONGS)
    }

    override suspend fun createPlaylist(name: String): AppResult<RemotePlaylistRef> {
        val body =
            buildJsonObject {
                putJsonObject("attributes") {
                    put("name", name)
                    put("description", "")
                }
            }
        return when (val r = request("/v1/me/library/playlists", body.toString())) {
            is Outcome.Err -> r
            is Outcome.Ok -> {
                val id = r.value.at("data", 0, "id").str()?.takeIf { it.isNotBlank() } ?: return noted(Outcome.Err(MvError.BadResponse("apple_create_no_id")))
                Outcome.Ok(RemotePlaylistRef(id, name, 0))
            }
        }
    }

    override suspend fun addTracks(
        playlistId: String,
        providerIds: List<String>,
    ): AppResult<Unit> {
        val id = encodeUriComponent(playlistId)
        for (chunk in providerIds.chunked(ADD_CHUNK)) {
            val body =
                buildJsonObject {
                    put(
                        "data",
                        buildJsonArray {
                            for (songId in chunk) {
                                add(
                                    buildJsonObject {
                                        put("id", songId)
                                        put("type", if (songId.startsWith(LIBRARY_SONG_PREFIX)) "library-songs" else "songs")
                                    },
                                )
                            }
                        },
                    )
                }
            val r = request("/v1/me/library/playlists/$id/tracks", body.toString())
            if (r is Outcome.Err) {
                if (httpStatusOf(r.error) == 403 && request("/v1/me/library/playlists/$id") is Outcome.Ok) {
                    return noted(Outcome.Err(MvError.BadResponse("apple_read_only")))
                }
                return r
            }
        }
        return Outcome.Ok(Unit)
    }

    override suspend fun searchCandidates(track: Track): AppResult<List<RemoteTrack>> {
        val term = "${track.title} ${track.artistText.substringBefore(',')}".trim()
        val path = "/v1/catalog/${storefront()}/search?term=${encodeUriComponent(term)}&types=songs&limit=$SEARCH_CANDIDATES"
        return when (val r = request(path)) {
            is Outcome.Err -> r
            is Outcome.Ok ->
                Outcome.Ok(
                    r.value
                        .at("results", "songs", "data")
                        .arr()
                        .orEmpty()
                        .mapNotNull(::parseTrackRow)
                        .take(SEARCH_CANDIDATES),
                )
        }
    }

    internal companion object {
        private val PROFILE_PATHS = listOf("/v1/me/social/profile", "/v1/me/social-profile", "/v1/me/profile")

        fun parseProfile(page: JsonElement): SpotifyProfileInfo? {
            val node = page.at("data", 0, "attributes") ?: page.at("data", 0) ?: page.at("attributes") ?: page
            val name =
                listOf("name", "displayName", "fullName", "handle")
                    .firstNotNullOfOrNull { node.at(it).str()?.trim()?.takeIf(String::isNotEmpty) }
                    ?: return null
            val photo =
                AppleMusicLinkApi.artworkUrl(node.at("artwork"))
                    ?: node.at("avatar", "url").str()?.takeIf { it.startsWith("http") }
                    ?: node.at("avatarUrl").str()?.takeIf { it.startsWith("http") }
            return SpotifyProfileInfo(name, photo)
        }

        fun parsePlaylistRef(row: JsonElement): RemotePlaylistRef? {
            val id = row.at("id").str()?.takeIf { it.isNotBlank() } ?: return null
            val attrs = row.at("attributes") ?: return null
            val name = attrs.at("name").str()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return RemotePlaylistRef(id, name, attrs.at("trackCount").int(), AppleMusicLinkApi.artworkUrl(attrs.at("artwork")))
        }

        fun parseTrackRow(row: JsonElement): RemoteTrack? {
            val attrs = row.at("attributes") ?: return null
            val title = attrs.at("name").str()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val rowId = row.at("id").str()?.takeIf { it.isNotBlank() }
            val catalogId =
                listOf(attrs.at("playParams", "catalogId").str(), attrs.at("playParams", "id").str(), rowId)
                    .firstOrNull { it != null && it.isNotEmpty() && it.all(Char::isDigit) }
            val providerId = catalogId ?: rowId ?: return null
            val track =
                Track(
                    id = TrackId("apple-$providerId"),
                    title = title,
                    artistText = attrs.at("artistName").str()?.trim().orEmpty(),
                    album = attrs.at("albumName").str()?.trim().orEmpty(),
                    durationSeconds = attrs.at("durationInMillis").int()?.let { it / 1000 },
                    coverUrl = AppleMusicLinkApi.artworkUrl(attrs.at("artwork")),
                    externalUrl =
                        attrs.at("url").str()?.takeIf { it.startsWith("https://") }
                            ?: if (catalogId != null) "https://music.apple.com/us/song/$catalogId" else "https://music.apple.com/us/library/songs",
                    isrc = attrs.at("isrc").str()?.takeIf { it.isNotBlank() },
                )
            return RemoteTrack(providerId, track)
        }
    }
}
