package com.musicverse.shared.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Ekspektasi dari salinan harfiah `isSameSong`/`makeSongMatcher`/`stripArtistPrefix` legacy di Node (`21-5-golden.mjs`). */
class SameSongTest {
    private fun both(
        a: SongRef,
        b: SongRef,
        expected: Boolean,
    ) {
        assertEquals(expected, isSameSong(a, b), "a,b")
        assertEquals(expected, isSameSong(b, a), "b,a")
    }

    @Test
    fun sameIdOrUrlIsEnough() {
        both(songRef("x", "A", "B"), songRef("x", "Z", "Q"), true)
        both(songRef("1", "A", "B", "u"), songRef("2", "Z", "Q", "u"), true)
    }

    @Test
    fun titleAndOverlappingArtistMatch() {
        both(songRef("1", "Sewindu", "Tulus"), songRef("2", "sewindu", "Tulus, Raisa"), true)
        both(songRef("1", "Sewindu", "Tulus"), songRef("2", "Sewindu", "Raisa"), false)
        both(songRef("1", "Sewindu", "Tulus"), songRef("2", "Sewindu", ""), true)
        both(songRef("1", "Lagu", "Tulus feat. Raisa"), songRef("2", "Lagu", "Raisa"), true)
        both(songRef("1", "Lagu", "Tulus & Raisa"), songRef("2", "Lagu", "Raisa"), true)
        both(songRef("1", "Lagu", "Hindia x Lomba Sihir"), songRef("2", "Lagu", "lomba sihir"), true)
    }

    @Test
    fun otherVersionsAndEmptyTitlesDoNotMatch() {
        both(songRef("1", "Sewindu", "Tulus"), songRef("2", "Sewindu (Live)", "Tulus"), false)
        both(songRef("1", "", "A"), songRef("2", "", "A"), false)
    }

    @Test
    fun artistPrefixPunctuationAndAccentsAreNormalised() {
        both(songRef("1", "Tulus - Sewindu", "Tulus"), songRef("2", "Sewindu", "Tulus"), true)
        both(songRef("1", "Café Rindu!", "Raisa"), songRef("2", "cafe rindu", "raisa"), true)
    }

    @Test
    fun emptyIdsAreNotIdentity() {
        both(songRef("", "Lagu", "A"), songRef("", "Lagu", "A"), true)
    }

    @Test
    fun matcherPrefersExactIdThenFallsBackToSameSong() {
        val list = listOf(songRef("1", "Sewindu", "Tulus"), songRef("2", "Sewindu", "Tulus"), songRef("3", "Lain", "Raisa"))
        val exact = makeSongMatcher(list, songRef("2", "Sewindu", "Tulus"))
        assertEquals(listOf(false, true, false), list.map(exact))
        val loose = makeSongMatcher(list, songRef("9", "Sewindu", "Tulus"))
        assertEquals(listOf(true, true, false), list.map(loose))
        val none = makeSongMatcher(list, null)
        assertEquals(listOf(false, false, false), list.map(none))
    }

    @Test
    fun titleKeyDropsArtistPrefixAndPunctuation() {
        assertEquals("sewindu", songTitleKey(songRef("1", "Tulus - Sewindu!", "Tulus")))
        assertTrue(songTitleKey(songRef("1", "", "")).isEmpty())
        assertFalse(songTitleKey(songRef("1", "Rindu", "")).isEmpty())
    }
}
