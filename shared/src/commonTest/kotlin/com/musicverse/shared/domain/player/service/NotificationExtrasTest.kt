package com.musicverse.shared.domain.player.service

import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationExtrasTest {
    private fun now(
        playing: Boolean,
        previous: Boolean = true,
        next: Boolean = true,
    ) = NowPlaying.None.copy(hasMedia = true, playing = playing, hasPrevious = previous, hasNext = next)

    private val both = listOf(NotificationExtra.Repeat, NotificationExtra.Like)

    @Test
    fun likeAndShuffleByDefault() {
        assertEquals(listOf(NotificationExtra.Like, NotificationExtra.Shuffle), readExtras(null))
        assertEquals(emptyList(), readExtras(""))
        assertEquals(emptyList(), readExtras("bukan json"))
    }

    @Test
    fun roundTrip() {
        assertEquals(both, readExtras(extrasText(both)))
        assertEquals(listOf(NotificationExtra.Like), readExtras(extrasText(listOf(NotificationExtra.Like))))
    }

    @Test
    fun readIgnoresUnknownAndCapsAtTwo() {
        val raw = "{\"extras\":[\"like\",\"warp\",\"like\",\"repeat\",\"repeat\"]}"
        assertEquals(listOf(NotificationExtra.Like, NotificationExtra.Repeat), readExtras(raw))
    }

    @Test
    fun toggleRespectsLimit() {
        val one = listOf(NotificationExtra.Repeat)
        assertEquals(both, toggledExtras(one, NotificationExtra.Like, true))
        assertEquals(one, toggledExtras(both, NotificationExtra.Like, false))
        assertEquals(one, toggledExtras(one, NotificationExtra.Repeat, true))
    }

    @Test
    fun enablingBeyondLimitIsRejected() {
        // Hanya ada dua jenis tombol, jadi batas diuji lewat daftar yang sudah penuh + jenis yang sama diaktifkan lagi.
        assertEquals(both, toggledExtras(both, NotificationExtra.Repeat, true))
        assertEquals(both, normalizeExtras(both + both))
    }

    @Test
    fun playingShowsBothExtrasAfterNext() {
        val l = notificationLayoutOf(now(playing = true), both)
        assertEquals(
            listOf(
                NotificationButton.Previous,
                NotificationButton.Pause,
                NotificationButton.Next,
                NotificationButton.Repeat,
                NotificationButton.Like,
            ),
            l.buttons,
        )
        assertEquals(listOf(0, 1, 2), l.compact)
    }

    @Test
    fun pausedKeepsCloseAndNeverExceedsFive() {
        val l = notificationLayoutOf(now(playing = false), both)
        assertEquals(
            listOf(
                NotificationButton.Previous,
                NotificationButton.Play,
                NotificationButton.Next,
                NotificationButton.Repeat,
                NotificationButton.Close,
            ),
            l.buttons,
        )
        assertEquals(MAX_NOTIFICATION_BUTTONS, l.buttons.size)
    }

    @Test
    fun pausedWithoutNeighboursFitsEverything() {
        val l = notificationLayoutOf(now(playing = false, previous = false, next = false), both)
        assertEquals(
            listOf(NotificationButton.Play, NotificationButton.Repeat, NotificationButton.Like, NotificationButton.Close),
            l.buttons,
        )
    }

    @Test
    fun noExtrasKeepsOldLayout() {
        assertEquals(
            listOf(NotificationButton.Previous, NotificationButton.Pause, NotificationButton.Next),
            notificationLayoutOf(now(playing = true)).buttons,
        )
    }

    @Test
    fun shuffleExtraRoundTripsAndKeepsTheLimit() {
        val shuffleAndLike = listOf(NotificationExtra.Shuffle, NotificationExtra.Like)
        assertEquals(shuffleAndLike, readExtras(extrasText(shuffleAndLike)))
        assertEquals("{\"extras\":[\"shuffle\"]}", extrasText(listOf(NotificationExtra.Shuffle)))
        // Sudah penuh (2): menyalakan Acak ditolak; ukuran tidak pernah lewat batas.
        assertEquals(null, toggledExtras(both, NotificationExtra.Shuffle, true))
        assertEquals(MAX_NOTIFICATION_EXTRAS, normalizeExtras(both + NotificationExtra.Shuffle).size)
    }

    @Test
    fun shuffleButtonSitsAfterNext() {
        val l = notificationLayoutOf(now(playing = true), listOf(NotificationExtra.Shuffle))
        assertEquals(
            listOf(NotificationButton.Previous, NotificationButton.Pause, NotificationButton.Next, NotificationButton.Shuffle),
            l.buttons,
        )
        assertEquals(listOf(0, 1, 2), l.compact)
    }

    @Test
    fun pausedWithShuffleAndRepeatStillKeepsCloseWithinFive() {
        val l =
            notificationLayoutOf(now(playing = false), listOf(NotificationExtra.Shuffle, NotificationExtra.Repeat))
        assertEquals(MAX_NOTIFICATION_BUTTONS, l.buttons.size)
        assertEquals(NotificationButton.Close, l.buttons.last())
        assertEquals(listOf(NotificationButton.Shuffle), l.buttons.filter { it == NotificationButton.Shuffle })
    }
}
