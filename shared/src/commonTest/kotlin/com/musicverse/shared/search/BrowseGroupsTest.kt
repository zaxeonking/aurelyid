package com.musicverse.shared.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Ekspektasi dari salinan harfiah `group()` di `BrowsePage.tsx` legacy, dijalankan di Node (`21-5-golden.mjs`). */
class BrowseGroupsTest {
    private val tracks =
        listOf(
            searchTrack("1", "a", "Tulus", "Manusia"),
            searchTrack("2", "b", "tulus, Raisa", "manusia"),
            searchTrack("3", "c", "Raisa", ""),
            searchTrack("4", "d", "hindia", "Menari"),
            searchTrack("5", "e", "Éka, eka", " Menari "),
            searchTrack("6", "f", "Zed", "Alpha"),
            searchTrack("7", "g", "abe", "alpha"),
            searchTrack("8", "h", "Abe", "Beta"),
        )

    private fun render(groups: List<BrowseGroup>) = groups.map { g -> "${g.name}=${g.tracks.joinToString("") { it.id.value }}" }

    @Test
    fun groupsByArtistMostTracksFirstThenName() {
        assertEquals(
            listOf("abe=78", "Raisa=23", "Tulus=12", "eka=5", "Éka=5", "hindia=4", "Zed=6"),
            render(groupBrowse(tracks, BrowseTab.Artist)),
        )
    }

    @Test
    fun groupsByAlbumSkippingEmptyAlbums() {
        assertEquals(
            listOf("Alpha=67", "Manusia=12", "Menari=45", "Beta=8"),
            render(groupBrowse(tracks, BrowseTab.Album)),
        )
    }

    @Test
    fun activeGroupAndFilterIgnoreCase() {
        val groups = groupBrowse(tracks, BrowseTab.Artist)
        assertEquals("Raisa", activeBrowseGroup(groups, "  RAISA ")?.name)
        assertNull(activeBrowseGroup(groups, "tidak ada"))
        assertNull(activeBrowseGroup(groups, null))
        assertNull(activeBrowseGroup(groups, ""))
        assertEquals(listOf("Raisa"), filterBrowseGroups(groups, " rai ").map { it.name })
        assertEquals(groups, filterBrowseGroups(groups, "  "))
    }

    @Test
    fun tabFromKeyDefaultsToArtist() {
        assertEquals(BrowseTab.Album, BrowseTab.fromKey("album"))
        assertEquals(BrowseTab.Artist, BrowseTab.fromKey("artist"))
        assertEquals(BrowseTab.Artist, BrowseTab.fromKey(null))
        assertEquals(BrowseTab.Artist, BrowseTab.fromKey("lain"))
    }

    @Test
    fun deviceTracksAreDeduplicatedBySavedThenMineThenLog() {
        val sp = "https://open.spotify.com/track/"
        val saved = listOf(listOf(searchTrack("s1", "Sewindu", "Tulus", url = sp + "AAA")))
        val mine = listOf(listOf(searchTrack("m1", "Sewindu", "Tulus", url = sp + "AAA"), searchTrack("m2", "Lain", "Raisa")))
        val log = listOf(searchTrack("l1", "  LAIN ", "raisa"), searchTrack("l2", "Baru", "Noah"))
        assertEquals(listOf("s1", "m2", "l2"), collectBrowseTracks(saved, mine, log).map { it.id.value })
    }
}
