package id.my.aurely.shared.navigation

import id.my.aurely.shared.core.text.encodeUriComponent

enum class SearchView(
    val key: String,
) {
    All("all"),
    Mood("mood"),
    Genre("genre"),
    Playlist("playlist"),
    Album("album"),
    ;

    companion object {
        fun fromKey(key: String?): SearchView? = entries.firstOrNull { it.key == key }
    }
}

enum class SettingsSection(
    val key: String,
) {
    Downloads("downloads"),
    Playback("playback"),
    Playlist("playlist"),
    Accounts("accounts"),
    Profile("profile"),
    Equalizer("equalizer"),

    EqualizerGraph("equalizer-graph"),
    Backup("backup"),
    Theme("theme"),
    Update("update"),
    Privacy("privacy"),
    Terms("terms"),
    ;

    companion object {
        fun fromKey(key: String?): SettingsSection? = entries.firstOrNull { it.key == key }
    }
}

sealed interface AppRoute {
    data object Home : AppRoute

    data class Search(
        val view: SearchView? = null,
        val id: String? = null,
    ) : AppRoute

    data object Library : AppRoute

    data object Downloads : AppRoute

    data class Settings(
        val section: SettingsSection? = null,
    ) : AppRoute

    data object History : AppRoute

    data object Recap : AppRoute

    data object Browse : AppRoute

    data object Together : AppRoute

    data object Podcasts : AppRoute

    data class RemoteLibrary(
        val provider: id.my.aurely.shared.sync.SyncProvider,
    ) : AppRoute

    data class MyPlaylist(
        val id: String,
    ) : AppRoute

    data class ImportShare(
        val code: String,
    ) : AppRoute
}

val AppRoute.path: String
    get() =
        when (this) {
            AppRoute.Home -> "/"
            is AppRoute.Search ->
                if (view == null) {
                    "/search"
                } else {
                    "/search?view=${view.key}" + if (id.isNullOrEmpty()) "" else "&id=${encodeUriComponent(id)}"
                }
            AppRoute.Library -> "/library"
            AppRoute.Downloads -> "/downloads"
            is AppRoute.Settings -> if (section == null) "/settings" else "/settings/${section.key}"
            AppRoute.History -> "/history"
            AppRoute.Recap -> "/history/recap"
            AppRoute.Browse -> "/browse"
            AppRoute.Together -> "/together"
            AppRoute.Podcasts -> "/podcasts"
            is AppRoute.RemoteLibrary -> "/remote/${provider.key}"
            is AppRoute.MyPlaylist -> "/my/${encodeUriComponent(id)}"
            is AppRoute.ImportShare -> "/p/$code"
        }

data class NavFeatures(
    val downloads: Boolean = true,
    val settings: Boolean = true,
) {
    fun resolve(route: AppRoute): AppRoute =
        when {
            route is AppRoute.Downloads && !downloads -> AppRoute.Library
            route is AppRoute.Settings && !settings -> AppRoute.Home
            else -> route
        }

    companion object {
        val Android = NavFeatures(downloads = true, settings = true)
    }
}

fun parentOf(route: AppRoute): AppRoute? =
    when (route) {
        AppRoute.Home -> null
        is AppRoute.Search -> if (route.view == null) AppRoute.Home else AppRoute.Search()
        AppRoute.Library -> AppRoute.Home
        AppRoute.Downloads -> AppRoute.Home
        is AppRoute.Settings ->
            when (route.section) {
                null -> AppRoute.Home
                SettingsSection.EqualizerGraph -> AppRoute.Settings(SettingsSection.Equalizer)
                else -> AppRoute.Settings()
            }
        AppRoute.History -> AppRoute.Library
        AppRoute.Recap -> AppRoute.History
        AppRoute.Browse -> AppRoute.Library
        AppRoute.Together -> AppRoute.Home
        AppRoute.Podcasts -> AppRoute.Library
        is AppRoute.RemoteLibrary -> AppRoute.Library
        is AppRoute.MyPlaylist -> AppRoute.Library
        is AppRoute.ImportShare -> AppRoute.Library
    }

internal fun ancestryOf(route: AppRoute): List<AppRoute> {
    val chain = ArrayDeque<AppRoute>()
    var current: AppRoute? = route
    while (current != null && current != AppRoute.Home) {
        chain.addFirst(current)
        current = parentOf(current)
    }
    return chain.toList()
}
