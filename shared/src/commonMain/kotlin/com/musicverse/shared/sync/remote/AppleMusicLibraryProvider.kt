package com.musicverse.shared.sync.remote

import com.musicverse.shared.animatedcover.AppleTokenProvider
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.data.remote.ApiHttp
import com.musicverse.shared.data.remote.AppleMusicLinkApi
import com.musicverse.shared.data.remote.httpStatusOf
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.sync.AccountSessionStore
import com.musicverse.shared.sync.RemoteLibraryProvider
import com.musicverse.shared.sync.RemotePlaylistRef
import com.musicverse.shared.sync.RemoteTrack
import com.musicverse.shared.sync.SyncProvider
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private const val API = "https://amp-api.music.apple.com"
private const val ORIGIN = "https://music.apple.com"
private const val TIMEOUT_MS = 15_000L
private const val PAGE_SIZE = 100

/** Batas halaman per daftar (setara `MAX_CONTINUATIONS` YouTube Music): 30 x 100 = 3.000 baris; penyimpanan lokal tetap memotong di 1.000/playlist. */
private const val MAX_PAGES = 30

/** Penulisan ke playlist Apple dipecah per 50 lagu (sama seperti YouTube Music). */
private const val ADD_CHUNK = 50

/** Artis = lagu teratas katalog, maks. 200 (sama seperti impor tautan artis Apple). */
private const val ARTIST_TOP_SONGS = 200
private const val SEARCH_CANDIDATES = 8
private const val LIBRARY_SONG_PREFIX = "i."
private const val LIBRARY_ALBUM_PREFIX = "l."
private const val LIBRARY_ARTIST_PREFIX = "r."

/**
 * Pustaka Apple Music TERAUTENTIKASI: token pengembang pemutar web (Bearer, `AppleTokenProvider`) + `Music-User-Token`
 * dari cookie `media-user-token` (lihat [AppleMusicAuth]). Semua aturan lain (nama unik, anti-kembar, batas 1.000 lagu,
 * hanya-menambah) berlaku otomatis karena penyedia ini lewat `RemoteLibraryImporter` / `PlaylistSyncEngine` yang sama.
 *
 * Kontrak penting:
 * - galat di tengah daftar = galat (BUKAN daftar sebagian): playlist remote yang terbaca sebagian membuat sinkron
 *   mengira lagu belum ada lalu menambahkannya lagi, dan Apple tidak membuang duplikat;
 * - 401/403 = sesi/token ditolak -> `isAuthFailure()` -> "Masuk lagi" (token pengembang diambil ulang SEKALI dulu);
 * - **[?] Belum diuji terhadap respons langsung**; hanya parser murni dan JSON sintetis. Jalur tidak resmi.
 */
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

    /** Baris yang tak terbaca pada [playlistTracks] terakhir; dipakai mesin sinkron untuk laporan "dilewati". */
    private var droppedRows: Int = 0
    override val lastDroppedRows: Int get() = droppedRows

    private var storefrontCache: String? = null

    private suspend fun userToken(): String? = AppleMusicAuth.userToken(sessions.cookie(SyncProvider.AppleMusic))

    /** GET ([body] null) atau POST JSON. Isi kosong (mis. 204) = `Ok(null)`. */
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
                    // Token pengembang kedaluwarsa = 401/403: ambil ulang SEKALI; kalau tetap ditolak, sesi pengguna yang mati.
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

    /** Halaman pertama + ikuti `next` (hanya jalur `/v1/`). Satu halaman gagal = seluruhnya gagal. */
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

    /**
     * Nama + foto akun untuk kartu Connected. Apple Music API RESMI tidak punya endpoint profil, jadi ini UPAYA TERBAIK
     * lewat endpoint sosial tidak terdokumentasi yang dipakai pemutar web ([PROFILE_PATHS], dicoba berurutan; yang pertama
     * berisi nama dipakai). Semua gagal = null (kartu tetap "Connected" tanpa nama). Galat probe TIDAK mengubah
     * [lastErrorDetail] (itu milik sinkron).
     * **[?] Belum diuji terhadap respons langsung**: path dan bentuk responsnya tebakan.
     */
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
                // Baris tanpa data lagu / ID (mis. lagu yang dihapus dari katalog) dihitung supaya sinkron bisa melaporkannya.
                droppedRows = r.value.size - parsed.size
                Outcome.Ok(parsed.distinctBy { it.providerId }.take(maxItems))
            }
        }

    /** Artis pustaka -> artis katalog (`.../catalog`) -> lagu teratas. Tanpa padanan katalog = kosong (bukan galat). */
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
                // 403 pada PLAYLIST yang masih bisa DIBACA = playlist hanya-baca (mis. playlist katalog yang ditambahkan ke
                // pustaka), bukan sesi mati. Dibedakan supaya tidak salah menampilkan "Masuk lagi".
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
        /** Kandidat endpoint profil sosial (tidak resmi), dicoba berurutan. */
        private val PROFILE_PATHS = listOf("/v1/me/social/profile", "/v1/me/social-profile", "/v1/me/profile")

        /**
         * Respons profil -> nama + foto. Longgar karena bentuknya belum dipastikan: `data[0].attributes`, `data[0]`, `attributes`,
         * atau akar; nama dari `name`/`displayName`/`fullName`/`handle`; foto dari `artwork` (templat Apple) atau `avatar.url`/`avatarUrl`.
         */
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

        /** Playlist / album / artis pustaka -> ref; null tanpa id atau nama. Jumlah lagu hanya bila Apple memberinya (album). */
        fun parsePlaylistRef(row: JsonElement): RemotePlaylistRef? {
            val id = row.at("id").str()?.takeIf { it.isNotBlank() } ?: return null
            val attrs = row.at("attributes") ?: return null
            val name = attrs.at("name").str()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return RemotePlaylistRef(id, name, attrs.at("trackCount").int(), AppleMusicLinkApi.artworkUrl(attrs.at("artwork")))
        }

        /**
         * Baris lagu (pustaka ATAU katalog) -> [RemoteTrack]. [RemoteTrack.providerId] = ID KATALOG (angka) bila ada,
         * karena hanya itu yang bisa ditambahkan ke playlist lewat `songs`; lagu yang hanya ada di pustaka (unggahan)
         * memakai ID pustaka `i.xxx` dan ditulis balik sebagai `library-songs`.
         */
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
                    // Koleksi/unduhan butuh externalUrl tidak kosong; ID katalog = tautan lagu standar (dikenali directIdOf).
                    externalUrl =
                        attrs.at("url").str()?.takeIf { it.startsWith("https://") }
                            ?: if (catalogId != null) "https://music.apple.com/us/song/$catalogId" else "https://music.apple.com/us/library/songs",
                    isrc = attrs.at("isrc").str()?.takeIf { it.isNotBlank() },
                )
            return RemoteTrack(providerId, track)
        }
    }
}
