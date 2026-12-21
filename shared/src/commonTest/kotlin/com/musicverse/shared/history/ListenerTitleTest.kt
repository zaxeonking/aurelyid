package com.musicverse.shared.history

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ListenerTitleTest {
    @Test
    fun score_adds_songs_and_plays() {
        assertEquals(1500, listenerScore(978, 522))
        assertEquals(978, listenerScore(978, -5))
    }

    @Test
    fun thresholds() {
        assertEquals(ListenerTitle.NewListener, listenerTitleOf(49))
        assertEquals(ListenerTitle.TuneLover, listenerTitleOf(50))
        assertEquals(ListenerTitle.MelodyCollector, listenerTitleOf(1000))
        assertEquals(ListenerTitle.MelodyCollector, listenerTitleOf(1999))
        assertEquals(ListenerTitle.RhythmKeeper, listenerTitleOf(2000))
        assertEquals(ListenerTitle.Infinity, listenerTitleOf(1_000_000))
    }

    @Test
    fun ranges() {
        assertEquals(1999, ListenerTitle.MelodyCollector.maxSongs)
        assertNull(ListenerTitle.Infinity.maxSongs)
        assertNull(ListenerTitle.Infinity.next)
    }
}
