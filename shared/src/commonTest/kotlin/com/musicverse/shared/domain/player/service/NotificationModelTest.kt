package com.musicverse.shared.domain.player.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NotificationModelTest {
    private fun now(
        playing: Boolean = false,
        loading: Boolean = false,
        previous: Boolean = false,
        next: Boolean = false,
        duration: Long = 0L,
        hasMedia: Boolean = true,
    ) = NowPlaying.None.copy(
        hasMedia = hasMedia,
        playing = playing,
        loading = loading,
        hasPrevious = previous,
        hasNext = next,
        durationMs = duration,
    )

    private fun layout(vararg buttons: NotificationButton) = buttons.toList()

    // ---------------------------------------------------------------- tombol notifikasi

    @Test
    fun playingWithBothNeighbours() {
        val l = notificationLayoutOf(now(playing = true, previous = true, next = true))
        assertEquals(
            layout(NotificationButton.Previous, NotificationButton.Pause, NotificationButton.Next),
            l.buttons,
        )
        assertEquals(listOf(0, 1, 2), l.compact)
    }

    @Test
    fun pausedAddsCloseAndShowsPlay() {
        val l = notificationLayoutOf(now(playing = false, previous = true, next = true))
        assertEquals(
            layout(
                NotificationButton.Previous,
                NotificationButton.Play,
                NotificationButton.Next,
                NotificationButton.Close,
            ),
            l.buttons,
        )
        assertEquals(listOf(0, 1, 2), l.compact) // Tutup tidak masuk tampilan ringkas
    }

    @Test
    fun onlyPlayWhenNoNeighbours() {
        val playing = notificationLayoutOf(now(playing = true))
        assertEquals(layout(NotificationButton.Pause), playing.buttons)
        assertEquals(listOf(0), playing.compact)
        val paused = notificationLayoutOf(now(playing = false))
        assertEquals(layout(NotificationButton.Play, NotificationButton.Close), paused.buttons)
        assertEquals(listOf(0), paused.compact)
    }

    @Test
    fun compactIndicesSkipMissingNeighbours() {
        val onlyNext = notificationLayoutOf(now(playing = true, next = true))
        assertEquals(layout(NotificationButton.Pause, NotificationButton.Next), onlyNext.buttons)
        assertEquals(listOf(0, 1), onlyNext.compact)
        val onlyPrevious = notificationLayoutOf(now(playing = true, previous = true))
        assertEquals(layout(NotificationButton.Previous, NotificationButton.Pause), onlyPrevious.buttons)
        assertEquals(listOf(0, 1), onlyPrevious.compact)
    }

    @Test
    fun loadingWhilePlayingStillShowsPause() {
        val l = notificationLayoutOf(now(playing = true, loading = true))
        assertEquals(layout(NotificationButton.Pause), l.buttons)
    }

    // ---------------------------------------------------------------- aksi sesi

    @Test
    fun baseActionsAlwaysPresentWithMedia() {
        assertEquals(
            setOf(SessionAction.Play, SessionAction.Pause, SessionAction.PlayPause, SessionAction.Stop),
            sessionActionsOf(now()),
        )
    }

    @Test
    fun seekNeedsKnownDuration() {
        assertFalse(SessionAction.SeekTo in sessionActionsOf(now(duration = 0L)))
        assertTrue(SessionAction.SeekTo in sessionActionsOf(now(duration = 1L)))
    }

    @Test
    fun skipActionsFollowNeighbours() {
        val both = sessionActionsOf(now(previous = true, next = true))
        assertTrue(SessionAction.SkipToNext in both && SessionAction.SkipToPrevious in both)
        val none = sessionActionsOf(now())
        assertFalse(SessionAction.SkipToNext in none || SessionAction.SkipToPrevious in none)
    }

    @Test
    fun noMediaMeansNoActions() {
        assertEquals(emptySet(), sessionActionsOf(NowPlaying.None))
    }

    // ---------------------------------------------------------------- jenis keadaan sesi

    @Test
    fun sessionKindAndSpeed() {
        assertEquals(SessionPlaybackKind.None, sessionKindOf(NowPlaying.None))
        assertEquals(SessionPlaybackKind.Paused, sessionKindOf(now(playing = false)))
        assertEquals(SessionPlaybackKind.Buffering, sessionKindOf(now(playing = true, loading = true)))
        assertEquals(SessionPlaybackKind.Playing, sessionKindOf(now(playing = true)))
        assertEquals(1f, sessionSpeedOf(now(playing = true)))
        assertEquals(0f, sessionSpeedOf(now(playing = true, loading = true)))
        assertEquals(0f, sessionSpeedOf(now(playing = false)))
        assertEquals(0f, sessionSpeedOf(NowPlaying.None))
    }

    // ---------------------------------------------------------------- geser notifikasi

    private fun keep(
        interrupted: Boolean = false,
        waiting: Boolean = false,
        since: Long? = null,
    ) = shouldKeepAfterSwipe(true, interrupted, waiting, since)

    @Test
    fun swipeWithoutMediaNeverKeeps() {
        assertFalse(
            shouldKeepAfterSwipe(
                hasMedia = false,
                interrupted = true,
                waitingForInterruption = true,
                msSinceInterrupted = 0L,
            ),
        )
    }

    @Test
    fun swipeKeepsWhileInterruptedOrWaiting() {
        assertTrue(keep(interrupted = true))
        assertTrue(keep(waiting = true))
    }

    @Test
    fun swipeKeepsWithinGraceWindowOnly() {
        assertTrue(keep(since = 0L))
        assertTrue(keep(since = SWIPE_GRACE_MS - 1))
        assertFalse(keep(since = SWIPE_GRACE_MS))
        assertFalse(keep(since = null))
        assertFalse(keep(since = -1L))
    }

    @Test
    fun graceWindowIsThreeMinutes() {
        assertEquals(180_000L, SWIPE_GRACE_MS)
    }
}
