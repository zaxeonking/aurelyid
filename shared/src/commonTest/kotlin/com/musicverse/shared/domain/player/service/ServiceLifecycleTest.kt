package com.musicverse.shared.domain.player.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServiceLifecycleTest {
    private val limit = IDLE_STOP_MS

    @Test
    fun limitIsSixtyMinutes() {
        assertEquals(3_600_000L, IDLE_STOP_MS)
    }

    @Test
    fun playingNeverArms() {
        val idle = IdleStop()
        assertFalse(idle.update(0, playing = true, waitingForInterruption = false))
        assertFalse(idle.isArmed)
        assertFalse(idle.update(limit * 5, playing = true, waitingForInterruption = false))
        assertFalse(idle.isArmed)
    }

    @Test
    fun pausedStopsExactlyAtTheLimit() {
        val idle = IdleStop()
        assertFalse(idle.update(1_000, playing = false, waitingForInterruption = false))
        assertTrue(idle.isArmed)
        assertFalse(idle.update(1_000 + limit - 1, playing = false, waitingForInterruption = false))
        assertTrue(idle.update(1_000 + limit, playing = false, waitingForInterruption = false))
    }

    @Test
    fun repeatedUpdatesWhilePausedDoNotExtendTheLimit() {
        val idle = IdleStop()
        idle.update(1_000, playing = false, waitingForInterruption = false)
        idle.update(2_000, playing = false, waitingForInterruption = false)
        idle.update(1_800_000, playing = false, waitingForInterruption = false)
        assertTrue(idle.update(1_000 + limit, playing = false, waitingForInterruption = false))
    }

    @Test
    fun playingResetsAndNextPauseCountsFromZero() {
        val idle = IdleStop()
        idle.update(0, playing = false, waitingForInterruption = false)
        idle.update(1_000_000, playing = true, waitingForInterruption = false)
        assertFalse(idle.isArmed)
        idle.update(2_000_000, playing = false, waitingForInterruption = false)
        assertFalse(idle.update(limit, playing = false, waitingForInterruption = false))
        assertTrue(idle.update(2_000_000 + limit, playing = false, waitingForInterruption = false))
    }

    @Test
    fun waitingForInterruptionCancelsAndNeverStops() {
        val idle = IdleStop()
        idle.update(0, playing = false, waitingForInterruption = false)
        assertFalse(idle.update(10, playing = false, waitingForInterruption = true))
        assertFalse(idle.isArmed)
        assertFalse(idle.update(limit * 10, playing = false, waitingForInterruption = true))
        // selesai menunggu: hitung dari nol di saat itu
        assertFalse(idle.update(limit * 10 + 20, playing = false, waitingForInterruption = false))
        assertFalse(idle.update(limit * 11 + 19, playing = false, waitingForInterruption = false))
        assertTrue(idle.update(limit * 11 + 20, playing = false, waitingForInterruption = false))
    }

    @Test
    fun resetForgetsTheLimit() {
        val idle = IdleStop(limitMs = 100)
        idle.update(0, playing = false, waitingForInterruption = false)
        idle.reset()
        assertFalse(idle.isArmed)
        assertFalse(idle.update(500, playing = false, waitingForInterruption = false))
        assertTrue(idle.update(600, playing = false, waitingForInterruption = false))
    }

    @Test
    fun clockGoingBackwardsCountsAsZero() {
        val idle = IdleStop(limitMs = 100)
        idle.update(1_000, playing = false, waitingForInterruption = false)
        assertFalse(idle.update(500, playing = false, waitingForInterruption = false))
    }

    @Test
    fun taskRemovedAlwaysPausesAndStops() {
        for (playing in listOf(true, false)) {
            for (waiting in listOf(true, false)) {
                assertEquals(
                    TaskRemovedAction.PauseAndStop,
                    taskRemovedActionOf(playing = playing, waitingForInterruption = waiting),
                )
            }
        }
    }

    @Test
    fun serviceStartsOnlyWhenPlayingWithMedia() {
        assertTrue(shouldStartService(hasMedia = true, playing = true))
        assertFalse(shouldStartService(hasMedia = true, playing = false))
        assertFalse(shouldStartService(hasMedia = false, playing = true))
        assertFalse(shouldStartService(hasMedia = false, playing = false))
    }
}
