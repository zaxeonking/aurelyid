package id.my.aurely.shared.home

import id.my.aurely.shared.domain.catalog.NewAlbumHit
import id.my.aurely.shared.domain.catalog.PlaylistHit
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.navigation.AppRoute
import id.my.aurely.shared.navigation.SearchView

const val CHART_PREVIEW = 6

const val MIN_ITEMS_FOR_COMPOSED_LAYOUT = 3

sealed interface ShelfData {
    val size: Int

    data class Playlists(
        val items: List<PlaylistHit>,
    ) : ShelfData {
        override val size: Int get() = items.size
    }

    data class Albums(
        val items: List<NewAlbumHit>,
    ) : ShelfData {
        override val size: Int get() = items.size
    }

    data class Tracks(
        val items: List<Track>,
    ) : ShelfData {
        override val size: Int get() = items.size
    }
}

sealed interface ShelfState {
    data object Idle : ShelfState

    data object Loading : ShelfState

    data object Empty : ShelfState

    data class Ready(
        val data: ShelfData,
    ) : ShelfState
}

suspend fun HomeFeedService.loadShelf(def: ShelfDef): ShelfData? =
    when (val source = def.source) {
        ShelfSource.Releases -> newReleases()?.takeIf { it.isNotEmpty() }?.let { ShelfData.Albums(it) }
        ShelfSource.ChartPlaylists ->
            chartPlaylists()
                ?.filter { !it.coverUrl.isNullOrEmpty() }
                ?.takeIf { it.isNotEmpty() }
                ?.let { ShelfData.Playlists(it) }
        is ShelfSource.Playlists ->
            shelfPlaylists(def.id, source.queries, source.perQuery)
                ?.takeIf { it.isNotEmpty() }
                ?.let { ShelfData.Playlists(it) }
        is ShelfSource.ChartTracks ->
            chartTracks()
                ?.drop(source.offset)
                ?.take(source.count)
                ?.takeIf { it.isNotEmpty() }
                ?.let { ShelfData.Tracks(it) }
    }

enum class ShelfPresentation { Chart, Feature, Magazine, Row }

fun shelfPresentation(
    layout: ShelfLayout,
    data: ShelfData,
): ShelfPresentation =
    when {
        layout == ShelfLayout.Chart && data is ShelfData.Tracks -> ShelfPresentation.Chart
        layout == ShelfLayout.Feature && data.size >= MIN_ITEMS_FOR_COMPOSED_LAYOUT -> ShelfPresentation.Feature
        layout == ShelfLayout.Magazine && data.size >= MIN_ITEMS_FOR_COMPOSED_LAYOUT -> ShelfPresentation.Magazine
        else -> ShelfPresentation.Row
    }

sealed interface ShelfAction {
    data class OpenPlaylist(
        val id: String,
        val title: String,
    ) : ShelfAction

    data class OpenAlbum(
        val id: String,
        val title: String,
        val artist: String,
        val coverUrl: String?,
    ) : ShelfAction

    data class PlayTracks(
        val tracks: List<Track>,
        val index: Int,
    ) : ShelfAction
}

fun ShelfAction.route(): AppRoute? =
    when (this) {
        is ShelfAction.OpenPlaylist -> AppRoute.Search(SearchView.Playlist, id)
        is ShelfAction.OpenAlbum -> AppRoute.Search(SearchView.Album, id)
        is ShelfAction.PlayTracks -> null
    }

data class ShelfItem(
    val key: String,
    val title: String,
    val subtitle: String?,
    val coverUrl: String?,
    val seed: String,
    val label: String,
    val action: ShelfAction,
)

fun ShelfData.toItems(): List<ShelfItem> =
    when (this) {
        is ShelfData.Playlists ->
            items.map { p ->
                ShelfItem(
                    key = p.id,
                    title = p.title,
                    subtitle = null,
                    coverUrl = p.coverUrl,
                    seed = p.title,
                    label = "Open playlist ${p.title}",
                    action = ShelfAction.OpenPlaylist(p.id, p.title),
                )
            }
        is ShelfData.Albums ->
            items.map { a ->
                ShelfItem(
                    key = a.id,
                    title = a.title,
                    subtitle = a.artistName,
                    coverUrl = a.coverUrl,
                    seed = "${a.title}${a.artistName}",
                    label = "Open album ${a.title} by ${a.artistName}",
                    action = ShelfAction.OpenAlbum(a.id, a.title, a.artistName, a.coverUrl),
                )
            }
        is ShelfData.Tracks ->
            items.mapIndexed { i, t ->
                ShelfItem(
                    key = t.id.value,
                    title = t.title,
                    subtitle = t.artistText,
                    coverUrl = t.coverUrl,
                    seed = "${t.title}${t.album}",
                    label = trackLabel(t),
                    action = ShelfAction.PlayTracks(items, i),
                )
            }
    }

fun trackLabel(track: Track): String =
    "Play ${track.title}" + if (track.artistText.isNotEmpty()) " by ${track.artistText}" else ""

fun <T> chartRows(
    items: List<T>,
    expanded: Boolean,
): List<T> = if (expanded) items else items.take(CHART_PREVIEW)

fun chartToggleLabel(
    total: Int,
    expanded: Boolean,
): String? =
    when {
        total <= CHART_PREVIEW -> null
        expanded -> "Show less"
        else -> "Show all $total songs"
    }
