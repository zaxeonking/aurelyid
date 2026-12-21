package com.musicverse.shared.playerui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MiniDiscFlyTest {
    @Test
    fun cubicBezierEndpointsAndMonotone() {
        assertEquals(0f, cubicBezier(0.32f, 0.72f, 0f, 1f, 0f))
        assertEquals(1f, cubicBezier(0.32f, 0.72f, 0f, 1f, 1f))
        var prev = 0f
        for (i in 1..20) {
            val v = miniSettle(i / 20f)
            assertTrue(v >= prev)
            prev = v
        }
        // mulai cepat: di 20% waktu sudah lewat 40% jarak
        assertTrue(miniSettle(0.2f) > 0.4f)
    }

    @Test
    fun cardGrowStartsAsDiscCircleAndEndsWithoutClipping() {
        val s = miniCardGrow(0f, 1, 360f, 120f)
        assertEquals(120f - BUBBLE_SIZE, s.clip.top, 0.001f)
        assertEquals(360f - BUBBLE_SIZE, s.clip.left, 0.001f)
        assertEquals(0f, s.clip.right, 0.001f)
        assertEquals(BUBBLE_SIZE / 2f, s.clip.radius, 0.001f)
        assertEquals(0.4f, s.alpha, 0.001f)
        val e = miniCardGrow(MINI_CARD_GROW_MS, 1, 360f, 120f)
        assertEquals(-MINI_ROLL_SHADOW_PAD, e.clip.top, 0.001f)
        assertEquals(-MINI_ROLL_SHADOW_PAD, e.clip.left, 0.001f)
        assertEquals(MINI_ROLL_START_RADIUS, e.clip.radius, 0.001f)
        assertEquals(1f, e.alpha, 0.001f)
    }

    @Test
    fun cardGrowStartsFromLiftedDisc() {
        // Disc diangkat 40 dp ke atas dan 10 dp ke kiri: lingkaran awal ikut bergeser, titik akhir tak berubah.
        val s = miniCardGrow(0f, 1, 360f, 120f, offX = -10f, offY = -40f)
        assertEquals(120f - BUBBLE_SIZE - 40f, s.clip.top, 0.001f)
        assertEquals(40f, s.clip.bottom, 0.001f)
        assertEquals(360f - BUBBLE_SIZE - 10f, s.clip.left, 0.001f)
        assertEquals(10f, s.clip.right, 0.001f)
        val e = miniCardGrow(MINI_CARD_GROW_MS, 1, 360f, 120f, offX = -10f, offY = -40f)
        assertEquals(-MINI_ROLL_SHADOW_PAD, e.clip.top, 0.001f)
        assertEquals(-MINI_ROLL_SHADOW_PAD, e.clip.bottom, 0.001f)
    }

    @Test
    fun cardGrowMirrorsForLeftDisc() {
        val s = miniCardGrow(0f, -1, 360f, 120f)
        assertEquals(0f, s.clip.left, 0.001f)
        assertEquals(360f - BUBBLE_SIZE, s.clip.right, 0.001f)
    }

    @Test
    fun flyDiscStartsAtBubbleStateAndLandsOnCoverUpright() {
        val a = miniFlyDisc(0f, 288f, 0f, 20f, -50f, startAngle = 123f, cw = 44f)
        assertEquals(288f, a.x, 0.001f)
        assertEquals(1f, a.scale, 0.001f)
        assertEquals(1f, a.grow, 0.001f)
        assertEquals(1f, a.ringAlpha, 0.001f)
        assertEquals(123f, a.rotationDeg, 0.001f)
        val b = miniFlyDisc(MINI_FLY_MS, 288f, 0f, 20f, -50f, startAngle = 123f, cw = 44f)
        assertEquals(20f, b.x, 0.001f)
        assertEquals(-50f, b.y, 0.001f)
        assertEquals(44f / BUBBLE_SIZE, b.scale, 0.001f)
        assertEquals(0f, b.grow, 0.001f)
        assertEquals(0f, b.rotationDeg % 360f, 0.001f)
        assertEquals(0f, b.ringAlpha, 0.001f)
        assertEquals(1f, b.alpha, 0.001f)
        assertEquals(0f, miniFlyDisc(MINI_FLY_TOTAL_MS, 288f, 0f, 20f, -50f, 123f, 44f).alpha, 0.001f)
    }

    @Test
    fun coverReappearsOnlyAfterFlight() {
        assertEquals(0f, miniFlyCoverAlpha(300f))
        assertEquals(0f, miniFlyCoverAlpha(MINI_FLY_MS))
        assertEquals(1f, miniFlyCoverAlpha(MINI_FLY_TOTAL_MS))
    }

    @Test
    fun slotGrowsInThenFadesOutAfterLanding() {
        assertEquals(0f, miniFlySlot(0f).alpha, 0.001f)
        assertEquals(0.4f, miniFlySlot(0f).scale, 0.001f)
        assertEquals(1f, miniFlySlot(MINI_FLY_MS * 0.55f).alpha, 0.001f)
        assertEquals(1f, miniFlySlot(500f).scale, 0.001f)
        assertEquals(0f, miniFlySlot(MINI_FLY_TOTAL_MS).alpha, 0.001f)
    }

    @Test
    fun rollSlotShrinksAndFadesWithCard() {
        assertEquals(0f, miniRollSlot(0f).alpha)
        assertEquals(1f, miniRollSlot(0.1f).alpha, 0.001f)
        assertEquals(0f, miniRollSlot(0.8f).alpha, 0.001f)
        assertEquals(0.6f, miniRollSlot(1f).scale, 0.001f)
    }
}
