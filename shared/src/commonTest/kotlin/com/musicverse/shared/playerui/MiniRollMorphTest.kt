package com.musicverse.shared.playerui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MiniRollMorphTest {
    @Test
    fun clipStartsWithShadowPaddingAndEndsAsDiscCircleRight() {
        val start = miniRollClip(0.0001f, 1, 360f, 120f)
        assertTrue(start.top < -40f && start.left < -40f && start.bottom < -40f)
        val end = miniRollClip(1f, 1, 360f, 120f)
        assertEquals(120f - BUBBLE_SIZE, end.top, 0.001f)
        assertEquals(360f - BUBBLE_SIZE, end.left, 0.001f)
        assertEquals(0f, end.right, 0.001f)
        assertEquals(0f, end.bottom, 0.001f)
        assertEquals(BUBBLE_SIZE / 2f, end.radius, 0.001f)
    }

    @Test
    fun clipMirrorsForLeftDisc() {
        val end = miniRollClip(1f, -1, 360f, 120f)
        assertEquals(0f, end.left, 0.001f)
        assertEquals(360f - BUBBLE_SIZE, end.right, 0.001f)
    }

    @Test
    fun cardFadesOnlyAfterThirtyPercent() {
        assertEquals(1f, miniRollCardAlpha(0.3f))
        assertEquals(0f, miniRollCardAlpha(0.85f), 0.001f)
        assertEquals(0f, miniRollCardAlpha(1f), 0.001f)
    }

    @Test
    fun discLandsOnCornerAtAngleZeroModulo360() {
        val d = miniRollDisc(1f, 1, 360f, 120f, cx = 38f, cy = 40f, cw = 44f)
        assertEquals(360f - BUBBLE_SIZE, d.x, 0.001f)
        assertEquals(0f, d.y, 0.001f)
        assertEquals(1f, d.scale, 0.001f)
        assertEquals(0f, d.rotationDeg % 360f, 0.001f)
        assertEquals(1f, d.chromeAlpha, 0.001f)
        assertEquals(1f, d.holeAlpha, 0.001f)
    }

    @Test
    fun discStartsAtCoverCenterWithCoverSize() {
        val d = miniRollDisc(0.0001f, 1, 360f, 120f, cx = 38f, cy = 40f, cw = 44f)
        assertEquals(38f - BUBBLE_SIZE / 2f, d.x, 0.5f)
        assertEquals(44f / BUBBLE_SIZE, d.scale, 0.01f)
        // pusat disc (y + tinggi/2 dari dasar kartu) = pusat sampul
        assertEquals(40f - 120f + BUBBLE_SIZE / 2f, d.y, 0.5f)
    }

    @Test
    fun remainingRollDurationShrinksButHasFloor() {
        assertEquals(MINI_ROLL_SETTLE_MS, miniRollRemainingMs(0f))
        assertTrue(miniRollRemainingMs(0.5f) < miniRollRemainingMs(0f))
        assertTrue(miniRollRemainingMs(1f) >= (MINI_ROLL_SETTLE_MS * 0.55f).toLong())
    }
}
