package com.musicverse.shared.domain.player.service

import com.musicverse.shared.domain.player.Interruption
import com.musicverse.shared.domain.player.MachineState
import com.musicverse.shared.domain.player.PlaybackState
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.player.PlayerQueueState
import com.musicverse.shared.domain.player.track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NowPlayingTest {
    private fun machine(
        status: PlaybackStatus,
        wants: Boolean = false,
        position: Double = 0.0,
        duration: Double? = null,
        withTrack: Boolean = true,
        interruption: Interruption? = null,
    ) = MachineState(
        playback =
            PlaybackState(
                status = status,
                currentTrack = if (withTrack) track(1, durationSeconds = 200) else null,
                queue = listOf(track(1)),
                currentIndex = 0,
            ),
        wantsPlaying = wants,
        positionSeconds = position,
        durationSeconds = duration,
        interruption = interruption,
    )

    private val queue = PlayerQueueState(hasPrevious = true, hasNext = true)

    @Test
    fun idleOrNoTrackIsNone() {
        assertEquals(NowPlaying.None, nowPlayingOf(machine(PlaybackStatus.Idle), queue))
        assertEquals(NowPlaying.None, nowPlayingOf(machine(PlaybackStatus.Playing, withTrack = false), queue))
        assertFalse(NowPlaying.None.hasMedia)
    }

    @Test
    fun playingIsPlayingNotLoading() {
        val n = nowPlayingOf(machine(PlaybackStatus.Playing, wants = true), queue)
        assertTrue(n.hasMedia)
        assertTrue(n.playing)
        assertFalse(n.loading)
        assertEquals("t1", n.trackKey)
        assertEquals("T1", n.title)
    }

    @Test
    fun busyStatusesLoadOnlyWhenUserWantsToPlay() {
        for (status in listOf(PlaybackStatus.Resolving, PlaybackStatus.Loading, PlaybackStatus.Buffering)) {
            val wanting = nowPlayingOf(machine(status, wants = true), queue)
            assertTrue(wanting.playing, "$status playing")
            assertTrue(wanting.loading, "$status loading")
            val idleIntent = nowPlayingOf(machine(status, wants = false), queue)
            assertFalse(idleIntent.playing, "$status !playing")
            assertFalse(idleIntent.loading, "$status !loading")
        }
    }

    @Test
    fun pausedEndedErrorAreNotPlayingButKeepMedia() {
        for (status in listOf(PlaybackStatus.Paused, PlaybackStatus.Ended, PlaybackStatus.Error)) {
            val n = nowPlayingOf(machine(status, wants = true), queue)
            assertTrue(n.hasMedia, "$status hasMedia")
            assertFalse(n.playing, "$status playing")
            assertFalse(n.loading, "$status loading")
        }
    }

    @Test
    fun queueFlagsAreCopied() {
        val n = nowPlayingOf(machine(PlaybackStatus.Paused), PlayerQueueState(hasPrevious = false, hasNext = true))
        assertFalse(n.hasPrevious)
        assertTrue(n.hasNext)
    }

    @Test
    fun durationPrefersEngineThenTrackThenZero() {
        assertEquals(123_500L, nowPlayingOf(machine(PlaybackStatus.Playing, duration = 123.5), queue).durationMs)
        assertEquals(200_000L, nowPlayingOf(machine(PlaybackStatus.Playing, duration = null), queue).durationMs)
        assertEquals(200_000L, nowPlayingOf(machine(PlaybackStatus.Playing, duration = Double.NaN), queue).durationMs)
    }

    @Test
    fun unknownDurationIsZero() {
        val state = machine(PlaybackStatus.Playing)
        val noDuration =
            state.copy(playback = state.playback.copy(currentTrack = track(1, durationSeconds = null)))
        assertEquals(0L, nowPlayingOf(noDuration, queue).durationMs)
    }

    private fun positionMsOf(
        position: Double,
        duration: Double? = null,
    ) = nowPlayingOf(machine(PlaybackStatus.Playing, position = position, duration = duration), queue).positionMs

    @Test
    fun positionIsClampedToDurationAndSanitized() {
        assertEquals(42_000L, positionMsOf(42.0, duration = 100.0))
        assertEquals(100_000L, positionMsOf(500.0, duration = 100.0))
        assertEquals(0L, positionMsOf(-3.0, duration = 100.0))
        assertEquals(0L, positionMsOf(Double.NaN))
        assertEquals(0L, positionMsOf(Double.POSITIVE_INFINITY))
        assertEquals(7_000L, positionMsOf(7.0)) // durasi dari lagu (200 dtk): posisi apa adanya
    }

    @Test
    fun interruptionFlagFollowsState() {
        assertFalse(nowPlayingOf(machine(PlaybackStatus.Paused), queue).interrupted)
        val interrupted = machine(PlaybackStatus.Paused, interruption = Interruption(resumeWanted = true, atMs = 1L))
        assertTrue(nowPlayingOf(interrupted, queue).interrupted)
    }

    @Test
    fun coverUrlIsCopiedAsIs() {
        val state = machine(PlaybackStatus.Playing)
        assertNull(nowPlayingOf(state, queue).coverUrl)
        val covered = track(1).copy(coverUrl = "https://c/1")
        val withCover = state.copy(playback = state.playback.copy(currentTrack = covered))
        assertEquals("https://c/1", nowPlayingOf(withCover, queue).coverUrl)
    }

    @Test
    fun shuffleFollowsQueueState() {
        val m = machine(PlaybackStatus.Playing, wants = true)
        assertFalse(nowPlayingOf(m, queue).shuffle)
        assertTrue(nowPlayingOf(m, queue.copy(shuffle = true)).shuffle)
        assertFalse(NowPlaying.None.shuffle)
    }
}
