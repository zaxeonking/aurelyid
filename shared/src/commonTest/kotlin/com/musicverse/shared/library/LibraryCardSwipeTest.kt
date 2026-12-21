package com.musicverse.shared.library

import com.musicverse.shared.core.error.StorageHealth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LibraryCardSwipeTest {
    @Test
    fun swipeOutsideModeEntersAndSelects() {
        val s = SelectionState<String>().swipeSelect("a", locked = false)
        assertTrue(s.active)
        assertEquals(setOf("a"), s.selected)
    }

    @Test
    fun swipeOnSelectedCardUnselectsAndLastOneClosesMode() {
        val s = SelectionState<String>().swipeSelect("a", false).swipeSelect("b", false)
        val one = s.swipeSelect("a", false)
        assertTrue(one.active)
        assertEquals(setOf("b"), one.selected)
        val none = one.swipeSelect("b", false)
        assertFalse(none.active)
        assertEquals(0, none.count)
    }

    @Test
    fun lockedCardIsIgnored() {
        val idle = SelectionState<String>()
        assertSame(idle, idle.swipeSelect("liked", locked = true))
        val on = idle.swipeSelect("a", false)
        assertSame(on, on.swipeSelect("liked", locked = true))
        assertSame(on, on.tapSelect("liked", locked = true))
    }

    @Test
    fun tapOutsideModeDoesNothingAndTapInsideToggles() {
        val idle = SelectionState<String>()
        assertSame(idle, idle.tapSelect("a", false))
        val on = idle.swipeSelect("a", false)
        assertEquals(setOf("a", "b"), on.tapSelect("b", false).selected)
        assertFalse(on.tapSelect("a", false).active)
    }

    @Test
    fun hints() {
        assertEquals(SwipeHint.Builtin, playlistSwipeHint(selecting = true, selected = true, locked = true))
        assertEquals(SwipeHint.Unselect, playlistSwipeHint(selecting = true, selected = true, locked = false))
        assertEquals(SwipeHint.Select, playlistSwipeHint(selecting = true, selected = false, locked = false))
        assertEquals(SwipeHint.Select, playlistSwipeHint(selecting = false, selected = true, locked = false))
    }

    @Test
    fun mergeHealthPrecedence() {
        val ok = StorageHealth.Ok
        val rec = StorageHealth.Recovered
        val un = StorageHealth.Unavailable
        assertEquals(ok, mergeStorageHealth(ok, ok))
        assertEquals(rec, mergeStorageHealth(ok, rec))
        assertEquals(rec, mergeStorageHealth(rec, ok))
        assertEquals(un, mergeStorageHealth(rec, un))
        assertEquals(un, mergeStorageHealth(un, ok))
    }
}
