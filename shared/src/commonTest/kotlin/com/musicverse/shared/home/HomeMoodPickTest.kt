package com.musicverse.shared.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeMoodPickTest {
    private fun warm(vararg keywords: Pair<String, Double>) =
        TasteProfile(TASTE_MIN_PLAYS, listOf(TasteArtist("a", "A", 1.0)), emptyMap(), mapOf(*keywords))

    @Test
    fun alwaysFillsEverySlotWithTheSlotGeometry() {
        for (hour in 0..23) {
            val moods = personalizedHomeMoods(TasteProfile.EMPTY, hour)
            assertEquals(HOME_MOODS.map { it.span to it.tall }, moods.map { it.span to it.tall })
            assertEquals(moods.size, moods.map { it.id }.toSet().size)
            assertEquals(HOME_MOODS.size, placeMoodGrid(moods).size) // semua muat di grid
            assertTrue(moods.all { moodById(it.id) != null }) // setiap id bisa dibuka di Jelajah
        }
    }

    @Test
    fun morningBringsMorningMoodIn() {
        assertTrue(personalizedHomeMoods(TasteProfile.EMPTY, 7).any { it.id == "pagi" })
        assertTrue(personalizedHomeMoods(TasteProfile.EMPTY, 14).none { it.id == "pagi" })
    }

    @Test
    fun tasteCanPullAMoodToTheFirstSlot() {
        val moods = personalizedHomeMoods(warm("dance" to 1.0, "koplo" to 1.0), 20)
        assertEquals("pesta", moods.first().id)
    }

    @Test
    fun coldProfileIgnoresTasteKeywords() {
        val cold = TasteProfile(0, emptyList(), emptyMap(), mapOf("dance" to 1.0))
        assertEquals(personalizedHomeMoods(TasteProfile.EMPTY, 12), personalizedHomeMoods(cold, 12))
    }
}
