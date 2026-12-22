package id.my.aurely.app.shell

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import id.my.aurely.app.R
import id.my.aurely.shared.navigation.AppRoute
import id.my.aurely.shared.navigation.SettingsSection
import id.my.aurely.shared.navigation.TopLevelTab

@StringRes
fun TopLevelTab.labelRes(): Int =
    when (this) {
        TopLevelTab.Home -> R.string.nav_home
        TopLevelTab.Explore -> R.string.nav_explore
        TopLevelTab.Library -> R.string.nav_library
        TopLevelTab.Downloads -> R.string.nav_downloads
    }

fun TopLevelTab.icon(): ImageVector =
    when (this) {
        TopLevelTab.Home -> ShellIcons.Home
        TopLevelTab.Explore -> ShellIcons.Compass
        TopLevelTab.Library -> ShellIcons.Library
        TopLevelTab.Downloads -> ShellIcons.Download
    }

@StringRes
fun AppRoute.titleRes(): Int =
    when (this) {
        AppRoute.Home -> R.string.nav_home
        is AppRoute.Search -> R.string.nav_explore
        AppRoute.Library -> R.string.nav_library
        AppRoute.Downloads -> R.string.nav_downloads
        is AppRoute.Settings -> section?.titleRes() ?: R.string.nav_settings
        AppRoute.History -> R.string.nav_history
        AppRoute.Recap -> R.string.nav_recap
        AppRoute.Browse -> R.string.nav_browse
        AppRoute.Together -> R.string.together_title
        AppRoute.Podcasts -> R.string.nav_podcasts
        is AppRoute.MyPlaylist -> R.string.nav_my_playlist
        is AppRoute.ImportShare -> R.string.shareimport_title
        is AppRoute.RemoteLibrary ->
            id.my.aurely.app.ui.settings.providerNameRes(provider)
    }

@StringRes
fun SettingsSection.titleRes(): Int =
    when (this) {
        SettingsSection.Downloads -> R.string.settings_section_downloads
        SettingsSection.Playback -> R.string.settings_section_playback
        SettingsSection.Playlist -> R.string.settings_section_playlist
        SettingsSection.Accounts -> R.string.settings_section_accounts
        SettingsSection.Profile -> R.string.settings_section_profile
        SettingsSection.Equalizer -> R.string.settings_section_equalizer
        SettingsSection.EqualizerGraph -> R.string.settings_section_equalizer_graph
        SettingsSection.Backup -> R.string.settings_section_backup
        SettingsSection.Theme -> R.string.nav_theme
        SettingsSection.Update -> R.string.settings_section_update
        SettingsSection.Privacy -> R.string.settings_section_privacy
        SettingsSection.Terms -> R.string.settings_section_terms
    }

data class SidebarShortcut(
    val route: AppRoute,
    val icon: ImageVector,
    @StringRes val label: Int,
)

val SidebarShortcuts: List<SidebarShortcut> =
    listOf(
        SidebarShortcut(AppRoute.History, ShellIcons.History, R.string.nav_history),
        SidebarShortcut(AppRoute.Recap, ShellIcons.Chart, R.string.nav_recap),
        SidebarShortcut(AppRoute.Settings(SettingsSection.Theme), ShellIcons.Palette, R.string.nav_theme),
        SidebarShortcut(AppRoute.Settings(), ShellIcons.Settings, R.string.nav_settings),
    )
