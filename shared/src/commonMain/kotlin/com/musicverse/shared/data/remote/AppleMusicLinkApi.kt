package com.musicverse.shared.data.remote

import com.musicverse.shared.animatedcover.AppleTokenProvider
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.AppleKind
import com.musicverse.shared.domain.track.ImportLink
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.sync.remote.arr
import com.musicverse.shared.sync.remote.at
import com.musicverse.shared.sync.remote.int
import com.musicverse.shared.sync.remote.parseJsonOrNull
import com.musicverse.shared.sync.remote.str
import kotlinx.serialization.json.JsonElement

/** Kode galat: tautan benar tetapi isinya tak bisa dibuka (pribadi, dihapus, tak ada di negara itu). */
const val LINK_UNAVAILABLE = "link_unavailable"

private const val API_BASE = "https://amp-api.music.apple.com"
private const val WEB_ORIGIN = "https://music.apple.com"
private const val TIMEOUT_MS = 15_000L
private const val PAGE_SIZE = 100
private const val MAX_TRACKS = 1_000
private const val MAX_ARTIST_TRACKS = 200
private const val MAX_PAGES = 40
private const val COVER_SIZE = 600

/**
 * Impor lewat tautan Apple Music (playlist, album, artis, lagu) dari katalog publik `amp-api.music.apple.com`,
 * dengan token pengembang pemutar web (lihat [AppleTokenProvider]; tanpa akun, tanpa login). Jalur tidak resmi:
 * bila Apple mengubah halamannya, hasilnya galat dan fitur lain tidak terpengaruh. Artis = lagu teratas
 * (`view/top-songs`, maks. [MAX_ARTIST_TRACKS]). **[?] Belum diuji terhadap respons langsung**; hanya parser murni.
 */
class AppleMusicLinkApi(
    private val http: ApiHttp,
    private val tokens: AppleTokenProvider,
    private val defaultStorefront: String = "us",
) {
    suspend fun fetch(link: ImportLink.Apple): AppResult<RemotePlaylist> {
        val storefront = link.storefront ?: defaultStorefront
        val id = encodeUriComponent(link.id)
        val base = "/v1/catalog/$storefront"
        return when (link.kind) {
            AppleKind.Playlist -> collection(link, "$base/playlists/$id", "$base/playlists/$id/tracks?limit=$PAGE_SIZE", MAX_TRACKS)
            AppleKind.Album -> collection(link, "$base/albums/$id", "$base/albums/$id/tracks?limit=$PAGE_SIZE", MAX_TRACKS)
            AppleKind.Artist -> collection(link, "$base/artists/$id", "$base/artists/$id/view/top-songs", MAX_ARTIST_TRACKS)
            AppleKind.Song -> song(link, "$base/songs/$id")
        }
    }

    private suspend fun collection(
        link: ImportLink.Apple,
        metaPath: String,
        tracksPath: String,
        limit: Int,
    ): AppResult<RemotePlaylist> {
        val meta =
            when (val r = getJson(metaPath)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val item = meta.at("data", 0) ?: return Outcome.Err(MvError.BadResponse(LINK_UNAVAILABLE))
        val tracks =
            when (val r = allTracks(tracksPath, limit)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        if (tracks.isEmpty()) return Outcome.Err(MvError.BadResponse(LINK_UNAVAILABLE))
        return Outcome.Ok(playlistOf(link, item, tracks))
    }

    private suspend fun song(
        link: ImportLink.Apple,
        path: String,
    ): AppResult<RemotePlaylist> {
        val json =
            when (val r = getJson(path)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        val item = json.at("data", 0) ?: return Outcome.Err(MvError.BadResponse(LINK_UNAVAILABLE))
        val track = parseTrack(item) ?: return Outcome.Err(MvError.BadResponse(LINK_UNAVAILABLE))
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

    private suspend fun allTracks(
        firstPath: String,
        limit: Int,
    ): AppResult<List<Track>> {
        val out = ArrayList<Track>()
        val seen = HashSet<String>()
        val visited = HashSet<String>()
        var next: String? = firstPath
        var pages = 0
        while (next != null && pages++ < MAX_PAGES && out.size < limit) {
            if (!visited.add(next)) break
            val page =
                when (val r = getJson(next)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> return if (out.isEmpty()) r else Outcome.Ok(out)
                }
            for (row in page.at("data").arr().orEmpty()) {
                val track = parseTrack(row) ?: continue
                if (seen.add(track.id.value) && out.size < limit) out += track
            }
            next = page.at("next").str()?.takeIf { it.startsWith("/v1/") }
        }
        return Outcome.Ok(out)
    }

    private suspend fun getJson(path: String): AppResult<JsonElement> {
        var last: AppResult<JsonElement> = Outcome.Err(MvError.BadResponse("apple_token"))
        for (attempt in 0..1) {
            val token = tokens.token(forceRefresh = attempt == 1) ?: return Outcome.Err(MvError.BadResponse("apple_token"))
            val headers =
                mapOf(
                    "Authorization" to "Bearer $token",
                    "Origin" to WEB_ORIGIN,
                    "Accept" to "application/json",
                )
            val text =
                when (val r = http.getText("$API_BASE$path", TIMEOUT_MS, headers)) {
                    is Outcome.Ok -> r.value
                    is Outcome.Err -> {
                        last = r
                        // Token ditolak: ambil ulang SEKALI; galat lain langsung dikembalikan.
                        val status = httpStatusOf(r.error)
                        if (status in setOf(401, 403) && attempt == 0) continue
                        return if (status in setOf(400, 404)) Outcome.Err(MvError.BadResponse(LINK_UNAVAILABLE)) else r
                    }
                }
            return parseJsonOrNull(text)?.let { Outcome.Ok(it) } ?: Outcome.Err(MvError.BadResponse("not_json"))
        }
        return last
    }

    internal companion object {
        /** Templat sampul Apple (`.../{w}x{h}bb.jpg`, `{c}`, `{f}`) -> URL nyata; null bila kosong. */
        fun artworkUrl(artwork: JsonElement?): String? {
            val template = artwork.at("url").str()?.takeIf { it.isNotBlank() } ?: return null
            return template
                .replace("{w}", COVER_SIZE.toString())
                .replace("{h}", COVER_SIZE.toString())
                .replace("{c}", "bb")
                .replace("{f}", "jpg")
        }

        /** Satu baris katalog (`songs` / `music-videos`) -> [Track]; null bila tanpa ID atau nama. */
        fun parseTrack(row: JsonElement): Track? {
            val id = row.at("id").str()?.takeIf { it.isNotBlank() } ?: return null
            val attrs = row.at("attributes") ?: return null
            val title = attrs.at("name").str()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return Track(
                id = TrackId("apple-$id"),
                title = title,
                artistText = attrs.at("artistName").str()?.trim().orEmpty(),
                album = attrs.at("albumName").str()?.trim().orEmpty(),
                durationSeconds = attrs.at("durationInMillis").int()?.let { it / 1000 },
                coverUrl = artworkUrl(attrs.at("artwork")),
                // Koleksi/unduhan butuh externalUrl tidak kosong: bila katalog tak memberi `url`, bentuk tautan lagu standar.
                externalUrl = attrs.at("url").str()?.takeIf { it.startsWith("https://") } ?: "https://music.apple.com/us/song/$id",
                isrc = attrs.at("isrc").str()?.takeIf { it.isNotBlank() },
            )
        }

        fun playlistOf(
            link: ImportLink.Apple,
            item: JsonElement,
            tracks: List<Track>,
        ): RemotePlaylist {
            val attrs = item.at("attributes")
            val title = attrs.at("name").str()?.trim()?.takeIf { it.isNotEmpty() } ?: tracks.first().album.ifBlank { link.normalizedUrl }
            val author = (attrs.at("curatorName").str() ?: attrs.at("artistName").str())?.trim()?.takeIf { it.isNotEmpty() }
            val cover = artworkUrl(attrs.at("artwork")) ?: tracks.firstNotNullOfOrNull { it.coverUrl }
            return RemotePlaylist(
                id = link.key,
                url = link.normalizedUrl,
                title = title,
                coverUrl = cover,
                author = author,
                tracks = tracks,
                kind = PlaylistKind.Remote,
                related = emptyList(),
            )
        }
    }
}
