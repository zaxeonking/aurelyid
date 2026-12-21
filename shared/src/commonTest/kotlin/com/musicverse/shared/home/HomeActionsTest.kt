package com.musicverse.shared.home

import com.musicverse.shared.navigation.AppRoute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeActionsTest {
    private fun fav(
        mine: String? = null,
        url: String? = null,
    ) = FavPlaylist("id", "T", null, 3, 0, mine, url)

    @Test
    fun minePlaylistOpensItsPage() {
        val action = fav(mine = "u1", url = "https://x").action()
        assertEquals(FavPlaylistAction.OpenMine("u1"), action)
        assertEquals(AppRoute.MyPlaylist("u1"), action.route())
    }

    @Test
    fun savedPlaylistLoadsByUrlWithoutRoute() {
        val action = fav(url = "https://open.spotify.com/playlist/abc").action()
        assertEquals(FavPlaylistAction.LoadSaved("https://open.spotify.com/playlist/abc"), action)
        assertNull(action.route())
    }

    @Test
    fun emptyStringsCountAsMissingLikeJsTruthiness() {
        assertEquals(FavPlaylistAction.None, fav(mine = "", url = "").action())
        assertEquals(FavPlaylistAction.LoadSaved("u"), fav(mine = "", url = "u").action())
    }

    @Test
    fun favArtistOpensProfileWhenResolvedElseSearchesByName() {
        val artist = homeArtist("1", "Tulus")
        assertEquals(ArtistOpen.Profile(artist), FavArtist("Tulus", 4, artist).openTarget())
        assertEquals(ArtistOpen.ByName("Hindia"), FavArtist("Hindia", 2, null).openTarget())
    }

    @Test
    fun favPodcastOpensPodcastShowEvenWithoutArtistHit() {
        assertEquals(ArtistOpen.Podcast("Easy Pace Podcast"), FavArtist("Easy Pace Podcast", 5, null, podcast = true).openTarget())
    }

    @Test
    fun captions() {
        assertEquals("5 songs played", favPlaylistSubtitle(5))
        assertEquals("You played 7 songs", topArtistCaption(7))
        assertEquals("Open profile", topArtistCaption(0))
    }
}
