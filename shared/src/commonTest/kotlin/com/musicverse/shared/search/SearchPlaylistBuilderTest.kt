package com.musicverse.shared.search

import com.musicverse.shared.domain.audio.PlaybackMetadata
import com.musicverse.shared.domain.playlist.PlaylistKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Nilai ekspektasi diambil dengan MENJALANKAN `buildSearchPlaylist` legacy (`utils/searchPlaylist.ts`) di Node 22
 * (`--experimental-strip-types`) dengan masukan yang sama (21.3). Durasi legacy "3:45" = 225 dtk, "2:00" = 120 dtk.
 */
class SearchPlaylistBuilderTest {
    private fun top(
        title: String = "Hati-Hati di Jalan",
        spotifyUrl: String? = "https://open.spotify.com/track/ABC123",
    ) = PlaybackMetadata(
        title = title,
        artistText = "Tulus",
        album = "Manusia",
        durationSeconds = 225,
        year = null,
        coverUrl = "https://img/x.jpg",
        spotifyUrl = spotifyUrl,
    )

    private fun rel(
        title: String,
        artist: String,
        id: String?,
        url: String? = id?.let { "https://open.spotify.com/track/$it" },
    ) = PlaybackMetadata(
        title = title,
        artistText = artist,
        album = "A",
        durationSeconds = 120,
        year = null,
        coverUrl = id?.let { "https://img/$it" },
        spotifyUrl = url,
    )

    @Test
    fun titleSearchWrapsTopResultAndFiltersRelated() {
        val out =
            buildSearchPlaylist(
                "hati hati di jalan",
                top(title = "  Hati-Hati di Jalan  "),
                listOf(
                    rel("Hati-Hati di Jalan", "Tulus", "ABC123"), // kunci sama dengan hasil teratas
                    rel("Lain Judul", "Tulus", "ABC123"), // id lagu sama dengan hasil teratas
                    rel("Monokrom", "Tulus", "MON1"),
                    rel("MONOKROM", "tulus", "MON2"), // duplikat (kunci dinormalkan)
                    rel("", "X", "EMP1"), // tanpa judul
                    rel("Unsafe", "X", null, url = "ftp://x/y"), // bukan http(s)
                    rel("Gajah", "Tulus", "GAJ1"),
                ),
            )
        assertEquals("cari-hati-hati-di-jalan", out.id)
        assertEquals("hati hati di jalan", out.url)
        assertEquals("Search results: hati hati di jalan", out.title)
        assertEquals("https://img/x.jpg", out.coverUrl)
        assertEquals(PlaylistKind.SearchResult, out.kind)
        assertEquals(1, out.tracks.size)
        val t = out.tracks[0]
        assertEquals("0-ABC123", t.id.value)
        assertEquals("Hati-Hati di Jalan", t.title)
        assertEquals("Tulus", t.artistText)
        assertEquals("Manusia", t.album)
        assertEquals(225, t.durationSeconds)
        assertEquals("https://open.spotify.com/track/ABC123", t.externalUrl)
        assertEquals(listOf("r2-MON1", "r6-GAJ1"), out.related.map { it.id.value })
        assertEquals(listOf("Monokrom", "Gajah"), out.related.map { it.title })
        assertEquals("https://open.spotify.com/track/GAJ1", out.related[1].externalUrl)
    }

    @Test
    fun trackLinkKeepsSourceTitleAndUsesLinkId() {
        val link = "https://open.spotify.com/track/XYZ789"
        val out = buildSearchPlaylist(link, top(title = "Lagu Link", spotifyUrl = link))
        assertEquals("lagu-XYZ789", out.id)
        assertEquals(link, out.url)
        assertEquals("Lagu Link", out.title)
        assertEquals("0-XYZ789", out.tracks[0].id.value)
        assertEquals(link, out.tracks[0].externalUrl)
        assertTrue(out.related.isEmpty())
    }

    @Test
    fun blankTitleWithTrackLinkBecomesUntitled() {
        val link = "https://open.spotify.com/track/QQQ"
        val out = buildSearchPlaylist(link, top(title = "   ", spotifyUrl = null))
        assertEquals("lagu-QQQ", out.id)
        assertEquals("Untitled song", out.title)
        assertEquals("Untitled song", out.tracks[0].title)
        assertEquals("0-QQQ", out.tracks[0].id.value)
        assertEquals(link, out.tracks[0].externalUrl)
    }

    @Test
    fun unusableSourceUrlFallsBackToSpotifySearchLink() {
        val out = buildSearchPlaylist("cari ini", top(title = "Judul Ü & spasi", spotifyUrl = "not a url"))
        assertEquals("cari-cari-ini", out.id)
        assertTrue(out.tracks[0].id.value.startsWith("0-track-"))
        assertEquals("https://open.spotify.com/search/Judul%20%C3%9C%20%26%20spasi", out.tracks[0].externalUrl)
    }

    @Test
    fun sourceUrlWithoutTrackIdIsKeptButGivesGenericTrackId() {
        val out = buildSearchPlaylist("x y", top(spotifyUrl = "https://example.com/song"))
        assertEquals("cari-x-y", out.id)
        assertTrue(out.tracks[0].id.value.startsWith("0-track-"))
        assertEquals("https://example.com/song", out.tracks[0].externalUrl)
    }

    @Test
    fun slugRules() {
        assertEquals("cari-lagu", buildSearchPlaylist("!!!", top(spotifyUrl = null)).id)
        assertEquals("cari-eclair-cafe", buildSearchPlaylist("  Éclair --  Café!! ", top()).id)
        val long = buildSearchPlaylist("A".repeat(30) + " " + "b".repeat(40), top())
        assertEquals("cari-" + "a".repeat(30) + "-" + "b".repeat(29), long.id)
    }

    @Test
    fun titleAndUrlKeepTheRawQuery() {
        val query = "  Éclair --  Café!! "
        val out = buildSearchPlaylist(query, top())
        assertEquals(query, out.url)
        assertEquals("Search results: $query", out.title)
    }

    @Test
    fun relatedIsCappedAtNineKeepingOriginalIndexInIds() {
        val metas = (0 until 12).map { rel("Song $it", "Art $it", "ID$it") }
        val out = buildSearchPlaylist("many", top(), metas)
        assertEquals((0 until 9).map { "r$it-ID$it" }, out.related.map { it.id.value })
    }
}
