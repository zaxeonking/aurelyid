package id.my.aurely.shared.search

import id.my.aurely.shared.navigation.AppRoute
import id.my.aurely.shared.navigation.SearchView

sealed interface SearchBody {
    data object ArtistResults : SearchBody

    data object PodcastResults : SearchBody

    data object TrackResults : SearchBody

    data object AllSongs : SearchBody

    data class Detail(
        val view: SearchView,
        val id: String,
    ) : SearchBody

    data object Browse : SearchBody
}

fun searchBody(
    mode: SearchMode,
    trackResultsOpened: Boolean,
    route: AppRoute.Search,
): SearchBody {
    if (mode == SearchMode.Artist) return SearchBody.ArtistResults
    if (mode == SearchMode.Podcast) return SearchBody.PodcastResults
    if (trackResultsOpened) return SearchBody.TrackResults
    val view = route.view ?: return SearchBody.Browse
    if (view == SearchView.All) return SearchBody.AllSongs
    val id = route.id
    return if (id.isNullOrEmpty()) SearchBody.Browse else SearchBody.Detail(view, id)
}
