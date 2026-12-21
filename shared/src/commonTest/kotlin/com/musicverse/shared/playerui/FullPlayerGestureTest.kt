package com.musicverse.shared.playerui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FullPlayerGestureTest {
    private fun drag(travel: Float = 800f) = FullSheetDrag(travel)

    private fun FullSheetDrag.pull(
        dy: Float,
        steps: Int = 10,
        stepMs: Long = 16,
        rest: Long = 0,
        base: Float = 1f,
    ): FullDragRelease {
        down(100f, 100f, 0, blocked = false, closing = false)
        var t = 0L
        for (i in 1..steps) {
            t += stepMs
            move(100f, 100f + dy * i / steps, t, base, contentAtTop = true)
        }
        return up(t + rest, cancelled = false)
    }

    @Test
    fun slowShortPullStaysFull() {
        // 100 px / 800 = 0,125 -> progres 0,875 >= 0,8.
        assertEquals(FullDragRelease.Stay(0f), drag().pull(100f, stepMs = 100, rest = 200))
    }

    @Test
    fun slowPullPast20PercentCloses() {
        val r = drag().pull(200f, stepMs = 100, rest = 200)
        assertEquals(FullDragRelease.Close(0f), r)
    }

    @Test
    fun lightFlickDownCloses() {
        // 80 px dalam 4 x 8 ms (2,5 px/ms): progres 0,9 - momentum 0,18 * 3,1 < 0,8.
        val r = drag().pull(80f, steps = 4, stepMs = 8)
        assertIs<FullDragRelease.Close>(r)
        assertTrue(r.velocity < 0f)
    }

    @Test
    fun restingBeforeReleaseCancelsMomentum() {
        assertIs<FullDragRelease.Stay>(drag().pull(80f, steps = 4, stepMs = 8, rest = 200))
    }

    @Test
    fun cancelledNeverCloses() {
        val d = drag()
        d.down(0f, 0f, 0, false, false)
        d.move(0f, 400f, 16, 1f, true)
        assertEquals(FullDragRelease.Stay(0f), d.up(20, cancelled = true))
    }

    @Test
    fun upwardOrHorizontalOrScrolledContentIsNotOurs() {
        var d = drag()
        d.down(0f, 0f, 0, false, false)
        assertEquals(FullDragFrame.Abandon, d.move(0f, -20f, 10, 1f, true))
        assertEquals(FullDragFrame.None, d.move(0f, 200f, 20, 1f, true))
        assertEquals(FullDragRelease.None, d.up(30, false))

        d = drag()
        d.down(0f, 0f, 0, false, false)
        assertEquals(FullDragFrame.Abandon, d.move(30f, 20f, 10, 1f, true))

        d = drag()
        d.down(0f, 0f, 0, false, false)
        assertEquals(FullDragFrame.Abandon, d.move(0f, 40f, 10, 1f, contentAtTop = false))
    }

    @Test
    fun blockedOrClosingStartsNeverTrack() {
        var d = drag()
        d.down(0f, 0f, 0, blocked = true, closing = false)
        assertEquals(FullDragFrame.None, d.move(0f, 100f, 10, 1f, true))
        d = drag()
        d.down(0f, 0f, 0, blocked = false, closing = true)
        assertEquals(FullDragFrame.None, d.move(0f, 100f, 10, 1f, true))
    }

    @Test
    fun smallMovementBelowSlopIsIgnored() {
        val d = drag()
        d.down(0f, 0f, 0, false, false)
        assertEquals(FullDragFrame.None, d.move(3f, 7f, 10, 1f, true))
        assertEquals(FullDragRelease.None, d.up(20, false))
    }

    @Test
    fun claimStartsFromCurrentProgressWithoutJump() {
        val d = drag()
        d.down(0f, 0f, 0, false, false)
        // Lapisan masih naik di 0,6: klaim di y=20 tidak melompat; 80 px lagi turun = -0,1.
        val first = d.move(0f, 20f, 10, 0.6f, true) as FullDragFrame.Drag
        assertEquals(0.6f, first.progress, 0.0001f)
        val next = d.move(0f, 100f, 20, 0.6f, true) as FullDragFrame.Drag
        assertEquals(0.5f, next.progress, 0.0001f)
    }

    @Test
    fun progressIsClampedAndHapticOnceAtCloseZone() {
        val d = drag()
        d.down(0f, 0f, 0, false, false)
        val frames = (1..30).map { d.move(0f, it * 40f, it * 100L, 1f, true) as FullDragFrame.Drag }
        assertEquals(1, frames.count { it.haptic })
        assertEquals(0f, frames.last().progress)
        // Menarik ke atas lagi dari dalam seretan menaikkan progres kembali (tidak diabaikan).
        val up = d.move(0f, 300f, 4000, 1f, true) as FullDragFrame.Drag
        assertTrue(up.progress > 0f)
    }

    @Test
    fun revealStaggersItemsAndRisesBy16() {
        assertEquals(0f, fullItemReveal(0.3f, 0).t)
        assertEquals(16f, fullItemReveal(0.3f, 0).offsetY)
        assertEquals(0.5f, fullItemReveal(0.5f, 0).t, 0.0001f)
        assertEquals(8f, fullItemReveal(0.5f, 0).offsetY, 0.0001f)
        assertEquals(1f, fullItemReveal(0.71f, 0).t)
        assertEquals(0f, fullItemReveal(0.71f, 0).offsetY)
        // item ke-2 mulai di 0,4
        assertEquals(0f, fullItemReveal(0.4f, 2).t)
        assertTrue(fullItemReveal(0.6f, 0).t > fullItemReveal(0.6f, 3).t)
    }

    @Test
    fun backgroundSheetRadiusAndOffset() {
        assertEquals(0f, fullBgAlpha(0f))
        assertEquals(0.875f, fullBgAlpha(0.05f), 0.0001f) // ease-out: setengah jalan sudah hampir pekat
        assertEquals(1f, fullBgAlpha(0.10f))
        assertEquals(1f, fullBgAlpha(0.18f))
        assertTrue(fullBgAlpha(0.02f) < fullBgAlpha(0.04f)) // tetap naik terus
        assertEquals(28f, fullSheetRadius(0.5f))
        assertEquals(28f, fullSheetRadius(0.96f))
        assertEquals(14f, fullSheetRadius(0.985f))
        assertEquals(0f, fullSheetRadius(1f))
        assertEquals(800f, sheetOffsetY(0f, 800f))
        assertEquals(0f, sheetOffsetY(1f, 800f))
        assertEquals(400f, sheetOffsetY(0.5f, 800f))
        assertEquals(0f, sheetOffsetY(1.4f, 800f))
    }

    @Test
    fun coverFlightInterpolatesFromMiniToFull() {
        val mini = CoverBox(16f, 700f, 48f)
        val full = CoverBox(40f, 120f, 300f)
        val start = coverFlight(0f, mini, full, sheetY = 800f)
        assertEquals(0.16f, start.scale, 0.0001f)
        assertEquals(-24f, start.dx)
        // posisi layar = full.top + sheetY + dy = mini.top
        assertEquals(700f, 120f + 800f + start.dy)
        val end = coverFlight(1f, mini, full, sheetY = 0f)
        assertEquals(1f, end.scale)
        assertEquals(0f, end.dx)
        assertEquals(0f, end.dy)
        assertEquals(1f, coverFadeAlpha(0.05f, hasOrigin = true))
        assertEquals(0.5f, coverFadeAlpha(0.09f, false), 0.0001f)
        assertFalse(coverFadeAlpha(0f, false) > 0f)
    }

    @Test
    fun closeTargetFollowsCurrentSurface() {
        assertEquals(CoverTarget.Thumbnail, coverCloseTarget(CoverTarget.Thumbnail, true, true, false))
        assertEquals(CoverTarget.MiniCard, coverCloseTarget(CoverTarget.Thumbnail, false, true, false))
        assertEquals(CoverTarget.Disc, coverCloseTarget(CoverTarget.MiniCard, true, false, true))
        assertEquals(CoverTarget.Fade, coverCloseTarget(CoverTarget.Disc, true, false, false))
    }
}
