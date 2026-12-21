package com.musicverse.shared.domain.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LyricPrefsEditTest {
    private val base = LyricProviderPrefs()

    @Test
    fun moveMenukarUrutan() {
        val next = LyricPrefsEdit.move(base, 0, 1)
        assertEquals(
            listOf(WordProviderId.BetterLyrics, WordProviderId.LyricsPlus, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption),
            next.order,
        )
    }

    @Test
    fun moveDiLuarBatasTidakBerubah() {
        assertEquals(base, LyricPrefsEdit.move(base, 0, -1))
        assertEquals(base, LyricPrefsEdit.move(base, 1, 1))
        assertEquals(base, LyricPrefsEdit.move(base, 5, -1))
    }

    @Test
    fun toggleBolakBalik() {
        val off = LyricPrefsEdit.toggle(base, WordProviderId.LyricsPlus)
        assertEquals(listOf(WordProviderId.LyricsPlus), off.disabled)
        assertEquals(base, LyricPrefsEdit.toggle(off, WordProviderId.LyricsPlus))
    }

    @Test
    fun isDefaultMengenaliBawaan() {
        assertTrue(LyricPrefsEdit.isDefault(base))
        assertFalse(LyricPrefsEdit.isDefault(base.copy(priority = LyricPriority.YtMusic)))
        assertEquals(LyricPriority.Word, base.priority)
        assertFalse(LyricPrefsEdit.isDefault(base.copy(wordSync = false)))
        assertFalse(LyricPrefsEdit.isDefault(LyricPrefsEdit.move(base, 0, 1)))
        assertFalse(LyricPrefsEdit.isDefault(LyricPrefsEdit.toggle(base, WordProviderId.BetterLyrics)))
    }

    @Test
    fun attemptNumberLewatiYangMati() {
        val p = LyricPrefsEdit.toggle(base, WordProviderId.LyricsPlus)
        assertNull(LyricPrefsEdit.attemptNumber(p, WordProviderId.LyricsPlus))
        assertEquals(1, LyricPrefsEdit.attemptNumber(p, WordProviderId.BetterLyrics))
        assertEquals(2, LyricPrefsEdit.attemptNumber(base, WordProviderId.BetterLyrics))
    }
}
