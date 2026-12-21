package com.musicverse.shared.sync.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.remote.ApiHttp
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.sync.AccountSessionStore
import com.musicverse.shared.sync.RemoteLibraryProvider
import com.musicverse.shared.sync.RemotePlaylistRef
import com.musicverse.shared.sync.RemoteTrack
import com.musicverse.shared.sync.Sha1Hex
import com.musicverse.shared.sync.SyncProvider
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private const val BASE = "$YTM_ORIGIN/youtubei/v1"
private const val TIMEOUT_MS = 15_000L
private const val MAX_CONTINUATIONS = 30
private const val SONGS_PARAMS = "EgWKAQIIAWoMEA4QChADEAQQCRAF"
private val SEPARATORS = setOf("•", "&", ",", "·", "x")
private val TYPE_LABELS = setOf("Song", "Video", "Lagu", "Single", "EP", "Album")
private val TRACK_COUNT = Regex("""^(\d[\d.,]*)\s*(?:songs?|tracks?|lagu)$""", RegexOption.IGNORE_CASE)
private val DURATION = Regex("""^(\d{1,2}):(\d{2})(?::(\d{2}))?$""")

/**
 * Pustaka YouTube Music lewat `youtubei` TERAUTENTIKASI (cookie sesi). Tanpa kunci API: autentikasi cookie cukup.
 * Parser memakai penelusuran longgar (cari `musicResponsiveListItemRenderer` / `musicTwoRowItemRenderer` di mana pun)
 * karena bentuk respons sering bergeser. **[?] Belum diuji terhadap respons langsung**; hanya terhadap JSON sintetis.
 */
class YoutubeMusicLibraryProvider(
    private val http: ApiHttp,
    private val sessions: AccountSessionStore,
    private val clock: Clock,
    private val sha1: Sha1Hex,
    private val clientVersion: String = "1.20260222.01.00",
) : RemoteLibraryProvider,
    SpotifyProfileSource {
    override val provider = SyncProvider.YoutubeMusic

    override val supportsAlbums: Boolean = true
    override val supportsArtists: Boolean = true
    override val supportsPodcasts: Boolean = true

    private fun context(): JsonObject =
        buildJsonObject {
            putJsonObject("client") {
                put("clientName", "WEB_REMIX")
                put("clientVersion", clientVersion)
                put("hl", "en")
                put("gl", "US")
            }
        }

    private suspend fun call(
        endpoint: String,
        body: JsonObject,
        query: String = "",
    ): AppResult<JsonElement> {
        val cookie = sessions.cookie(SyncProvider.YoutubeMusic) ?: return Outcome.Err(MvError.PermissionDenied)
        val headers =
            YoutubeMusicAuth.headers(cookie, clock.nowMs() / 1000, sha1)
                ?: return Outcome.Err(MvError.PermissionDenied)
        val full =
            JsonObject(body + ("context" to context()))
        val url = "$BASE/$endpoint?prettyPrint=false$query"
        val text =
            when (val r = http.postJson(url, full.toString(), TIMEOUT_MS, headers)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        return parseJsonOrNull(text)?.let { Outcome.Ok(it) } ?: Outcome.Err(MvError.BadResponse("not_json"))
    }

    /** Ambil halaman pertama lalu ikuti token lanjutan. */
    private suspend fun browseAll(
        browseId: String,
        tokenOf: (JsonElement) -> String? = { continuationToken(it) },
    ): AppResult<List<JsonElement>> {
        val pages = ArrayList<JsonElement>()
        var page =
            when (val r = call("browse", buildJsonObject { put("browseId", browseId) })) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        pages += page
        var n = 0
        while (n++ < MAX_CONTINUATIONS) {
            val token = tokenOf(page) ?: break
            page =
                when (val r = call("browse", JsonObject(emptyMap()), "&ctoken=$token&continuation=$token&type=next")) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return r
                }
            pages += page
        }
        return Outcome.Ok(pages)
    }

    override suspend fun listPlaylists(): AppResult<List<RemotePlaylistRef>> =
        when (val r = browseAll("FEmusic_liked_playlists")) {
            is Outcome.Err -> r
            is Outcome.Ok -> Outcome.Ok(r.value.flatMap(::parsePlaylistRefs).distinctBy { it.id })
        }

    override suspend fun listAlbums(): AppResult<List<RemotePlaylistRef>> =
        when (val r = browseAll("FEmusic_liked_albums")) {
            is Outcome.Err -> r
            is Outcome.Ok -> Outcome.Ok(r.value.flatMap(::parseAlbumRefs).distinctBy { it.id })
        }

    /** Artis yang diikuti (tab Artists): `FEmusic_library_corpus_artists`, sama seperti Auralys/Metrolist. */
    override suspend fun listArtists(): AppResult<List<RemotePlaylistRef>> =
        when (val r = browseAll("FEmusic_library_corpus_artists")) {
            is Outcome.Err -> r
            is Outcome.Ok -> Outcome.Ok(r.value.flatMap(::parseArtistRefs).distinctBy { it.id })
        }

    /** Podcast tersimpan (tab Podcasts): `FEmusic_library_non_music_audio_list`. */
    override suspend fun listPodcasts(): AppResult<List<RemotePlaylistRef>> =
        when (val r = browseAll("FEmusic_library_non_music_audio_list")) {
            is Outcome.Err -> r
            is Outcome.Ok -> Outcome.Ok(r.value.flatMap(::parsePodcastRefs).distinctBy { it.id })
        }

    override suspend fun playlistTracks(playlistId: String): AppResult<List<RemoteTrack>> =
        if (playlistId.startsWith("UC") || playlistId.startsWith("MPSP")) {
            // Halaman artis / acara podcast: browseId dipakai apa adanya (tanpa awalan "VL").
            when (val r = browseAll(playlistId)) {
                is Outcome.Err -> r
                is Outcome.Ok -> Outcome.Ok(r.value.flatMap(::parseTracks).distinctBy { it.providerId })
            }
        } else if (playlistId.startsWith("MPRE")) {
            albumTracks(playlistId)
        } else {
            // Halaman playlist: HANYA isi playlist (bukan rak "Suggestions") dan hanya ikuti token lanjutan milik isi playlist.
            when (val r = browseAll("VL$playlistId", { playlistContinuationToken(it) })) {
                is Outcome.Err -> r
                is Outcome.Ok -> Outcome.Ok(r.value.flatMap(::parsePlaylistTracks).distinctBy { it.providerId })
            }
        }

    /** Lagu satu album: baris lagu + sampul/artis/nama album dari kepala halaman (barisnya sendiri tidak membawanya). */
    private suspend fun albumTracks(albumId: String): AppResult<List<RemoteTrack>> =
        when (val r = browseAll(albumId)) {
            is Outcome.Err -> r
            is Outcome.Ok -> Outcome.Ok(r.value.flatMap(::parseAlbumTracks).distinctBy { it.providerId })
        }

    /** Nama + foto akun dari `account/account_menu` (sama seperti aplikasi acuan). Null bila gagal. */
    override suspend fun profile(): SpotifyProfileInfo? {
        val page = (call("account/account_menu", JsonObject(emptyMap())) as? Outcome.Ok)?.value ?: return null
        return parseProfile(page)
    }

    override suspend fun createPlaylist(name: String): AppResult<RemotePlaylistRef> {
        val body =
            buildJsonObject {
                put("title", name)
                put("description", "")
                put("privacyStatus", "PRIVATE")
            }
        return when (val r = call("playlist/create", body)) {
            is Outcome.Err -> r
            is Outcome.Ok -> {
                val id = r.value.at("playlistId").str() ?: return Outcome.Err(MvError.BadResponse("ytm_create_no_id"))
                Outcome.Ok(RemotePlaylistRef(id, name, 0))
            }
        }
    }

    override suspend fun addTracks(
        playlistId: String,
        providerIds: List<String>,
    ): AppResult<Unit> {
        for (chunk in providerIds.chunked(50)) {
            val body =
                buildJsonObject {
                    put("playlistId", playlistId)
                    put(
                        "actions",
                        buildJsonArray {
                            for (videoId in chunk) {
                                add(
                                    buildJsonObject {
                                        put("action", "ACTION_ADD_VIDEO")
                                        put("addedVideoId", videoId)
                                        put("dedupeOption", "DEDUPE_OPTION_SKIP")
                                    },
                                )
                            }
                        },
                    )
                }
            val r = call("browse/edit_playlist", body)
            if (r is Outcome.Err) return r
        }
        return Outcome.Ok(Unit)
    }

    override suspend fun searchCandidates(track: Track): AppResult<List<RemoteTrack>> {
        val query = "${track.title} ${track.artistText.substringBefore(',')}"
        val body =
            buildJsonObject {
                put("query", query)
                put("params", SONGS_PARAMS)
            }
        return when (val r = call("search", body)) {
            is Outcome.Err -> r
            is Outcome.Ok -> Outcome.Ok(parseTracks(r.value).take(8))
        }
    }

    internal companion object {
        fun continuationToken(page: JsonElement): String? =
            page.firstValue("nextContinuationData").at("continuation").str()
                ?: page.firstValue("continuationCommand").at("token").str()

        private fun hasSetVideoId(row: JsonElement): Boolean = row.at("playlistItemData", "playlistSetVideoId").str() != null

        private fun playlistShelves(page: JsonElement): List<JsonElement> =
            page.collect("musicPlaylistShelfRenderer") + page.collect("musicPlaylistShelfContinuation")

        /** Baris milik playlist pada halaman lanjutan bentuk baru (tanpa rak): hanya yang punya `playlistSetVideoId`. */
        private fun ownedRows(page: JsonElement): List<JsonElement> =
            page.collect("musicResponsiveListItemRenderer").filter(::hasSetVideoId)

        /**
         * Token lanjutan MILIK ISI PLAYLIST. Token rak "Suggestions" (muat ulang saran) sengaja diabaikan: mengikutinya
         * menghasilkan halaman berisi lagu saran yang bukan isi playlist.
         */
        fun playlistContinuationToken(page: JsonElement): String? {
            val shelves = playlistShelves(page)
            if (shelves.isNotEmpty()) return shelves.firstNotNullOfOrNull { continuationToken(it) }
            if (ownedRows(page).isEmpty()) return null
            return page.collect("appendContinuationItemsAction").firstNotNullOfOrNull { continuationToken(it) }
        }

        /**
         * Lagu satu halaman PLAYLIST, ketat: bila ada rak isi playlist hanya itu; selain itu hanya baris bertanda
         * `playlistSetVideoId`. TIDAK ada cadangan "ambil semua baris" (itu yang membuat lagu saran ikut terbaca).
         * Hasil pencarian tetap memakai [parseTracks].
         */
        fun parsePlaylistTracks(page: JsonElement): List<RemoteTrack> {
            val shelves = playlistShelves(page)
            val rows =
                if (shelves.isNotEmpty()) shelves.flatMap { it.collect("musicResponsiveListItemRenderer") } else ownedRows(page)
            return rows.mapNotNull(::parseTrackRow)
        }

        fun parsePlaylistRefs(page: JsonElement): List<RemotePlaylistRef> =
            page.collect("musicTwoRowItemRenderer").mapNotNull { item ->
                val browseId = item.at("navigationEndpoint", "browseEndpoint", "browseId").str() ?: return@mapNotNull null
                if (!browseId.startsWith("VL")) return@mapNotNull null
                val id = browseId.removePrefix("VL")
                if (id == "LM" || id == "SE") return@mapNotNull null
                val name = item.at("title", "runs", 0, "text").str() ?: return@mapNotNull null
                RemotePlaylistRef(
                    id,
                    name,
                    parseTrackCount(item),
                    tidyCoverUrl(item.firstValue("thumbnails").arr()?.lastOrNull()?.at("url").str()),
                )
            }

        /** Jumlah lagu dari subjudul kartu (mis. "Playlist • Zaxeon • 1 track" / "12 lagu"); null bila subjudul tak memuatnya. */
        fun parseTrackCount(card: JsonElement): Int? =
            card.at("subtitle", "runs").arr()?.firstNotNullOfOrNull { run ->
                run.at("text").str()?.trim()?.let { TRACK_COUNT.find(it) }?.groupValues?.get(1)?.filter(Char::isDigit)?.toIntOrNull()
            }

        /** `activeAccountHeaderRenderer` -> nama + foto (thumbnail terbesar). Null bila tak ada nama. */
        fun parseProfile(page: JsonElement): SpotifyProfileInfo? {
            val header = page.firstValue("activeAccountHeaderRenderer") ?: return null
            val name =
                header.at("accountName", "runs", 0, "text").str()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: header.at("accountName", "simpleText").str()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return null
            val photo = header.at("accountPhoto", "thumbnails").arr()?.lastOrNull()?.at("url").str()?.takeIf { it.isNotBlank() }
            return SpotifyProfileInfo(name, photo)
        }

        /** Artis diikuti: baris `musicResponsiveListItemRenderer` (atau kartu) dengan `browseId` UC... */
        fun parseArtistRefs(page: JsonElement): List<RemotePlaylistRef> {
            val rows = page.collect("musicResponsiveListItemRenderer") + page.collect("musicTwoRowItemRenderer")
            return rows.mapNotNull { item ->
                val browseId = item.at("navigationEndpoint", "browseEndpoint", "browseId").str() ?: return@mapNotNull null
                if (!browseId.startsWith("UC")) return@mapNotNull null
                val name =
                    item.at("flexColumns", 0, "musicResponsiveListItemFlexColumnRenderer", "text", "runs", 0, "text").str()
                        ?: item.at("title", "runs", 0, "text").str()
                        ?: return@mapNotNull null
                RemotePlaylistRef(browseId, name, null, tidyCoverUrl(item.firstValue("thumbnails").arr()?.lastOrNull()?.at("url").str()))
            }
        }

        /** Podcast tersimpan: kartu `musicTwoRowItemRenderer` dengan `browseId` MPSP... */
        fun parsePodcastRefs(page: JsonElement): List<RemotePlaylistRef> =
            page.collect("musicTwoRowItemRenderer").mapNotNull { item ->
                val browseId = item.at("navigationEndpoint", "browseEndpoint", "browseId").str() ?: return@mapNotNull null
                if (!browseId.startsWith("MPSP")) return@mapNotNull null
                val name = item.at("title", "runs", 0, "text").str() ?: return@mapNotNull null
                RemotePlaylistRef(browseId, name, null, tidyCoverUrl(item.firstValue("thumbnails").arr()?.lastOrNull()?.at("url").str()))
            }

        /** Album tersimpan: kartu `musicTwoRowItemRenderer` dengan `browseId` MPRE... */
        fun parseAlbumRefs(page: JsonElement): List<RemotePlaylistRef> =
            page.collect("musicTwoRowItemRenderer").mapNotNull { item ->
                val browseId = item.at("navigationEndpoint", "browseEndpoint", "browseId").str() ?: return@mapNotNull null
                if (!browseId.startsWith("MPRE")) return@mapNotNull null
                val name = item.at("title", "runs", 0, "text").str() ?: return@mapNotNull null
                RemotePlaylistRef(browseId, name, null, tidyCoverUrl(item.firstValue("thumbnails").arr()?.lastOrNull()?.at("url").str()))
            }

        /** Lagu album; yang kosong (sampul, artis, nama album) diisi dari kepala halaman album. */
        fun parseAlbumTracks(page: JsonElement): List<RemoteTrack> {
            val header = page.firstValue("musicResponsiveHeaderRenderer") ?: page.firstValue("musicDetailHeaderRenderer")
            val cover = tidyCoverUrl(header?.firstValue("thumbnails").arr()?.lastOrNull()?.at("url").str())
            val albumName = header?.at("title", "runs", 0, "text").str().orEmpty()
            val artists =
                header
                    ?.collect("runs")
                    .orEmpty()
                    .flatMap { it.arr().orEmpty() }
                    .filter { it.at("navigationEndpoint", "browseEndpoint", "browseId").str()?.startsWith("UC") == true }
                    .mapNotNull { it.at("text").str()?.trim()?.takeIf(String::isNotEmpty) }
                    .distinct()
                    .joinToString(", ")
            return parseTracks(page).map { rt ->
                val t = rt.track
                rt.copy(
                    track =
                        t.copy(
                            artistText = t.artistText.ifBlank { artists },
                            album = t.album.ifBlank { albumName },
                            coverUrl = t.coverUrl?.takeIf { it.isNotBlank() } ?: cover,
                        ),
                )
            }
        }

        /**
         * Lagu halaman playlist. Halaman playlist YouTube Music juga memuat rak \"Suggestions\" (lagu rekomendasi yang
         * BUKAN isi playlist, bisa 7-8 baris) dengan jenis baris yang sama, jadi menelusuri seluruh halaman menambah
         * lagu yang tidak ada di playlist. Karena itu: bila ada rak isi playlist (`musicPlaylistShelfRenderer` /
         * `musicPlaylistShelfContinuation`) HANYA isinya yang dipakai; selain itu (hasil pencarian, halaman lanjutan
         * bentuk lain) semua baris, tetapi bila sebagian baris punya `playlistSetVideoId` (tanda baris milik playlist)
         * hanya baris itu yang dipakai.
         */
        fun parseTracks(page: JsonElement): List<RemoteTrack> {
            val shelves = page.collect("musicPlaylistShelfRenderer") + page.collect("musicPlaylistShelfContinuation")
            if (shelves.isNotEmpty()) {
                return shelves.flatMap { it.collect("musicResponsiveListItemRenderer") }.mapNotNull(::parseTrackRow)
            }
            val rows = page.collect("musicResponsiveListItemRenderer")
            val owned = rows.filter { it.at("playlistItemData", "playlistSetVideoId").str() != null }
            return (owned.ifEmpty { rows }).mapNotNull(::parseTrackRow)
        }

        private fun runsOf(column: JsonElement?): List<JsonElement> =
            column
                ?.firstValue("runs")
                .arr()
                .orEmpty()

        private fun flexColumn(
            row: JsonElement,
            index: Int,
        ): JsonElement? = row.at("flexColumns", index, "musicResponsiveListItemFlexColumnRenderer", "text")

        fun parseTrackRow(row: JsonElement): RemoteTrack? {
            val videoId =
                row.at("playlistItemData", "videoId").str()
                    ?: row.firstValue("videoId").str()
                    ?: return null
            val title = runsOf(flexColumn(row, 0)).firstOrNull()?.at("text").str() ?: return null

            val infoRuns = runsOf(flexColumn(row, 1)).plus(runsOf(flexColumn(row, 2)))
            val artists = ArrayList<String>()
            var album: String? = null
            var duration: Int? = null
            for (run in infoRuns) {
                val text = run.at("text").str()?.trim() ?: continue
                if (text.isEmpty() || text in SEPARATORS || text in TYPE_LABELS) continue
                val browseId = run.at("navigationEndpoint", "browseEndpoint", "browseId").str()
                val parsedDuration = parseDuration(text)
                when {
                    parsedDuration != null -> duration = parsedDuration
                    browseId?.startsWith("MPRE") == true -> album = text
                    browseId?.startsWith("UC") == true -> artists += text
                    browseId == null && artists.isEmpty() -> artists += text
                    browseId == null && album == null -> album = text
                }
            }
            if (duration == null) {
                val fixed = row.at("fixedColumns", 0, "musicResponsiveListItemFixedColumnRenderer", "text", "runs", 0, "text").str()
                duration = fixed?.let(::parseDuration)
            }
            val cover = tidyCoverUrl(row.firstValue("thumbnails").arr()?.lastOrNull()?.at("url").str())
            return RemoteTrack(
                providerId = videoId,
                track =
                    Track(
                        id = TrackId("ytm-$videoId"),
                        title = title,
                        artistText = artists.joinToString(", "),
                        album = album.orEmpty(),
                        durationSeconds = duration,
                        coverUrl = cover,
                        externalUrl = "$YTM_ORIGIN/watch?v=$videoId",
                        isrc = null,
                    ),
            )
        }

        fun parseDuration(text: String): Int? {
            val m = DURATION.find(text) ?: return null
            val (a, b, c) = m.destructured
            return if (c.isEmpty()) a.toInt() * 60 + b.toInt() else a.toInt() * 3600 + b.toInt() * 60 + c.toInt()
        }
    }
}
