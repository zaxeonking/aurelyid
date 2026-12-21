package com.musicverse.shared.search

import com.musicverse.shared.home.MOODS
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.NavFeatures
import com.musicverse.shared.navigation.SearchView
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class BrowseCatalogTest {
    @Test
    fun androidTilesEndWithDownloads() {
        val tiles = localTiles(NavFeatures.Android)
        assertEquals(
            listOf("All songs", "Artists & Albums", "History", "Listening recap", "Playlist", "Downloads"),
            tiles.map { it.title },
        )
        assertEquals(AppRoute.Search(SearchView.All), tiles[0].route)
        assertEquals(AppRoute.Browse, tiles[1].route)
        assertEquals(AppRoute.Downloads, tiles.last().route)
    }

    @Test
    fun tilesWithoutDownloadsFeatureOmitDownloads() {
        val tiles = localTiles(NavFeatures(downloads = false, settings = true))
        assertEquals(5, tiles.size)
        assertTrue(tiles.none { it.route == AppRoute.Downloads })
    }

    @Test
    fun tileColorsAreOpaque() {
        assertTrue(localTiles(NavFeatures.Android).all { it.from ushr 24 == 0xFFL && it.to ushr 24 == 0xFFL })
    }

    @Test
    fun shufflePreservesElements() {
        val list = (1..30).toList()
        val out = shuffledWith(list, Random(7))
        assertEquals(list, out.sorted())
        assertNotEquals(list, out)
        assertEquals((1..30).toList(), list)
    }

    @Test
    fun shuffleOfTinyListsIsStable() {
        assertEquals(emptyList(), shuffledWith(emptyList<Int>(), Random(1)))
        assertEquals(listOf(5), shuffledWith(listOf(5), Random(1)))
    }

    @Test
    fun surpriseMoodComesFromCatalogAndToastUsesTypographicQuotes() {
        repeat(20) { assertTrue(pickSurpriseMood(Random(it)) in MOODS) }
        assertEquals("Playing mood \u201CHeartbroken\u201D", surpriseToast(MOODS.first { it.id == "galau" }))
    }
}
