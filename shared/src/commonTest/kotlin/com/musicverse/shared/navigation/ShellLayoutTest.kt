package com.musicverse.shared.navigation

import kotlin.test.Test
import kotlin.test.assertEquals

class ShellLayoutTest {
    @Test
    fun breakpointIsLgAt1024() {
        assertEquals(ShellLayout.BottomBar, shellLayoutFor(360f))
        assertEquals(ShellLayout.BottomBar, shellLayoutFor(599.9f))
        assertEquals(ShellLayout.Rail, shellLayoutFor(600f))
        assertEquals(ShellLayout.Rail, shellLayoutFor(1023.9f))
        assertEquals(ShellLayout.Sidebar, shellLayoutFor(1024f))
        assertEquals(ShellLayout.Sidebar, shellLayoutFor(1920f))
    }

    @Test
    fun miniPlayerPresentationRules() {
        val bar = ShellLayout.BottomBar
        val wide = ShellLayout.Sidebar
        assertEquals(MiniPlayerPresentation.Hidden, miniPlayerPresentation(bar, false, false, false))
        assertEquals(MiniPlayerPresentation.Hidden, miniPlayerPresentation(wide, false, true, true))
        assertEquals(MiniPlayerPresentation.Card, miniPlayerPresentation(bar, true, false, false))
        assertEquals(MiniPlayerPresentation.Bubble, miniPlayerPresentation(bar, true, true, false))
        assertEquals(MiniPlayerPresentation.Bubble, miniPlayerPresentation(bar, true, false, true))
        assertEquals(MiniPlayerPresentation.Card, miniPlayerPresentation(wide, true, true, false))
        assertEquals(MiniPlayerPresentation.Bubble, miniPlayerPresentation(wide, true, false, true))
    }

    @Test
    fun scrollingTurnsCardIntoDiscOnPhoneOnly() {
        val bar = ShellLayout.BottomBar
        val wide = ShellLayout.Sidebar
        assertEquals(MiniPlayerPresentation.Bubble, miniPlayerPresentation(bar, true, false, false, scrolling = true))
        assertEquals(MiniPlayerPresentation.Card, miniPlayerPresentation(bar, true, false, false, scrolling = false))
        assertEquals(MiniPlayerPresentation.Card, miniPlayerPresentation(wide, true, false, false, scrolling = true))
        assertEquals(MiniPlayerPresentation.Hidden, miniPlayerPresentation(bar, false, false, false, scrolling = true))
    }

    @Test
    fun settingsLocksPlayerToDiscOnPhoneOnly() {
        val bar = ShellLayout.BottomBar
        val wide = ShellLayout.Sidebar
        assertEquals(MiniPlayerPresentation.Bubble, miniPlayerPresentation(bar, true, false, false, lockedDisc = true))
        assertEquals(MiniPlayerPresentation.Card, miniPlayerPresentation(wide, true, false, false, lockedDisc = true))
        assertEquals(MiniPlayerPresentation.Hidden, miniPlayerPresentation(bar, false, false, false, lockedDisc = true))
        assertEquals(MiniPlayerPresentation.Card, miniPlayerPresentation(bar, true, false, false, lockedDisc = false))
    }

    @Test
    fun contentBottomPaddingFollowsDockAndPlayer() {
        val none = MiniPlayerPresentation.Hidden
        val card = MiniPlayerPresentation.Card
        assertEquals(96f + 72f + 24f, ShellMetrics.contentBottomPaddingDp(ShellLayout.BottomBar, none, false, 24f))
        assertEquals(160f + 72f, ShellMetrics.contentBottomPaddingDp(ShellLayout.BottomBar, card, false, 0f))
        // Keyboard terbuka: dok hilang.
        assertEquals(96f, ShellMetrics.contentBottomPaddingDp(ShellLayout.BottomBar, none, true, 24f))
        // Layar lebar: tanpa dok.
        assertEquals(160f, ShellMetrics.contentBottomPaddingDp(ShellLayout.Sidebar, card, false, 24f))
        // Tablet (rail): juga tanpa dok.
        assertEquals(160f, ShellMetrics.contentBottomPaddingDp(ShellLayout.Rail, card, false, 24f))
        assertEquals(24f, ShellMetrics.contentGutterDp(ShellLayout.Rail))
        assertEquals(96f, ShellMetrics.contentBottomPaddingDp(ShellLayout.Sidebar, MiniPlayerPresentation.Bubble, false, 0f))
    }

    @Test
    fun gutters() {
        assertEquals(16f, ShellMetrics.contentGutterDp(ShellLayout.BottomBar))
        assertEquals(32f, ShellMetrics.contentGutterDp(ShellLayout.Sidebar))
    }

    @Test
    fun railBehavesLikeWideForMiniPlayer() {
        val rail = ShellLayout.Rail
        assertEquals(MiniPlayerPresentation.Card, miniPlayerPresentation(rail, true, true, false))
        assertEquals(MiniPlayerPresentation.Card, miniPlayerPresentation(rail, true, false, false, scrolling = true))
        assertEquals(MiniPlayerPresentation.Card, miniPlayerPresentation(rail, true, false, false, lockedDisc = true))
        assertEquals(MiniPlayerPresentation.Bubble, miniPlayerPresentation(rail, true, false, true))
    }
}
