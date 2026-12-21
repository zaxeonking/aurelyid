package com.musicverse.shared.playerui

import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.LyricOrigin
import com.musicverse.shared.domain.lyrics.LyricTiming
import com.musicverse.shared.domain.lyrics.LyricWord
import com.musicverse.shared.domain.lyrics.TimingMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LyricsScreenLogicTest {
    private val exact = LyricTiming(TimingMode.Exact, 1.0)
    private val scaled = LyricTiming(TimingMode.Scaled, 1.1)
    private val est = LyricTiming(TimingMode.Estimated, 2.0)

    private fun line(t: Double, text: String = "x", bg: Boolean = false, agent: String? = null, words: List<LyricWord> = emptyList()) =
        LyricLine(time = t, text = text, background = bg, agent = agent, words = words)

    @Test
    fun backgroundLineAnchorsToParent() {
        val l = listOf(line(0.0), line(1.0), line(2.0, bg = true), line(3.0, bg = true), line(4.0))
        assertEquals(1, lyricParentIndex(l, 2))
        assertEquals(1, lyricParentIndex(l, 3))
        assertEquals(-1, lyricParentIndex(l, 1))
        assertEquals(-1, lyricParentIndex(l, -1))
        assertEquals(1, lyricAnchorIndex(l, 3))
        assertEquals(4, lyricAnchorIndex(l, 4))
        assertEquals(-1, lyricAnchorIndex(l, -1))
        assertEquals(-1, lyricParentIndex(listOf(line(0.0, bg = true)), 0))
    }

    @Test
    fun rowStates() {
        assertEquals(LyricRowState.Active, lyricRowState(2, 2, -1))
        assertEquals(LyricRowState.Active, lyricRowState(1, 2, 1))
        assertEquals(LyricRowState.Past, lyricRowState(0, 2, 1))
        assertEquals(LyricRowState.Next, lyricRowState(3, 2, -1))
        assertEquals(LyricRowState.Next, lyricRowState(0, -1, -1))
    }

    @Test
    fun duetSides() {
        assertEquals(listOf(LyricSide.Center, LyricSide.Center), lyricSides(listOf(line(0.0, agent = "v1"), line(1.0, agent = "v1"))))
        val d = lyricSides(listOf(line(0.0, agent = "v1"), line(1.0, agent = "v2"), line(2.0), line(3.0, agent = "v1")))
        assertEquals(listOf(LyricSide.Left, LyricSide.Right, LyricSide.Left, LyricSide.Left), d)
        assertEquals(emptyList(), lyricSides(emptyList()))
    }

    @Test
    fun fillSpan() {
        val l = listOf(line(1.0), line(4.0))
        assertEquals(LyricFillSpan(1.0, 4.0), lyricFillSpan(l, 0))
        assertEquals(LyricFillSpan(4.0, 11.0), lyricFillSpan(l, 1))
    }

    @Test
    fun sweepOnlyWithRealWordsAndExactTiming() {
        val w = listOf(LyricWord(0.0, 1.0, "a"))
        assertTrue(lyricSweepAllowed(line(0.0, words = w), exact))
        assertFalse(lyricSweepAllowed(line(0.0, words = w), scaled))
        assertFalse(lyricSweepAllowed(line(0.0, words = w), est))
        assertFalse(lyricSweepAllowed(line(0.0), exact))
        assertFalse(lyricSweepAllowed(line(0.0, text = "", words = w), exact))
        val r = LyricLine(0.0, "x", transliteration = "r", transliterationWords = w)
        assertTrue(lyricRomanSweepAllowed(r, exact))
        assertFalse(lyricRomanSweepAllowed(r, scaled))
        assertFalse(lyricRomanSweepAllowed(line(0.0), exact))
    }

    @Test
    fun offsetLabelAndNudge() {
        assertTrue(offsetLabel(0.0).zero)
        assertTrue(offsetLabel(0.04).zero)
        val p = offsetLabel(1.5)
        assertEquals(OffsetLabel(false, true, 15), p)
        assertEquals(OffsetLabel(false, false, 3), offsetLabel(-0.3))
        assertEquals("1,5", tenthsText(15))
        assertEquals("0,2", tenthsText(2))
        assertEquals("30,0", tenthsText(300))
        assertEquals(0.2, nudgeOffset(0.0, 1), 1e-9)
        assertEquals(-0.2, nudgeOffset(0.0, -1), 1e-9)
        assertEquals(30.0, nudgeOffset(29.9, 1), 1e-9)
        assertEquals(-30.0, nudgeOffset(-29.9, -1), 1e-9)
        assertEquals(0.0, nudgeOffset(0.2, -1), 1e-9)
    }

    @Test
    fun calibrateHeldLine() {
        // baris di 10 s, jam lirik 9,5: lirik harus maju 10+0,75-9,5 = 1,25 -> 1,3 (dibulatkan 0,1 setengah ke atas)
        assertEquals(1.3, calibratedOffset(exact, 10.0, 9.5)!!, 1e-9)
        assertEquals(-0.7, calibratedOffset(scaled, 10.0, 11.5)!!, 1e-9)
        assertNull(calibratedOffset(est, 10.0, 9.0))
        assertNull(calibratedOffset(exact, null, 9.0))
        assertEquals(30.0, calibratedOffset(exact, 500.0, 0.0)!!, 1e-9)
    }

    @Test
    fun seekMapsBackToAudioTime() {
        assertEquals(8.0, lyricSeekSeconds(10.0, 2.0, exact, true)!!, 1e-9)
        assertEquals(8.8, lyricSeekSeconds(10.0, 2.0, scaled, true)!!, 1e-9)
        assertEquals(0.0, lyricSeekSeconds(1.0, 5.0, exact, true)!!, 1e-9)
        assertNull(lyricSeekSeconds(10.0, 0.0, exact, false))
        assertNull(lyricSeekSeconds(10.0, 0.0, est, true))
    }

    @Test
    fun headerAndCredit() {
        assertEquals(LyricHeader.Estimated(181, 240), lyricHeader(est, 180.6, 240.0))
        assertEquals(LyricHeader.Estimated(0, 0), lyricHeader(est, null, null))
        assertEquals(LyricHeader.Scaled(), lyricHeader(scaled, 200.0, 190.0))
        assertEquals(LyricHeader.Hint, lyricHeader(exact, 200.0, 200.0))
        assertFalse(showOffsetControls(est))
        assertTrue(showOffsetControls(scaled))
        assertNull(lyricCredit(null, true))
        assertEquals(LyricCredit(LyricOrigin.LyricsPlus, true), lyricCredit(LyricOrigin.LyricsPlus, true))
        assertEquals("♪", lyricDisplayText(""))
        assertEquals("a", lyricDisplayText("a"))
    }
}
