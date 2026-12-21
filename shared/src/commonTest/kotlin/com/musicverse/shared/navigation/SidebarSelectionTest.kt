package com.musicverse.shared.navigation

import kotlin.test.Test
import kotlin.test.assertEquals

class SidebarSelectionTest {
    private val theme = AppRoute.Settings(SettingsSection.Theme)
    private val shortcuts = listOf(AppRoute.History, AppRoute.Recap, theme, AppRoute.Settings())

    @Test
    fun exactShortcutWinsOverOwningTab() {
        assertEquals(
            SidebarTarget.Shortcut(AppRoute.History),
            sidebarActive(AppRoute.History, TopLevelTab.Library, shortcuts),
        )
        assertEquals(SidebarTarget.Shortcut(theme), sidebarActive(theme, TopLevelTab.Home, shortcuts))
        assertEquals(
            SidebarTarget.Shortcut(AppRoute.Settings()),
            sidebarActive(AppRoute.Settings(), TopLevelTab.Home, shortcuts),
        )
    }

    @Test
    fun otherSettingsPagesHighlightPlainSettings() {
        assertEquals(
            SidebarTarget.Shortcut(AppRoute.Settings()),
            sidebarActive(AppRoute.Settings(SettingsSection.Backup), TopLevelTab.Library, shortcuts),
        )
    }

    @Test
    fun otherwiseTheSelectedTab() {
        assertEquals(SidebarTarget.Tab(TopLevelTab.Library), sidebarActive(AppRoute.Library, TopLevelTab.Library, shortcuts))
        assertEquals(
            SidebarTarget.Tab(TopLevelTab.Library),
            sidebarActive(AppRoute.MyPlaylist("x"), TopLevelTab.Library, shortcuts),
        )
        assertEquals(
            SidebarTarget.Tab(TopLevelTab.Explore),
            sidebarActive(AppRoute.Search(SearchView.All), TopLevelTab.Explore, shortcuts),
        )
        // Tanpa pintasan Pengaturan sama sekali, halaman pengaturan menyorot tab terpilih.
        assertEquals(
            SidebarTarget.Tab(TopLevelTab.Home),
            sidebarActive(AppRoute.Settings(), TopLevelTab.Home, emptyList()),
        )
    }
}
