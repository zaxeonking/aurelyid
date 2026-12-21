package com.musicverse.shared.sync.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.remote.ApiHttp
import com.musicverse.shared.data.remote.LINK_UNAVAILABLE
import com.musicverse.shared.data.remote.httpStatusOf
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.ImportLink
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.domain.track.YoutubeKind
import com.musicverse.shared.sync.RemoteTrack
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private const val BASE = "$YTM_ORIGIN/youtubei/v1"
private const val TIMEOUT_MS = 15_000L
private const val MAX_CONTINUATIONS = 30
private val PLAYLIST_TOKEN: (JsonElement) -> String? = { YoutubeMusicLibraryProvider.playlistContinuationToken(it) }
private val PLAIN_TOKEN: (JsonElement) -> String? = { YoutubeMusicLibraryProvider.continuationToken(it) }
private const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/129.0.0.0 Safari/537.36"

/**
 * Impor lewat tautan YouTube Music / YouTube (playlist, album, artis, lagu) lewat `youtubei` TANPA login: halaman
 * publik tidak butuh cookie. Memakai ulang parser [YoutubeMusicLibraryProvider] (bentuk respons sama), jadi lagu
 * yang dihasilkan identik dengan impor dari akun (`ytm-{videoId}`). Playlist pribadi/dihapus = [LINK_UNAVAILABLE].
 * Artis: rak "Songs" lewat tautan "lihat semua" bila ada, selain itu lagu yang tampil di halaman artis.
 * **[?] Belum diuji terhadap respons langsung**; hanya terhadap JSON sintetis (sama seperti penyedia akunnya).
 */
class YoutubeMusicLinkApi(
    private val http: ApiHttp,
    private val clientVersion: String = "1.20260222.01.00",
) {
    suspend fun fetch(link: ImportLink.Youtube): AppResult<RemotePlaylist> =
        when (link.kind) {
            YoutubeKind.Playlist -> listing(link, "VL${link.id}", { YoutubeMusicLibraryProvider.parsePlaylistTracks(it) }, playlistPaging = true)
            YoutubeKind.Album -> listing(link, link.id, { YoutubeMusicLibraryProvider.parseAlbumTracks(it) }, playlistPaging = false)
            YoutubeKind.Artist -> artist(link)
            YoutubeKind.Song -> song(link)
        }

    private suspend fun listing(
        link: ImportLink.Youtube,
        browseId: String,
        parse: (JsonElement) -> List<RemoteTrack>,
        playlistPaging: Boolean,
    ): AppResult<RemotePlaylist> {
        val pages =
            when (val r = browseAll(browseId, if (playlistPaging) PLAYLIST_TOKEN else PLAIN_TOKEN)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val tracks = pages.flatMap(parse).distinctBy { it.providerId }.map { it.track }
        if (tracks.isEmpty()) return Outcome.Err(MvError.BadResponse(LINK_UNAVAILABLE))
        return Outcome.Ok(playlistOf(link, pages.first(), tracks))
    }

    private suspend fun artist(link: ImportLink.Youtube): AppResult<RemotePlaylist> {
        val first =
            when (val r = call("browse", buildJsonObject { put("browseId", link.id) })) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val seeAll = seeAllSongsBrowseId(first)
        val viaSeeAll =
            if (seeAll == null) {
                emptyList()
            } else {
                val pages = (browseAll(seeAll, PLAYLIST_TOKEN) as? Outcome.Ok)?.value.orEmpty()
                pages.flatMap { YoutubeMusicLibraryProvider.parsePlaylistTracks(it) }
            }
        val tracks = viaSeeAll.ifEmpty { YoutubeMusicLibraryProvider.parseTracks(first) }
        val songs = tracks.distinctBy { it.providerId }.map { it.track }
        if (songs.isEmpty()) return Outcome.Err(MvError.BadResponse(LINK_UNAVAILABLE))
        return Outcome.Ok(playlistOf(link, first, songs))
    }

    private suspend fun song(link: ImportLink.Youtube): AppResult<RemotePlaylist> {
        val page =
            when (val r = call("next", buildJsonObject { put("videoId", link.id) })) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val track = parseNextTrack(page, link.id) ?: return Outcome.Err(MvError.BadResponse(LINK_UNAVAILABLE))
        return Outcome.Ok(
            RemotePlaylist(
                id = link.key,
                url = link.normalizedUrl,
                title = track.title,
                coverUrl = track.coverUrl,
                author = track.artistText.ifBlank { null },
                tracks = listOf(track),
                kind = PlaylistKind.Remote,
                related = emptyList(),
            ),
        )
    }

    /**
     * `videoId` lagu pertama untuk [query] (judul + artis) dari pencarian YouTube Music berfilter "Songs"; null bila
     * tak ada/gagal. **[?]** Parameter filter dan bentuk respons belum diuji terhadap respons langsung (hanya JSON sintetis).
     */
    suspend fun findSongId(query: String): String? {
        val page = (call("search", buildJsonObject { put("query", query); put("params", SONGS_FILTER) }) as? Outcome.Ok)?.value ?: return null
        return parseSearchVideoId(page)
    }

    /**
     * Lagu terkait [videoId]: antrean radio YouTube Music (`next` dengan `RDAMVM<videoId>`), lagu itu sendiri dibuang.
     * Kosong bila gagal. **[?]** Belum diuji terhadap respons langsung.
     */
    suspend fun relatedTo(videoId: String): List<Track> {
        val page =
            (call("next", buildJsonObject { put("videoId", videoId); put("playlistId", "RDAMVM$videoId") }) as? Outcome.Ok)?.value
                ?: return emptyList()
        return parseNextTracks(page).filter { it.id.value != "ytm-$videoId" }
    }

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
        val headers =
            mapOf(
                "Origin" to YTM_ORIGIN,
                "X-Origin" to YTM_ORIGIN,
                "Referer" to "$YTM_ORIGIN/",
                "User-Agent" to USER_AGENT,
                "Accept" to "application/json",
            )
        val text =
            when (val r = http.postJson("$BASE/$endpoint?prettyPrint=false$query", JsonObject(body + ("context" to context())).toString(), TIMEOUT_MS, headers)) {
                is Outcome.Ok -> r.value
                is Outcome.Err ->
                    // Playlist pribadi/dihapus: YouTube menjawab 400/404; bukan gangguan jaringan.
                    return if (httpStatusOf(r.error) in setOf(400, 404)) Outcome.Err(MvError.BadResponse(LINK_UNAVAILABLE)) else r
            }
        return parseJsonOrNull(text)?.let { Outcome.Ok(it) } ?: Outcome.Err(MvError.BadResponse("not_json"))
    }

    private suspend fun browseAll(
        browseId: String,
        tokenOf: (JsonElement) -> String?,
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
                    // Halaman lanjutan gagal: pakai yang sudah didapat (lebih baik sebagian daripada gagal total).
                    is Outcome.Err -> return Outcome.Ok(pages)
                }
            pages += page
        }
        return Outcome.Ok(pages)
    }

    internal companion object {
        /** Judul, pembuat, dan sampul dari kepala halaman (playlist/album/artis); kosong bila tak ada. */
        fun parseHeader(page: JsonElement): Triple<String?, String?, String?> {
            val header =
                page.firstValue("musicResponsiveHeaderRenderer")
                    ?: page.firstValue("musicDetailHeaderRenderer")
                    ?: page.firstValue("musicImmersiveHeaderRenderer")
                    ?: page.firstValue("musicVisualHeaderRenderer")
                    ?: return Triple(null, null, null)
            val title = header.at("title", "runs", 0, "text").str()?.trim()?.takeIf { it.isNotEmpty() }
            val author =
                header.at("straplineTextOne", "runs", 0, "text").str()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: header
                        .at("subtitle", "runs")
                        .arr()
                        .orEmpty()
                        .filter { it.at("navigationEndpoint", "browseEndpoint", "browseId").str()?.startsWith("UC") == true }
                        .mapNotNull { it.at("text").str()?.trim()?.takeIf(String::isNotEmpty) }
                        .distinct()
                        .joinToString(", ")
                        .takeIf { it.isNotEmpty() }
            val cover = tidyCoverUrl(header.firstValue("thumbnails").arr()?.lastOrNull()?.at("url").str())
            return Triple(title, author, cover)
        }

        fun playlistOf(
            link: ImportLink.Youtube,
            firstPage: JsonElement,
            tracks: List<Track>,
        ): RemotePlaylist {
            val (title, author, cover) = parseHeader(firstPage)
            return RemotePlaylist(
                id = link.key,
                url = link.normalizedUrl,
                title = title ?: tracks.first().album.ifBlank { tracks.first().title },
                coverUrl = cover ?: tracks.firstNotNullOfOrNull { it.coverUrl?.takeIf(String::isNotBlank) },
                author = author,
                tracks = tracks,
                kind = PlaylistKind.Remote,
                related = emptyList(),
            )
        }

        /** Tautan "lihat semua" rak lagu di halaman artis: `bottomEndpoint` -> `browseId` berawalan `VL`. */
        fun seeAllSongsBrowseId(page: JsonElement): String? =
            page.collect("bottomEndpoint").firstNotNullOfOrNull {
                it.at("browseEndpoint", "browseId").str()?.takeIf { id -> id.startsWith("VL") }
            }

        /** Filter pencarian "Songs" YouTube Music (nilai `params` yang dipakai klien web). */
        const val SONGS_FILTER = "EgWKAQIIAWoMEA4QChADEAQQCRAF"

        /** `videoId` hasil pertama yang punya `watchEndpoint` (lagu/video), atau null. */
        fun parseSearchVideoId(page: JsonElement): String? =
            page.collect("watchEndpoint").firstNotNullOfOrNull { it.at("videoId").str()?.takeIf(String::isNotBlank) }

        /** Semua lagu di panel antrean respons `next` (urutan dokumen, duplikat `videoId` dibuang). */
        fun parseNextTracks(page: JsonElement): List<Track> =
            page
                .collect("playlistPanelVideoRenderer")
                .mapNotNull { it.at("videoId").str()?.takeIf(String::isNotBlank) }
                .distinct()
                .mapNotNull { id -> parseNextTrack(page, id) }

        /** Satu lagu dari respons `next` (panel antrean): baris `playlistPanelVideoRenderer` dengan [videoId] yang diminta. */
        fun parseNextTrack(
            page: JsonElement,
            videoId: String,
        ): Track? {
            val row =
                page.collect("playlistPanelVideoRenderer").firstOrNull { it.at("videoId").str() == videoId }
                    ?: page.firstValue("playlistPanelVideoRenderer")
                    ?: return null
            val title = row.at("title", "runs", 0, "text").str()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val runs = row.at("longBylineText", "runs").arr().orEmpty().ifEmpty { row.at("shortBylineText", "runs").arr().orEmpty() }
            val artists = ArrayList<String>()
            var album: String? = null
            for (run in runs) {
                val text = run.at("text").str()?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                val browseId = run.at("navigationEndpoint", "browseEndpoint", "browseId").str()
                when {
                    browseId?.startsWith("MPRE") == true -> album = text
                    browseId?.startsWith("UC") == true -> artists += text
                }
            }
            val duration = row.at("lengthText", "runs", 0, "text").str()?.let { YoutubeMusicLibraryProvider.parseDuration(it) }
            val cover = tidyCoverUrl(row.at("thumbnail", "thumbnails").arr()?.lastOrNull()?.at("url").str())
            return Track(
                id = TrackId("ytm-$videoId"),
                title = title,
                artistText = artists.distinct().joinToString(", "),
                album = album.orEmpty(),
                durationSeconds = duration,
                coverUrl = cover,
                externalUrl = "$YTM_ORIGIN/watch?v=$videoId",
                isrc = null,
            )
        }
    }
}
