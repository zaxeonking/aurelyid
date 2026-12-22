package id.my.aurely.shared.navigation

sealed interface SidebarTarget {
    data class Tab(
        val tab: TopLevelTab,
    ) : SidebarTarget

    data class Shortcut(
        val route: AppRoute,
    ) : SidebarTarget
}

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
