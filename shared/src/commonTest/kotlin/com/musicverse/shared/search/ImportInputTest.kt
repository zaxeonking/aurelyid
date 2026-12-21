package com.musicverse.shared.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Nilai ekspektasi diambil dengan menjalankan `classifyImportInput`/`getLiveLoadTarget` legacy di Node (21 §5). */
class ImportInputTest {
    private val trackId = "4uLU6hMCjMI75M1A2tKUQC"
    private val playlistId = "37i9dQZF1DXcBWIGoYBM5M"

    @Test
    fun blankIsEmpty() {
        assertEquals(ImportInput.Empty, classifyImportInput(""))
        assertEquals(ImportInput.Empty, classifyImportInput("  \t\u00A0\uFEFF "))
    }

    @Test
    fun plainTextIsTitleSearch() {
        assertEquals(ImportInput.Search("hati hati di jalan"), classifyImportInput("  hati hati di jalan "))
        // Tanpa skema dan bukan open.spotify.com/: tetap judul walau mirip tautan.
        val bare = "spotify.com/track/$trackId"
        assertEquals(ImportInput.Search(bare), classifyImportInput(bare))
    }

    @Test
    fun queryIsCutAt200Units() {
        val long = "a".repeat(250)
        assertEquals(ImportInput.Search("a".repeat(200)), classifyImportInput(long))
    }

    @Test
    fun spotifyTrackLinksAreNormalised() {
        val want = ImportInput.Track("https://open.spotify.com/track/$trackId")
        assertEquals(want, classifyImportInput("https://open.spotify.com/track/$trackId?si=abc"))
        assertEquals(want, classifyImportInput("https://open.spotify.com/intl-id/track/$trackId"))
        assertEquals(want, classifyImportInput("https://open.spotify.com/embed/track/$trackId"))
        assertEquals(want, classifyImportInput("spotify:track:$trackId"))
        assertEquals(want, classifyImportInput("open.spotify.com/track/$trackId"))
    }

    @Test
    fun wwwHostIsNotATrackLinkInLegacy() {
        // Legacy: awalan `www.` lolos sebagai "tautan", tetapi host harus persis open.spotify.com untuk jadi lagu.
        assertEquals(ImportInput.Playlist, classifyImportInput("www.open.spotify.com/track/$trackId"))
        assertNull(liveLoadTarget("www.open.spotify.com/track/$trackId"))
    }

    @Test
    fun otherLinksAreTreatedAsPlaylist() {
        assertEquals(ImportInput.Playlist, classifyImportInput("https://open.spotify.com/playlist/$playlistId"))
        assertEquals(ImportInput.Playlist, classifyImportInput("spotify:playlist:$playlistId"))
        assertEquals(ImportInput.Playlist, classifyImportInput("https://example.com/x"))
        assertEquals(ImportInput.Playlist, classifyImportInput("https://open.spotify.com/album/$playlistId"))
    }

    @Test
    fun kindMapping() {
        assertNull(ImportInput.Empty.kindOrNull())
        assertEquals(SearchInputKind.Track, ImportInput.Track("u").kindOrNull())
        assertEquals(SearchInputKind.Playlist, ImportInput.Playlist.kindOrNull())
        assertEquals(SearchInputKind.Search, ImportInput.Search("q").kindOrNull())
    }

    @Test
    fun liveLoadWaitsForThreeLetters() {
        assertNull(liveLoadTarget(""))
        assertNull(liveLoadTarget("ab"))
        assertEquals("abc", liveLoadTarget("abc"))
        assertEquals("abc", liveLoadTarget("  abc  "))
    }

    @Test
    fun liveLoadTrackUsesNormalisedUrl() {
        assertEquals(
            "https://open.spotify.com/track/$trackId",
            liveLoadTarget("https://open.spotify.com/track/$trackId?si=1"),
        )
    }

    @Test
    fun liveLoadPlaylistOnlyWhenValid() {
        val url = "https://open.spotify.com/playlist/$playlistId"
        assertEquals(url, liveLoadTarget("  $url  "))
        assertEquals("spotify:playlist:$playlistId", liveLoadTarget("spotify:playlist:$playlistId"))
        assertNull(liveLoadTarget("https://open.spotify.com/playlist/"))
        assertNull(liveLoadTarget("https://example.com/x"))
        assertNull(liveLoadTarget("https://open.spotify.com/playlist/short"))
    }
}
