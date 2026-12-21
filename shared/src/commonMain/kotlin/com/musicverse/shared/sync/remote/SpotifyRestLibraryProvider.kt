package com.musicverse.shared.sync.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.data.remote.ApiHttp
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.sync.RemoteLibraryProvider
import com.musicverse.shared.sync.RemotePlaylistRef
import com.musicverse.shared.sync.RemoteTrack
import com.musicverse.shared.sync.SpotifyTokenSource
import com.musicverse.shared.sync.SyncProvider
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val API = "https://api.spotify.com/v1"

/**
 * Jalur path yang berubah-ubah di Spotify. **[?] Cocokkan dengan changelog Februari 2026** sebelum rilis:
 * ada kabar `/playlists/{id}/tracks` diganti nama dan `POST /users/{id}/playlists` diganti `POST /me/playlists`.
 */
internal object SpotifyPaths {
    const val MY_PLAYLISTS = "$API/me/playlists?limit=50"

    /** Nama baru sejak Februari 2026; [itemsLegacy] dicoba bila yang baru ditolak (4xx). */
    fun items(id: String) = "$API/playlists/$id/items?limit=100"

    fun itemsLegacy(id: String) = "$API/playlists/$id/tracks?limit=100"

    fun addItems(id: String) = "$API/playlists/$id/items"

    fun addItemsLegacy(id: String) = "$API/playlists/$id/tracks"

    const val CREATE_PLAYLIST = "$API/me/playlists"

    const val MY_ALBUMS = "$API/me/albums?limit=50"
    const val MY_ARTISTS = "$API/me/following?type=artist&limit=50"
    const val MY_SHOWS = "$API/me/shows?limit=50"
    const val ME = "$API/me"

    fun album(id: String) = "$API/albums/$id"

    fun artistTop(
        id: String,
        market: String,
    ) = "$API/artists/$id/top-tracks?market=$market"

    fun artistAlbums(
        id: String,
        market: String,
    ) = "$API/artists/$id/albums?include_groups=album,single&limit=50&market=$market"

    fun show(
        id: String,
        market: String,
    ) = "$API/shows/$id?market=$market"

    fun search(query: String) = "$API/search?type=track&limit=5&q=${encodeUriComponent(query)}"
}

private const val TIMEOUT_MS = 20_000L
private const val MAX_PAGES = 100
private const val ADD_CHUNK = 100

/**
 * Pustaka Spotify lewat REST `api.spotify.com/v1` dengan token Bearer dari [SpotifyTokenSource]. Penyedia ini tidak
 * peduli token berasal dari mana (PKCE ber-Client-ID sendiri atau sesi web); itu urusan [SpotifyTokenSource].
 * Hanya MENAMBAH: tidak ada fungsi hapus.
 */
class SpotifyRestLibraryProvider(
    private val http: ApiHttp,
    private val tokens: SpotifyTokenSource,
) : RemoteLibraryProvider {
    override val provider = SyncProvider.Spotify

    override var lastErrorDetail: String? = null
        private set

    private fun <T> AppResult<T>.noting(): AppResult<T> {
        if (this is Outcome.Err) {
            lastErrorDetail =
                when (val e = error) {
                    is MvError.BadResponse -> e.detail
                    is MvError.Network -> if (e.timedOut) "timeout" else "network"
                    is MvError.Unexpected -> e.kind
                    else -> e::class.simpleName
                }
        }
        return this
    }

    private fun MvError.is4xx(): Boolean = this is MvError.BadResponse && detail.startsWith("http_4")

    /** Token yang dipakai permintaan terakhir; dipakai [withAuthRetry] untuk melapor bahwa token itu ditolak. */
    private var lastToken: String? = null

    private suspend fun headers(): AppResult<Map<String, String>> =
        when (val t = tokens.accessToken()) {
            is Outcome.Ok -> {
                lastToken = t.value
                Outcome.Ok(mapOf("Authorization" to "Bearer ${t.value}", "Accept" to "application/json"))
            }
            is Outcome.Err -> t
        }

    /** 401 = token ditolak: tandai habis (disegarkan diam-diam oleh sumber token) lalu ulangi SEKALI. */
    private suspend fun <T> withAuthRetry(block: suspend () -> AppResult<T>): AppResult<T> {
        val first = block()
        if (first !is Outcome.Err || (first.error as? MvError.BadResponse)?.detail != "http_401") return first
        val used = lastToken ?: return first
        tokens.rejected(used)
        return block()
    }

    private suspend fun getJson(url: String): AppResult<JsonElement> = withAuthRetry { getJsonOnce(url) }

    private suspend fun getJsonOnce(url: String): AppResult<JsonElement> {
        val h =
            when (val r = headers()) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r.noting()
            }
        val text =
            when (val r = http.getText(url, TIMEOUT_MS, h)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r.noting()
            }
        return (parseJsonOrNull(text)?.let { Outcome.Ok(it) } ?: Outcome.Err(MvError.BadResponse("not_json"))).noting()
    }

    private suspend fun postJson(
        url: String,
        body: JsonObject,
    ): AppResult<JsonElement> = withAuthRetry { postJsonOnce(url, body) }

    private suspend fun postJsonOnce(
        url: String,
        body: JsonObject,
    ): AppResult<JsonElement> {
        val h =
            when (val r = headers()) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r.noting()
            }
        val text =
            when (val r = http.postJson(url, body.toString(), TIMEOUT_MS, h)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r.noting()
            }
        return Outcome.Ok(parseJsonOrNull(text) ?: JsonObject(emptyMap()))
    }

    /** Ikuti `next` sampai habis (maks. [MAX_PAGES] halaman). */
    private suspend fun pages(first: String): AppResult<List<JsonElement>> {
        val out = ArrayList<JsonElement>()
        var url: String? = first
        var count = 0
        while (url != null && count++ < MAX_PAGES) {
            val page =
                when (val r = getJson(url)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return r
                }
            page.at("items").arr()?.let { out.addAll(it) }
            url = page.at("next").str()
        }
        return Outcome.Ok(out)
    }

    /** Coba path baru dulu; bila ditolak 4xx (mis. 404 / 403) coba path lama sebelum menyerah. */
    private suspend fun pagesWithFallback(
        first: String,
        legacy: String,
    ): AppResult<List<JsonElement>> {
        val r = pages(first)
        return if (r is Outcome.Err && r.error.is4xx()) pages(legacy) else r
    }

    override suspend fun listPlaylists(): AppResult<List<RemotePlaylistRef>> =
        when (val r = pages(SpotifyPaths.MY_PLAYLISTS)) {
            is Outcome.Err -> r
            is Outcome.Ok ->
                Outcome.Ok(
                    r.value.mapNotNull { item ->
                        val id = item.at("id").str() ?: return@mapNotNull null
                        val name = item.at("name").str() ?: return@mapNotNull null
                        RemotePlaylistRef(
                            id,
                            name,
                            item.at("tracks", "total").int() ?: item.at("items", "total").int(),
                            tidyCoverUrl(item.at("images", 0, "url").str()),
                        )
                    },
                )
        }

    /** Tab Album, Artis, dan Podcast Spotify (sama seperti YouTube Music). */
    override val supportsAlbums: Boolean = true
    override val supportsArtists: Boolean = true
    override val supportsPodcasts: Boolean = true

    /** Album tersimpan (`/me/albums`). id = "album:<id>". */
    override suspend fun listAlbums(): AppResult<List<RemotePlaylistRef>> =
        when (val r = pages(SpotifyPaths.MY_ALBUMS)) {
            is Outcome.Err -> r
            is Outcome.Ok ->
                Outcome.Ok(
                    r.value
                        .mapNotNull { row ->
                            val a = row.at("album") ?: row
                            val id = a.at("id").str() ?: return@mapNotNull null
                            val name = a.at("name").str() ?: return@mapNotNull null
                            RemotePlaylistRef(SpotifyKind.Album.prefix + id, name, a.at("total_tracks").int(), tidyCoverUrl(a.at("images", 0, "url").str()))
                        }.distinctBy { it.id },
                )
        }

    /** Artis yang diikuti (`/me/following?type=artist`, berhalaman dengan kursor). id = "artist:<id>". */
    override suspend fun listArtists(): AppResult<List<RemotePlaylistRef>> {
        val rows = ArrayList<JsonElement>()
        var url: String? = SpotifyPaths.MY_ARTISTS
        var count = 0
        while (url != null && count++ < MAX_PAGES) {
            val page =
                when (val r = getJson(url)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return r
                }
            page.at("artists", "items").arr()?.let { rows.addAll(it) }
            url = page.at("artists", "next").str()
        }
        return Outcome.Ok(
            rows
                .mapNotNull { a ->
                    val id = a.at("id").str() ?: return@mapNotNull null
                    val name = a.at("name").str() ?: return@mapNotNull null
                    RemotePlaylistRef(SpotifyKind.Artist.prefix + id, name, null, tidyCoverUrl(a.at("images", 0, "url").str()))
                }.distinctBy { it.id },
        )
    }

    /** Podcast tersimpan (`/me/shows`). id = "show:<id>". */
    override suspend fun listPodcasts(): AppResult<List<RemotePlaylistRef>> =
        when (val r = pages(SpotifyPaths.MY_SHOWS)) {
            is Outcome.Err -> r
            is Outcome.Ok ->
                Outcome.Ok(
                    r.value
                        .mapNotNull { row ->
                            val sh = row.at("show") ?: row
                            val id = sh.at("id").str() ?: return@mapNotNull null
                            val name = sh.at("name").str() ?: return@mapNotNull null
                            RemotePlaylistRef(SpotifyKind.Show.prefix + id, name, sh.at("total_episodes").int(), tidyCoverUrl(sh.at("images", 0, "url").str()))
                        }.distinctBy { it.id },
                )
        }

    override suspend fun playlistTracks(playlistId: String): AppResult<List<RemoteTrack>> =
        when (spotifyKindOf(playlistId)) {
            SpotifyKind.Album -> albumTracks(spotifyRawId(playlistId))
            SpotifyKind.Artist -> artistSongs(spotifyRawId(playlistId))
            SpotifyKind.Show -> showEpisodes(spotifyRawId(playlistId))
            null -> playlistItems(playlistId)
        }

    private suspend fun albumTracks(id: String): AppResult<List<RemoteTrack>> {
        val head =
            when (val r = getJson(SpotifyPaths.album(id))) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val albumName = head.at("name").str().orEmpty()
        val cover = tidyCoverUrl(head.at("images", 0, "url").str())
        val rows = ArrayList<JsonElement>(head.at("tracks", "items").arr().orEmpty())
        head.at("tracks", "next").str()?.let { next ->
            when (val r = pages(next)) {
                is Outcome.Ok -> rows.addAll(r.value)
                is Outcome.Err -> return r
            }
        }
        return Outcome.Ok(rows.mapNotNull { parseTrack(it, albumName, cover) })
    }

    /** Negara akun (untuk `market`); "US" bila tidak terbaca. Dicatat sekali. */
    private var country: String? = null

    private suspend fun market(): String {
        country?.let { return it }
        val c = ((getJson(SpotifyPaths.ME) as? Outcome.Ok)?.value).at("country").str()?.takeIf { it.length == 2 } ?: "US"
        country = c
        return c
    }

    /**
     * Semua lagu artis: lagu teratas + isi setiap album dan single (`/artists/{id}/albums`, lalu `albumTracks`).
     * Lagu teratas gagal tidak menggagalkan semuanya bila rilisnya terbaca, dan sebaliknya; keduanya gagal = galat.
     */
    private suspend fun artistSongs(id: String): AppResult<List<RemoteTrack>> {
        val market = market()
        val topResult = getJson(SpotifyPaths.artistTop(id, market))
        val top =
            (topResult as? Outcome.Ok)?.value?.at("tracks")?.arr().orEmpty().mapNotNull { parseTrack(it) }
        val releases =
            when (val r = pages(SpotifyPaths.artistAlbums(id, market))) {
                is Outcome.Ok -> r.value.mapNotNull { it.at("id").str() }.distinct().take(MAX_ARTIST_RELEASES)
                is Outcome.Err -> {
                    if (r.error == MvError.Cancelled) return r
                    emptyList()
                }
            }
        if (releases.isEmpty()) {
            if (topResult is Outcome.Err && top.isEmpty()) return topResult
            return Outcome.Ok(top)
        }
        val groups = ArrayList<List<RemoteTrack>>()
        var failures = 0
        for (releaseId in releases) {
            when (val r = albumTracks(releaseId)) {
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
        // Nama artis tak dikenal di jalur ini: /artists/{id}/albums hanya memuat rilis artis itu sendiri, jadi tanpa penyaringan.
        return Outcome.Ok(mergeArtistSongs(top, groups, "").ifEmpty { top })
    }

    private suspend fun showEpisodes(id: String): AppResult<List<RemoteTrack>> {
        val head =
            when (val r = getJson(SpotifyPaths.show(id, market()))) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val showName = head.at("name").str().orEmpty()
        val cover = tidyCoverUrl(head.at("images", 0, "url").str())
        val rows = ArrayList<JsonElement>(head.at("episodes", "items").arr().orEmpty())
        head.at("episodes", "next").str()?.let { next ->
            when (val r = pages(next)) {
                is Outcome.Ok -> rows.addAll(r.value)
                is Outcome.Err -> return r
            }
        }
        return Outcome.Ok(rows.mapNotNull { parseEpisode(it, showName, cover) })
    }

    private suspend fun playlistItems(playlistId: String): AppResult<List<RemoteTrack>> =
        when (val r = pagesWithFallback(SpotifyPaths.items(playlistId), SpotifyPaths.itemsLegacy(playlistId))) {
            is Outcome.Err -> r
            // Respons baru bisa memakai `item` sebagai ganti `track`; dua-duanya diterima.
            is Outcome.Ok -> Outcome.Ok(r.value.mapNotNull { row -> (row.at("track") ?: row.at("item"))?.let { parseTrack(it) } })
        }

    override suspend fun createPlaylist(name: String): AppResult<RemotePlaylistRef> {
        val body =
            buildJsonObject {
                put("name", name)
                put("public", false)
            }
        return when (val r = postJson(SpotifyPaths.CREATE_PLAYLIST, body)) {
            is Outcome.Err -> r
            is Outcome.Ok -> {
                val id = r.value.at("id").str() ?: return Outcome.Err(MvError.BadResponse("spotify_create_no_id"))
                Outcome.Ok(RemotePlaylistRef(id, name, 0))
            }
        }
    }

    override suspend fun addTracks(
        playlistId: String,
        providerIds: List<String>,
    ): AppResult<Unit> {
        for (chunk in providerIds.chunked(ADD_CHUNK)) {
            val body =
                buildJsonObject {
                    put("uris", buildJsonArray { for (id in chunk) add(kotlinx.serialization.json.JsonPrimitive("spotify:track:$id")) })
                }
            var r = postJson(SpotifyPaths.addItems(playlistId), body)
            if (r is Outcome.Err && r.error.is4xx()) r = postJson(SpotifyPaths.addItemsLegacy(playlistId), body)
            if (r is Outcome.Err) return r
        }
        return Outcome.Ok(Unit)
    }

    override suspend fun searchCandidates(track: Track): AppResult<List<RemoteTrack>> {
        val isrc = track.isrc?.trim()?.takeIf { it.isNotEmpty() }
        val query = if (isrc != null) "isrc:$isrc" else "${track.title} ${track.artistText.substringBefore(',')}"
        return when (val r = getJson(SpotifyPaths.search(query))) {
            is Outcome.Err -> r
            is Outcome.Ok -> Outcome.Ok(r.value.at("tracks", "items").arr().orEmpty().mapNotNull { parseTrack(it) })
        }
    }

    /** Satu episode podcast sebagai lagu (judul = judul episode, artis/album = nama acara). */
    internal fun parseEpisode(
        node: JsonElement,
        showName: String,
        showCover: String?,
    ): RemoteTrack? {
        val id = node.at("id").str() ?: return null
        val title = node.at("name").str() ?: return null
        return RemoteTrack(
            providerId = id,
            track =
                Track(
                    id = TrackId("spotify-ep-$id"),
                    title = title,
                    artistText = showName,
                    album = showName,
                    durationSeconds = node.at("duration_ms").int()?.let { it / 1000 },
                    coverUrl = tidyCoverUrl(node.at("images", 0, "url").str()) ?: showCover,
                    externalUrl = "https://open.spotify.com/episode/$id",
                    isrc = null,
                ),
        )
    }

    /** [albumName]/[albumCover]: untuk lagu "sederhana" dari `/albums/{id}` yang tidak membawa data album sendiri. */
    internal fun parseTrack(
        node: JsonElement,
        albumName: String? = null,
        albumCover: String? = null,
    ): RemoteTrack? {
        val id = node.at("id").str() ?: return null
        if (node.at("is_local").let { it is kotlinx.serialization.json.JsonPrimitive && it.content == "true" }) return null
        val title = node.at("name").str() ?: return null
        val artists = node.at("artists").arr().orEmpty().mapNotNull { it.at("name").str() }
        return RemoteTrack(
            providerId = id,
            track =
                Track(
                    id = TrackId("spotify-$id"),
                    title = title,
                    artistText = artists.joinToString(", "),
                    album = node.at("album", "name").str() ?: albumName.orEmpty(),
                    durationSeconds = node.at("duration_ms").int()?.let { it / 1000 },
                    coverUrl = tidyCoverUrl(node.at("album", "images", 0, "url").str()) ?: albumCover,
                    externalUrl = "https://open.spotify.com/track/$id",
                    isrc = node.at("external_ids", "isrc").str(),
                ),
        )
    }
}
