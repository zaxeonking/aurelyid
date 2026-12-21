package com.musicverse.shared.domain.player.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WakeLockHolderTest {
    private class FakePort(
        private val clock: () -> Long,
    ) : WakeLockPort {
        var acquires = mutableListOf<Long>()
        var releases = 0
        private var expiresAt: Long? = null
        private var held = false

        override val isHeld: Boolean
            get() {
                val e = expiresAt
                if (held && e != null && clock() >= e) held = false // dilepas sistem setelah batas waktu
                return held
            }

        override fun acquire(timeoutMs: Long) {
            acquires += timeoutMs
            held = true
            expiresAt = clock() + timeoutMs
        }

        override fun release() {
            releases++
            held = false
            expiresAt = null
        }
    }

    private var now = 10_000L
    private val port = FakePort { now }
    private val holder = WakeLockHolder(port) { now }

    @Test
    fun playingAcquiresOnce() {
        holder.setPlaying(true)
        holder.setPlaying(true)
        holder.refresh()
        assertEquals(listOf(WakeLockHolder.PLAYING_WAKE_MS), port.acquires)
        assertTrue(port.isHeld)
    }

    @Test
    fun playingIsRefreshedBeforeItExpires() {
        holder.setPlaying(true)
        now += WakeLockHolder.PLAYING_REFRESH_MS - 1
        holder.refresh()
        assertEquals(1, port.acquires.size)
        now += 1
        holder.refresh()
        assertEquals(2, port.acquires.size)
        assertTrue(port.isHeld)
    }

    @Test
    fun refreshKeepsLockAliveAcrossManyHours() {
        holder.setPlaying(true)
        repeat(8 * 3600) {
            now += 1000
            holder.refresh()
            assertTrue(port.isHeld, "lepas di detik ke-$it")
        }
    }

    @Test
    fun pauseReleasesWhenNoHold() {
        holder.setPlaying(true)
        holder.setPlaying(false)
        assertEquals(1, port.releases)
        assertFalse(port.isHeld)
    }

    @Test
    fun holdWhilePausedAcquiresForRequestedTime() {
        holder.holdFor(2_000L)
        assertEquals(listOf(2_000L), port.acquires)
        assertTrue(port.isHeld)
    }

    @Test
    fun holdExpiresAndIsReleasedOnNextRefresh() {
        holder.holdFor(2_000L)
        now += 2_000L
        assertFalse(port.isHeld) // sistem melepasnya
        holder.refresh()
        assertFalse(port.isHeld)
        assertEquals(1, port.releases)
    }

    @Test
    fun longerHoldWinsShorterIsIgnored() {
        holder.holdFor(10_000L)
        holder.holdFor(1_000L)
        assertEquals(listOf(10_000L), port.acquires)
        now += 4_000L
        holder.holdFor(10_000L) // sisa 6 dtk -> diperpanjang sampai now + 10 dtk
        assertEquals(listOf(10_000L, 10_000L), port.acquires)
    }

    @Test
    fun nonPositiveHoldIsIgnored() {
        holder.holdFor(0L)
        holder.holdFor(-5L)
        assertTrue(port.acquires.isEmpty())
        assertEquals(0, port.releases)
    }

    @Test
    fun pauseDuringHoldKeepsLockWithRemainingTime() {
        holder.setPlaying(true)
        holder.holdFor(5_000L)
        now += 1_000L
        holder.setPlaying(false)
        assertEquals(listOf(WakeLockHolder.PLAYING_WAKE_MS, 4_000L), port.acquires)
        assertEquals(0, port.releases)
        assertTrue(port.isHeld)
    }

    @Test
    fun resumingFromHoldSwitchesToPlayingLock() {
        holder.holdFor(5_000L)
        holder.setPlaying(true)
        assertEquals(listOf(5_000L, WakeLockHolder.PLAYING_WAKE_MS), port.acquires)
    }

    @Test
    fun releaseAllDropsEverything() {
        holder.setPlaying(true)
        holder.holdFor(5_000L)
        holder.releaseAll()
        assertFalse(port.isHeld)
        now += 10_000L
        holder.refresh()
        assertEquals(1, port.acquires.size) // hanya acquire saat memutar; hold tidak pernah mengambil kunci
        assertEquals(1, port.releases) // dan satu release oleh releaseAll
    }
}
