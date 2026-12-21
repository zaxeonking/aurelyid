package com.musicverse.shared.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaylistDuplicateTest {
    private fun keys(vararg pairs: Pair<String, String>) = pairs.mapTo(HashSet()) { songKey(it.first, it.second) }

    @Test
    fun nameKeyIgnoresCaseSpacingAndPunctuation() {
        assertEquals(playlistNameKey("My  Kisah!"), playlistNameKey("my kisah"))
    }

    @Test
    fun songKeyMatchesAcrossProviders() {
        assertEquals(songKey("Nemen (Remastered 2020)", "Denny Caknan, Happy Asmara"), songKey("Nemen", "Denny Caknan & Happy Asmara"))
        assertEquals(songKey("Rabi - Live", "NDX A.K.A"), songKey("Rabi", "NDX A.K.A feat. Someone"))
    }

    @Test
    fun sameNameAndMostlySameSongsIsDuplicate() {
        val a = keys("A" to "x", "B" to "x", "C" to "x", "D" to "x")
        val b = keys("A" to "x", "B" to "x", "C" to "x", "Z" to "y")
        assertTrue(isSamePlaylist("JOWO", a, "jowo", b)) // 3/4 = 0,75
    }

    @Test
    fun sameNameDifferentSongsIsNotDuplicate() {
        val a = keys("A" to "x", "B" to "x", "C" to "x", "D" to "x")
        val b = keys("P" to "q", "R" to "q", "S" to "q", "A" to "x")
        assertFalse(isSamePlaylist("Favorit", a, "Favorit", b)) // 1/4
    }

    @Test
    fun differentNameIsNotDuplicateEvenWithSameSongs() {
        val a = keys("A" to "x", "B" to "x")
        assertFalse(isSamePlaylist("Satu", a, "Dua", a))
    }

    @Test
    fun emptySideWithSameNameIsDuplicate() {
        assertTrue(isSamePlaylist("Kosong", emptySet(), "kosong", keys("A" to "x")))
    }

    @Test
    fun sameSourceIdIsAlwaysDuplicate() {
        val known = listOf(KnownPlaylist("Nama Lama", keys("A" to "x"), sourceId = "sp123"))
        assertTrue(isDuplicateOfAny(known, "Nama Baru", keys("Z" to "z"), sourceId = "sp123"))
        assertFalse(isDuplicateOfAny(known, "Nama Baru", keys("Z" to "z"), sourceId = "sp999"))
    }
}
