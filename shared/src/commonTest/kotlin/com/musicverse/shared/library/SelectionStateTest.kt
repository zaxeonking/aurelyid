package com.musicverse.shared.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SelectionStateTest {
    @Test
    fun tapOutsideModeDoesNothing() {
        val s = SelectionState<String>()
        assertSame(s, s.toggle("a"))
    }

    @Test
    fun longPressEntersAndSelects() {
        val s = SelectionState<String>().longPress("a")
        assertTrue(s.active)
        assertEquals(setOf("a"), s.selected)
        assertEquals(setOf("a"), s.longPress("a").selected)
    }

    @Test
    fun togglingToEmptyKeepsModeUntilExit() {
        val s = SelectionState<String>().longPress("a").toggle("a")
        assertTrue(s.active)
        assertEquals(0, s.count)
        assertFalse(s.exit().active)
    }

    @Test
    fun swipeToggleFlipsInBothDirectionsInsideMode() {
        val s = SelectionState<String>().enter().swipeToggle("a").swipeToggle("b")
        assertEquals(listOf("a", "b"), s.selected.toList())
        assertEquals(listOf("b"), s.swipeToggle("a").selected.toList())
    }

    @Test
    fun swipeToggleOutsideModeIsNoop() {
        val s = SelectionState<String>()
        assertSame(s, s.swipeToggle("a"))
    }

    @Test
    fun retainDropsVanishedKeysButKeepsMode() {
        val s = SelectionState<String>().selectAll(listOf("a", "b", "c")).retain(listOf("b", "c", "d"))
        assertEquals(listOf("b", "c"), s.selected.toList())
        assertTrue(s.active)
        assertSame(s, s.retain(listOf("b", "c")))
    }
}
