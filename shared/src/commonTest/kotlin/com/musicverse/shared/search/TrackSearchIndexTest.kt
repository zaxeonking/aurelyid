package com.musicverse.shared.search

import kotlin.test.Test
import kotlin.test.assertEquals

/** Ekspektasi dari salinan harfiah `buildSearchIndex`/`filterSearchIndex` legacy di Node (`21-5-golden.mjs`). */
class TrackSearchIndexTest {
    private val tracks =
        listOf(
            searchTrack("a", "Hati-Hati di Jalan", "Tulus", "Manusia"),
            searchTrack("b", "Sewindu", "Tulus", "Gajah"),
            searchTrack("c", "Café Rindu", "Raisa, Hindia", "Album Cafe"),
            searchTrack("d", "Rindu", "Hindia", "Menari"),
        )

    private fun indexes(
        query: String,
        includeAlbum: Boolean = true,
    ) = filterSearchIndex(buildSearchIndex(tracks, includeAlbum), query).map { it.index }

    @Test
    fun matchesTitleArtistAndAlbum() {
        assertEquals(listOf(2, 3), indexes("rindu"))
        assertEquals(listOf(0), indexes("tulus jalan"))
        assertEquals(listOf(2), indexes("RAISA hindia"))
    }

    @Test
    fun accentsAreIgnored() {
        assertEquals(listOf(2), indexes("cafe", includeAlbum = false))
    }

    @Test
    fun albumIsSearchedOnlyWhenIncluded() {
        assertEquals(emptyList(), indexes("gajah", includeAlbum = false))
        assertEquals(listOf(1), indexes("gajah"))
    }

    @Test
    fun blankQueryKeepsEverythingWithOriginalIndexes() {
        assertEquals(listOf(0, 1, 2, 3), indexes("  "))
        assertEquals(listOf(0, 1, 2, 3), indexes(""))
    }
}
