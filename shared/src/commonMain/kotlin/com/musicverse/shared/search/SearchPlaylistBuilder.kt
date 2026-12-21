package com.musicverse.shared.search

import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.data.mapper.playlistTrackId
import com.musicverse.shared.domain.audio.PlaybackMetadata
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.domain.track.extractSpotifyTrackId
import com.musicverse.shared.domain.track.extractSpotifyTrackLink
import com.musicverse.shared.domain.track.isSafeHttpUrl

/** Maks. lagu "Terkait" di dalam playlist hasil cari (legacy `related.slice(0, 9)`). */
const val MAX_RELATED_IN_PLAYLIST = 9

private const val MAX_SLUG_LENGTH = 60
private const val UNTITLED_TRACK = "Untitled song"
private val NON_SLUG_RUN = Regex("[^a-z0-9]+")
private val SLUG_EDGE_DASHES = Regex("^-+|-+\$")

private fun songHash(
    url: String,
    title: String,
    artist: String,
): String = "$url|$title|$artist".hashCode().toUInt().toString(16)

/**
 * Padanan `buildSearchPlaylist` (`utils/searchPlaylist.ts`): membungkus hasil cari judul/tautan lagu menjadi
 * "playlist" berisi satu lagu ([PlaylistKind.SearchResult]) supaya tampil dan diputar lewat tampilan playlist yang
 * sama. [query] = masukan pengguna (kata kunci, atau tautan lagu yang sudah dinormalkan); disimpan di `url` supaya
 * "Muat ulang"/"Coba lagi" mengulang permintaan yang sama.
 *
 * - Judul: judul dari sumber (dipangkas JS); kosong -> "Untitled song" bila [query] tautan lagu, selain itu [query].
 * - URL lagu (wajib tidak kosong): tautan lagu yang diketik > `spotifyUrl` dari sumber (bila http/https) > tautan
 *   pencarian Spotify (tanpa ID lagu).
 * - Id playlist: `lagu-{idLagu}` untuk tautan, selain itu `cari-{slug}` (slug maks. 60, kosong -> `lagu`).
 * - Terkait: tanpa duplikat (kunci judul+artis) dan tanpa lagu yang sudah jadi hasil teratas; baris tanpa judul atau
 *   tanpa URL http(s) dibuang; id `r{indeksAsli}-{idLagu|track}`; maks. [MAX_RELATED_IN_PLAYLIST].
 *
 * Nilai ekspektasi tes diambil dengan menjalankan `buildSearchPlaylist` legacy di Node (`SearchPlaylistBuilderTest`).
 */
fun buildSearchPlaylist(
    query: String,
    top: PlaybackMetadata,
    related: List<PlaybackMetadata> = emptyList(),
): RemotePlaylist {
    val trackLink = extractSpotifyTrackLink(query)
    val title = top.title.trimJs().ifEmpty { if (trackLink != null) UNTITLED_TRACK else query }
    val sourceUrl = top.spotifyUrl?.takeIf { isSafeHttpUrl(it) }
    val url = trackLink ?: sourceUrl ?: "https://open.spotify.com/search/${encodeUriComponent(title)}"

    val slug =
        normalizeSearchText(query)
            .replace(NON_SLUG_RUN, "-")
            .replace(SLUG_EDGE_DASHES, "")
            .take(MAX_SLUG_LENGTH)
    val id =
        if (trackLink != null) {
            "lagu-${extractSpotifyTrackId(trackLink) ?: "track"}"
        } else {
            "cari-${slug.ifEmpty { "lagu" }}"
        }

    val topTrack =
        Track(
            // Tanpa ID Spotify (mis. hasil YouTube Music) semua lagu dulu berid "0-track" dan saling tertukar audionya.
            id =
                if (extractSpotifyTrackId(url) != null) {
                    playlistTrackId(0, url)
                } else {
                    TrackId("0-track-${songHash(url, title, top.artistText)}")
                },
            title = title,
            artistText = top.artistText,
            album = top.album,
            durationSeconds = top.durationSeconds,
            coverUrl = top.coverUrl,
            externalUrl = url,
            isrc = null,
        )

    val topKey = normalizeSearchText("$title ${top.artistText}")
    val topId = extractSpotifyTrackId(url)
    val seen = hashSetOf(topKey)
    val extra = ArrayList<Track>()
    related.forEachIndexed { index, meta ->
        val key = normalizeSearchText("${meta.title} ${meta.artistText}")
        val link = meta.spotifyUrl
        val metaId = link?.let { extractSpotifyTrackId(it) }
        val skip =
            meta.title.trimJs().isEmpty() ||
                key in seen ||
                (metaId != null && metaId == topId) ||
                !isSafeHttpUrl(link)
        if (skip) return@forEachIndexed
        seen += key
        extra +=
            Track(
                id = TrackId("r$index-${metaId ?: "track-${songHash(link.orEmpty(), meta.title, meta.artistText)}"}"),
                title = meta.title,
                artistText = meta.artistText,
                album = meta.album,
                durationSeconds = meta.durationSeconds,
                coverUrl = meta.coverUrl,
                externalUrl = link,
                isrc = null,
            )
    }

    return RemotePlaylist(
        id = id,
        url = query,
        title = if (trackLink != null) title else "Search results: $query",
        coverUrl = top.coverUrl,
        author = null,
        tracks = listOf(topTrack),
        kind = PlaylistKind.SearchResult,
        related = extra.take(MAX_RELATED_IN_PLAYLIST),
    )
}
