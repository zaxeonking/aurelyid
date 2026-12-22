package id.my.aurely.shared.home

import id.my.aurely.shared.domain.catalog.Artist
import id.my.aurely.shared.navigation.AppRoute

sealed interface FavPlaylistAction {
    data class OpenMine(
        val id: String,
    ) : FavPlaylistAction

    data class LoadSaved(
        val url: String,
    ) : FavPlaylistAction

    data object None : FavPlaylistAction
}

fun FavPlaylist.action(): FavPlaylistAction =
    when {
        !mineId.isNullOrEmpty() -> FavPlaylistAction.OpenMine(mineId)
        !savedUrl.isNullOrEmpty() -> FavPlaylistAction.LoadSaved(savedUrl)
        else -> FavPlaylistAction.None
    }

fun FavPlaylistAction.route(): AppRoute? =
    when (this) {
        is FavPlaylistAction.OpenMine -> AppRoute.MyPlaylist(id)
        is FavPlaylistAction.LoadSaved, FavPlaylistAction.None -> null
    }

sealed interface ArtistOpen {
    data class Profile(
        val artist: Artist,
    ) : ArtistOpen

    data class ByName(
        val name: String,
    ) : ArtistOpen

    data class Podcast(
        val name: String,
    ) : ArtistOpen
}

fun FavArtist.openTarget(): ArtistOpen =
    if (podcast) ArtistOpen.Podcast(name) else hit?.let { ArtistOpen.Profile(it) } ?: ArtistOpen.ByName(name)

fun favPlaylistSubtitle(plays: Int): String = "$plays ${if (plays == 1) "song" else "songs"} played"

fun topArtistCaption(plays: Int): String = if (plays > 0) "You played $plays ${if (plays == 1) "song" else "songs"}" else "Open profile"
