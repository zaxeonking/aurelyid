package com.musicverse.shared.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeCatalogTest {
    @Test
    fun thirteenMoodsWithUniqueIds() {
        assertEquals(13, MOODS.size)
        assertEquals(13, MOODS.map { it.id }.toSet().size)
        assertEquals("morning acoustic", MOODS.first().query)
        assertEquals(0xFFE8742CL, MOODS.first().from)
        assertEquals(MoodShape.Rings, moodById("fokus")?.shape)
        assertNull(moodById("tidak-ada"))
    }

    @Test
    fun homeMoodsPointToExistingMoodsAndFillTheSixColumnGrid() {
        assertEquals(5, HOME_MOODS.size)
        for (m in HOME_MOODS) assertNotNull(moodById(m.id), "mood ${m.id}")
        // Baris 1: 4+2(tinggi); baris 2: 2+2 di samping kotak tinggi; baris 3: 6.
        assertEquals(listOf(4, 2, 2, 2, 6), HOME_MOODS.map { it.span })
        assertEquals(listOf(false, true, false, false, false), HOME_MOODS.map { it.tall })
        assertTrue(HOME_MOODS.all { it.from shr 24 == 0xFFL && it.to shr 24 == 0xFFL })
    }

    @Test
    fun nineShelvesInLegacyOrder() {
        assertEquals(
            listOf(
                "new-releases", "all-time", "forever-fav", "community", "featured",
                "indie", "quick-picks", "indo-hits", "trending-songs",
            ),
            HOME_SHELVES.map { it.id },
        )
        assertEquals(HOME_SHELVES.size, HOME_SHELVES.map { it.id }.toSet().size)
        assertEquals(ShelfLayout.Row, HOME_SHELVES.first { it.id == "all-time" }.layout)
        assertEquals(ShelfLayout.Feature, HOME_SHELVES.first().layout)
        assertEquals(ShelfSource.ChartTracks(12, 18), HOME_SHELVES.last().source)
        val all = HOME_SHELVES.first { it.id == "all-time" }.source as ShelfSource.Playlists
        assertEquals(5, all.queries.size)
    }
}
