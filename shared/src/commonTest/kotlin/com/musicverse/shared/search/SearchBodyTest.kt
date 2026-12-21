package com.musicverse.shared.search

import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.SearchView
import kotlin.test.Test
import kotlin.test.assertEquals

/** Ekspektasi dari membaca percabangan `SearchPage.tsx` (BELUM dibandingkan lewat eksekusi). */
class SearchBodyTest {
    private fun body(
        mode: SearchMode = SearchMode.Track,
        opened: Boolean = false,
        view: SearchView? = null,
        id: String? = null,
    ) = searchBody(mode, opened, AppRoute.Search(view, id))

    @Test
    fun emptyRouteIsBrowse() = assertEquals(SearchBody.Browse, body())

    @Test
    fun artistModeWinsOverEverything() {
        assertEquals(SearchBody.ArtistResults, body(SearchMode.Artist, opened = true, view = SearchView.All))
    }

    @Test
    fun openedTrackResultsWinOverRoute() {
        assertEquals(SearchBody.TrackResults, body(opened = true, view = SearchView.Mood, id = "pagi"))
    }

    @Test
    fun allViewIgnoresId() {
        assertEquals(SearchBody.AllSongs, body(view = SearchView.All))
        assertEquals(SearchBody.AllSongs, body(view = SearchView.All, id = "x"))
    }

    @Test
    fun detailNeedsNonEmptyId() {
        assertEquals(SearchBody.Detail(SearchView.Mood, "pagi"), body(view = SearchView.Mood, id = "pagi"))
        assertEquals(SearchBody.Detail(SearchView.Album, "9"), body(view = SearchView.Album, id = "9"))
        assertEquals(SearchBody.Browse, body(view = SearchView.Genre))
        assertEquals(SearchBody.Browse, body(view = SearchView.Playlist, id = ""))
    }
}
