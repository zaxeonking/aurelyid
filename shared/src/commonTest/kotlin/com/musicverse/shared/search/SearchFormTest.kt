package com.musicverse.shared.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Ekspektasi dari membaca `PlaylistImportForm.tsx` (BELUM dibandingkan lewat eksekusi). */
class SearchFormTest {
    private val track = "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC?si=abc"
    private val playlist = "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M"

    @Test
    fun emptyTextKeepsModeForMessage() {
        assertEquals(SubmitPlan.Empty(SearchMode.Artist), planSubmit("   ", SearchMode.Artist))
        assertEquals(SubmitPlan.Empty(SearchMode.Track), planSubmit("", SearchMode.Track))
    }

    @Test
    fun titleInArtistModeSearchesArtistsWithTrimmedQuery() {
        assertEquals(SubmitPlan.SearchArtist("tulus"), planSubmit("  tulus ", SearchMode.Artist))
    }

    @Test
    fun titleInTrackModeLoads() {
        assertEquals(SubmitPlan.Load(false), planSubmit("manusia", SearchMode.Track))
    }

    @Test
    fun linksInArtistModeSwitchToTrack() {
        assertEquals(SubmitPlan.Load(true), planSubmit(track, SearchMode.Artist))
        assertEquals(SubmitPlan.Load(true), planSubmit(playlist, SearchMode.Artist))
        assertEquals(SubmitPlan.Load(false), planSubmit(track, SearchMode.Track))
    }

    @Test
    fun labelFollowsInputKindThenMode() {
        assertEquals(SubmitLabel.LoadPlaylist, submitLabel(playlist, SearchMode.Track))
        assertEquals(SubmitLabel.LoadTrack, submitLabel(track, SearchMode.Artist))
        assertEquals(SubmitLabel.SearchArtist, submitLabel("tulus", SearchMode.Artist))
        assertEquals(SubmitLabel.SearchTrack, submitLabel("tulus", SearchMode.Track))
        assertEquals(SubmitLabel.SearchTrack, submitLabel("", SearchMode.Track))
        assertEquals(SubmitLabel.SearchArtist, submitLabel("", SearchMode.Artist))
    }

    @Test
    fun liveArtistQueryRules() {
        assertEquals("tu", liveArtistQuery(" tu ", SearchMode.Artist, ""))
        assertNull(liveArtistQuery("t", SearchMode.Artist, ""))
        assertNull(liveArtistQuery("tulus", SearchMode.Track, ""))
        assertNull(liveArtistQuery("tulus", SearchMode.Artist, "tulus"))
        assertNull(liveArtistQuery(track, SearchMode.Artist, ""))
        assertNull(liveArtistQuery("   ", SearchMode.Artist, ""))
    }

    @Test
    fun liveSearchQueryRules() {
        assertEquals("raditya", liveSearchQuery(" raditya ", ""))
        assertNull(liveSearchQuery("r", ""))
        assertNull(liveSearchQuery("raditya", "raditya"))
        assertNull(liveSearchQuery(track, ""))
        assertNull(liveSearchQuery("   ", ""))
    }
}
