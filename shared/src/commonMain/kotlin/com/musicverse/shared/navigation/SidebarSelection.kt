package com.musicverse.shared.navigation

/** Butir sidebar yang disorot: salah satu tab, atau salah satu pintasan di bawahnya. */
sealed interface SidebarTarget {
    data class Tab(
        val tab: TopLevelTab,
    ) : SidebarTarget

    data class Shortcut(
        val route: AppRoute,
    ) : SidebarTarget
}

/**
 * Tepat satu butir sidebar disorot. Pintasan menang bila rute teratas sama persis dengannya; sub-halaman
 * Pengaturan yang tidak punya pintasan sendiri menyorot pintasan "Pengaturan" polos (bila ada). Selain itu yang
 * disorot tab [selectedTab]. Tanpa aturan ini Riwayat akan menyorot Pustaka dan Riwayat sekaligus.
 */
fun sidebarActive(
    top: AppRoute,
    selectedTab: TopLevelTab,
    shortcuts: List<AppRoute>,
): SidebarTarget {
    shortcuts.firstOrNull { it == top }?.let { return SidebarTarget.Shortcut(it) }
    if (top is AppRoute.Settings) {
        shortcuts.firstOrNull { it == AppRoute.Settings() }?.let { return SidebarTarget.Shortcut(it) }
    }
    return SidebarTarget.Tab(selectedTab)
}
