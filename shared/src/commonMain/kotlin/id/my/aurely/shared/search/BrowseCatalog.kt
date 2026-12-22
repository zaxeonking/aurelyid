package id.my.aurely.shared.search

import id.my.aurely.shared.home.MOODS
import id.my.aurely.shared.home.Mood
import id.my.aurely.shared.home.MoodShape
import id.my.aurely.shared.navigation.AppRoute
import id.my.aurely.shared.navigation.NavFeatures
import id.my.aurely.shared.navigation.SearchView
import kotlin.random.Random

enum class BrowseIcon { Songs, ArtistsAlbums, History, Recap, Playlists, Downloads, Surprise }

data class LocalTile(
    val title: String,
    val route: AppRoute,
    val icon: BrowseIcon,
    val from: Long,
    val to: Long,
    val shape: MoodShape,
)

private fun tile(
    title: String,
    route: AppRoute,
    icon: BrowseIcon,
    from: Long,
    to: Long,
    shape: MoodShape,
) = LocalTile(title, route, icon, 0xFF000000L or from, 0xFF000000L or to, shape)

val SURPRISE_TILE_FROM = 0xFF1ED760L
val SURPRISE_TILE_TO = 0xFF0A5A2AL
val SURPRISE_TILE_SHAPE = MoodShape.Rings

fun localTiles(features: NavFeatures): List<LocalTile> {
    val base =
        listOf(
            tile("All songs", AppRoute.Search(SearchView.All), BrowseIcon.Songs, 0x1f8f4e, 0x0b3d20, MoodShape.Bars),
            tile("Artists & Albums", AppRoute.Browse, BrowseIcon.ArtistsAlbums, 0xc2561d, 0x5c2208, MoodShape.Rings),
            tile("History", AppRoute.History, BrowseIcon.History, 0x5a4bd6, 0x1f1650, MoodShape.Dots),
            tile("Listening recap", AppRoute.Recap, BrowseIcon.Recap, 0xd03a7e, 0x4f0c37, MoodShape.Bars),
            tile("Playlist", AppRoute.Library, BrowseIcon.Playlists, 0x2b7fb8, 0x0d2c44, MoodShape.Sun),
        )
    return if (features.downloads) {
        base + tile("Downloads", AppRoute.Downloads, BrowseIcon.Downloads, 0x2e8c6e, 0x0b3a2c, MoodShape.Dots)
    } else {
        base
    }
}

fun <T> shuffledWith(
    list: List<T>,
    random: Random,
): List<T> {
    val out = list.toMutableList()
    for (i in out.size - 1 downTo 1) {
        val j = random.nextInt(i + 1)
        val tmp = out[i]
        out[i] = out[j]
        out[j] = tmp
    }
    return out
}

fun pickSurpriseMood(random: Random): Mood = MOODS[random.nextInt(MOODS.size)]

fun surpriseToast(mood: Mood): String = "Playing mood \u201C${mood.title}\u201D"
