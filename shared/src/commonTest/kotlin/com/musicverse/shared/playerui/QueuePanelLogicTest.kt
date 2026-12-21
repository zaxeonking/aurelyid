package com.musicverse.shared.playerui

import com.musicverse.shared.domain.player.PlaybackStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QueuePanelLogicTest {
    @Test
    fun mainButtonFollowsRealStatus() {
        assertEquals(MainButton(MainButtonKind.Pause, MainButtonLabel.Pause, false), describeMainButton(PlaybackStatus.Playing))
        assertEquals(MainButton(MainButtonKind.Play, MainButtonLabel.Resume, false), describeMainButton(PlaybackStatus.Paused))
        assertEquals(MainButton(MainButtonKind.Busy, MainButtonLabel.Searching, true), describeMainButton(PlaybackStatus.Resolving))
        assertEquals(MainButton(MainButtonKind.Busy, MainButtonLabel.LoadingPausable, false), describeMainButton(PlaybackStatus.Loading))
        assertEquals(MainButton(MainButtonKind.Busy, MainButtonLabel.BufferingPausable, false), describeMainButton(PlaybackStatus.Buffering))
        assertEquals(MainButton(MainButtonKind.Retry, MainButtonLabel.Replay, false), describeMainButton(PlaybackStatus.Ended))
        assertEquals(MainButton(MainButtonKind.Retry, MainButtonLabel.Retry, false), describeMainButton(PlaybackStatus.Error))
        assertEquals(MainButton(MainButtonKind.Play, MainButtonLabel.Play, true), describeMainButton(PlaybackStatus.Idle))
        // Setiap status punya jawaban (tidak ada yang terlewat).
        PlaybackStatus.entries.forEach { describeMainButton(it) }
    }

    @Test
    fun nowSubtitleMatchesLegacyRule() {
        assertEquals(NowSubtitle.Status(StatusText.Error), nowSubtitle(PlaybackStatus.Error, "A"))
        assertEquals(NowSubtitle.Artist("A"), nowSubtitle(PlaybackStatus.Playing, "A"))
        assertEquals(NowSubtitle.Status(StatusText.Paused), nowSubtitle(PlaybackStatus.Paused, "A"))
        assertEquals(NowSubtitle.Status(StatusText.Searching), nowSubtitle(PlaybackStatus.Resolving, "A"))
        assertEquals(NowSubtitle.Artist("A"), nowSubtitle(PlaybackStatus.Idle, "A"))
    }

    @Test
    fun positionAndHeading() {
        assertEquals("3 / 10", queuePositionText(2, 10))
        assertNull(queuePositionText(null, 10))
        assertNull(queuePositionText(10, 10))
        assertFalse(upcomingHeading(0, true).showCount)
        assertTrue(upcomingHeading(4, false).showCount)
    }

    @Test
    fun reorderTargetRoundsAndClamps() {
        assertEquals(2, reorderTarget(2, 20f, 60f, 6))
        assertEquals(3, reorderTarget(2, 30f, 60f, 6)) // 0,5 dibulatkan ke atas
        assertEquals(3, reorderTarget(2, 89f, 60f, 6))
        assertEquals(0, reorderTarget(2, -500f, 60f, 6))
        assertEquals(5, reorderTarget(2, 5000f, 60f, 6))
        assertEquals(1, reorderTarget(2, -61f, 60f, 6))
        // tinggi belum terukur = 60
        assertEquals(3, reorderTarget(2, 61f, 0f, 6))
        assertEquals(0, reorderTarget(0, 100f, 60f, 0))
    }

    @Test
    fun rowsShiftToMakeRoom() {
        // dari 1 ke 3: baris 2 dan 3 naik; lainnya diam
        assertEquals(listOf(0f, 0f, -60f, -60f, 0f), (0..4).map { rowShift(it, 1, 3, 60f) })
        // dari 3 ke 1: baris 1 dan 2 turun
        assertEquals(listOf(0f, 60f, 60f, 0f, 0f), (0..4).map { rowShift(it, 3, 1, 60f) })
        assertEquals(listOf(0f, 0f, 0f), (0..2).map { rowShift(it, 1, 1, 60f) })
    }

    @Test
    fun autoScrollRampsNearEdges() {
        assertEquals(0, autoScrollStep(200f, 200f))
        assertEquals(0, autoScrollStep(56f, 200f))
        assertEquals(-12, autoScrollStep(0f, 400f))
        assertEquals(-12, autoScrollStep(-30f, 400f))
        assertEquals(-6, autoScrollStep(28f, 400f))
        assertEquals(12, autoScrollStep(400f, 0f))
        assertEquals(1, autoScrollStep(400f, 55f))
        // atas lebih diutamakan bila keduanya dekat (area sangat pendek)
        assertEquals(-ceil12(10f), autoScrollStep(10f, 10f))
    }

    private fun ceil12(top: Float): Int = kotlin.math.ceil((56f - top) / 56f * 12f).toInt()

    @Test
    fun releaseComputesMoveAndSettleOffset() {
        // diseret 130 dp ke bawah dari posisi 1, tinggi 60: tujuan 3 (130/60=2,17 -> 2)
        val r = reorderRelease(1, 130f, 60f, 6, commit = true)
        assertEquals(1 to 3, r.move)
        assertEquals(10f, r.settleOffset, 0.001f)
        assertEquals(3, r.settleIndex)
        // dibatalkan: tidak pindah, meluncur kembali dari posisi jari
        val c = reorderRelease(1, 130f, 60f, 6, commit = false)
        assertNull(c.move)
        assertEquals(130f, c.settleOffset, 0.001f)
        assertEquals(1, c.settleIndex)
        // lepas di slot sendiri
        assertNull(reorderRelease(2, 10f, 60f, 6, true).move)
    }

    @Test
    fun nudgeAndHandleAvailability() {
        assertEquals(1, nudgeTarget(2, -1, 5))
        assertEquals(3, nudgeTarget(2, 1, 5))
        assertNull(nudgeTarget(0, -1, 5))
        assertNull(nudgeTarget(4, 1, 5))
        assertNull(nudgeTarget(2, 2, 5))
        assertFalse(canReorder(1))
        assertTrue(canReorder(2))
    }

    @Test
    fun menuFollowsTrackIdNotPosition() {
        val ids = listOf("a", "b", "c")
        assertEquals(1, menuPositionOf(ids, "b"))
        assertEquals(0, menuPositionOf(listOf("b", "a", "c"), "b").let { if (it == 0) 0 else -1 })
        assertNull(menuPositionOf(ids, "z"))
        assertNull(menuPositionOf(ids, null))
        assertFalse(shouldAutoCloseMenu(ids, null))
        assertFalse(shouldAutoCloseMenu(ids, "c"))
        assertTrue(shouldAutoCloseMenu(listOf("a", "c"), "b"))
    }
}
