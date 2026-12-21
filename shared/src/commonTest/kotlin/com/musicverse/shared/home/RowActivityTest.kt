package com.musicverse.shared.home

import com.musicverse.shared.domain.player.PlaybackStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RowActivityTest {
    @Test
    fun mappingMatchesLegacy() {
        assertEquals(RowActivity.None, rowActivityOf(PlaybackStatus.Idle))
        for (s in listOf(PlaybackStatus.Resolving, PlaybackStatus.Loading, PlaybackStatus.Buffering)) {
            assertEquals(RowActivity.Loading, rowActivityOf(s), s.name)
        }
        assertEquals(RowActivity.Playing, rowActivityOf(PlaybackStatus.Playing))
        assertEquals(RowActivity.Paused, rowActivityOf(PlaybackStatus.Paused))
        assertEquals(RowActivity.Ended, rowActivityOf(PlaybackStatus.Ended))
        assertEquals(RowActivity.Error, rowActivityOf(PlaybackStatus.Error))
    }

    @Test
    fun badgeOnlyForPlayingOrPaused() {
        assertTrue(RowActivity.Playing.showsBadge)
        assertTrue(RowActivity.Paused.showsBadge)
        for (a in listOf(RowActivity.None, RowActivity.Loading, RowActivity.Ended, RowActivity.Error)) {
            assertFalse(a.showsBadge, a.name)
        }
    }
}
