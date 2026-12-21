package com.musicverse.shared.together

import com.musicverse.shared.domain.player.UserAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TogetherGuestLockTest {
    @Test
    fun transportActionsAreLocked() {
        val locked =
            listOf(
                UserAction.Pause,
                UserAction.Resume,
                UserAction.TogglePlayPause,
                UserAction.Next,
                UserAction.Previous,
                UserAction.ToggleShuffle,
                UserAction.CycleRepeat,
                UserAction.Seek(12.0),
                UserAction.PlayQueueItem(2),
            )
        locked.forEach { assertTrue(isGuestLockedAction(it), "harus terkunci: $it") }
    }

    @Test
    fun stopAndRetryAreNotLocked() {
        assertFalse(isGuestLockedAction(UserAction.Stop))
        assertFalse(isGuestLockedAction(UserAction.Retry))
    }

    @Test
    fun onlyGuestStatusesLock() {
        val members = emptyList<TogetherMember>()
        val guest = TogetherStatus.InRoom(code = "abc234", you = "m1", role = TogetherRole.Guest, members = members)
        val host = TogetherStatus.InRoom(code = "abc234", you = "m1", role = TogetherRole.Host, members = members)
        assertTrue(guest.locksGuestControls())
        assertFalse(host.locksGuestControls())
        assertTrue(TogetherStatus.Reconnecting("abc234", TogetherRole.Guest).locksGuestControls())
        assertFalse(TogetherStatus.Reconnecting("abc234", TogetherRole.Host).locksGuestControls())
        assertFalse(TogetherStatus.Ended("host_left").locksGuestControls())
        assertEquals(false, TogetherStatus.Failed("full").locksGuestControls())
    }
}
