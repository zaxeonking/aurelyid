package com.musicverse.shared.playerui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShareCardLayoutTest {
    /** 10 px per huruf. */
    private val m = TextMeasure { it.length * 10f }

    @Test
    fun shortTextStaysOnOneLine() {
        assertEquals(listOf("Halo dunia"), wrapCardText(m, "Halo dunia", 200f, 2))
    }

    @Test
    fun wrapsAtWordBoundary() {
        assertEquals(listOf("aaa bbb", "ccc ddd"), wrapCardText(m, "aaa bbb ccc ddd", 80f, 2))
    }

    @Test
    fun lastLineGetsEllipsisWhenTooLong() {
        val r = wrapCardText(m, "aaa bbb ccc ddd eee fff ggg", 80f, 2)
        assertEquals(2, r.size)
        assertEquals("aaa bbb", r[0])
        assertTrue(r[1].endsWith("…"))
        assertTrue(m.width(r[1]) <= 80f)
    }

    @Test
    fun singleHugeWordIsCut() {
        val r = wrapCardText(m, "x".repeat(40), 100f, 1)
        assertEquals(1, r.size)
        assertTrue(r[0].endsWith("…"))
        assertTrue(m.width(r[0]) <= 100f)
    }

    @Test
    fun emptyAndBlankText() {
        assertEquals(emptyList(), wrapCardText(m, "", 100f, 2))
        assertEquals(emptyList(), wrapCardText(m, "   ", 100f, 2))
    }

    @Test
    fun layoutStacksBelowTitle() {
        val one = layoutCardText(m, m, "Lagu", "Artis")
        assertEquals(listOf(CARD_TITLE_Y), one.titleBaselines)
        assertEquals(CARD_TITLE_Y + CARD_TITLE_LINE_H + 4, one.artistBaseline)
        assertEquals(one.artistBaseline + CARD_PANEL_BOTTOM_PAD, one.panelBottom)
        val long = layoutCardText(m, m, "aaa ".repeat(40).trim(), "Artis")
        assertEquals(listOf(CARD_TITLE_Y, CARD_TITLE_Y + CARD_TITLE_LINE_H), long.titleBaselines)
        assertEquals(CARD_TITLE_Y + 2 * CARD_TITLE_LINE_H + 4, long.artistBaseline)
        assertEquals("ARTIS", long.artist)
    }

    @Test
    fun panelAlwaysFitsInsideCard() {
        val long = layoutCardText(m, m, "aaa ".repeat(40).trim(), "Artis")
        assertTrue(long.panelBottom < CARD_H - 200)
        assertEquals(CARD_PANEL_X + CARD_PANEL_W, CARD_W - CARD_PANEL_X)
        assertEquals(CARD_PANEL_W - 2 * CARD_PANEL_PAD, CARD_COVER)
    }

    @Test
    fun fileNameAndCoverUrl() {
        assertEquals("now-playing-123.png", cardFileName(123))
        assertTrue(isSafeCoverUrl("https://x/y.jpg"))
        assertTrue(isSafeCoverUrl(" HTTP://x"))
        assertFalse(isSafeCoverUrl("file:///etc/passwd"))
        assertFalse(isSafeCoverUrl("javascript:1"))
        assertFalse(isSafeCoverUrl(null))
        assertFalse(isSafeCoverUrl(""))
    }
}
