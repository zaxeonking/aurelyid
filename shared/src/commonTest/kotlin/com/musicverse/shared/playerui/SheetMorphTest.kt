package com.musicverse.shared.playerui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SheetMorphTest {
    private val mini = MorphBox(16f, 1900f, 1064f, 2200f)
    private val radii = MorphRadii(80f, 40f, 80f, 40f)

    private fun at(p: Float) = sheetMorph(p, mini, radii, 1080f, 2400f, 2000f, 2.6f)

    @Test
    fun startsExactlyAsMiniCard() {
        val m = at(0f)
        assertEquals(mini, m.box)
        assertEquals(radii, m.radii)
        assertEquals(0f, m.bgAlpha)
    }

    @Test
    fun endsAsFullScreenWithSquareCorners() {
        val m = at(1f)
        assertEquals(MorphBox(0f, 0f, 1080f, 2400f), m.box)
        assertEquals(MorphRadii(0f, 0f, 0f, 0f), m.radii)
        assertEquals(1f, m.bgAlpha)
    }

    @Test
    fun midwayIsBetweenAndMonotonic() {
        val a = at(0.3f)
        val b = at(0.6f)
        assertTrue(a.box.top > b.box.top && b.box.top > 0f)
        assertTrue(a.box.left > b.box.left && b.box.left > 0f)
        assertTrue(a.radii.topStart > b.radii.topStart)
        assertTrue(a.bgAlpha <= b.bgAlpha)
    }

    @Test
    fun backgroundOpaqueBeforeHalf() {
        assertEquals(1f, at(SHEET_MORPH_BG_OPAQUE_AT).bgAlpha)
    }

    @Test
    fun clampsOutOfRangeProgress() {
        assertEquals(at(0f), at(-0.5f))
        assertEquals(at(1f), at(1.5f))
    }

    @Test
    fun withoutMiniCardFallsBackToSlidingSheet() {
        val m = sheetMorph(0.5f, null, radii, 1080f, 2400f, 2000f, 2f)
        assertEquals(MorphBox(0f, 1000f, 1080f, 2400f), m.box)
        assertEquals(FULL_SHEET_RADIUS * 2f, m.radii.topStart)
        assertEquals(0f, m.radii.bottomEnd)
        assertEquals(fullBgAlpha(0.5f), m.bgAlpha)
        assertNull(null)
    }
}
