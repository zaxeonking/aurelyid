package com.musicverse.shared.search

import com.musicverse.shared.domain.catalog.Album
import com.musicverse.shared.domain.catalog.Artist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArtistSearchStateTest {
    private val tulus = Artist("1", "Tulus", null, 10)
    private val raisa = Artist("2", "Raisa", null, 5)
    private val songs = listOf(searchTrack("a", "Zebra", "Tulus", "Manusia"), searchTrack("b", "alpha", "Tulus", "Manusia"))

    private fun reduce(
        s: ArtistSearchState,
        vararg e: ArtistEvent,
    ) = e.fold(s) { acc, ev -> reduceArtistSearch(acc, ev) }

    @Test
    fun searchFlowGoesSearchingThenList() {
        val s = reduce(ArtistSearchState(), ArtistEvent.SearchStarted("tul", null))
        assertEquals(ArtistPhase.Searching, s.phase)
        assertEquals("tul", s.submitted)
        val done = reduce(s, ArtistEvent.SearchDone(listOf(tulus)))
        assertEquals(ArtistPhase.List, done.phase)
        assertEquals(listOf(tulus), done.artists)
        assertEquals(ArtistPhase.Error, reduce(s, ArtistEvent.SearchFailed).phase)
    }

    @Test
    fun cachedSearchGoesStraightToList() {
        val s = reduce(ArtistSearchState(), ArtistEvent.SearchStarted("tul", listOf(tulus)))
        assertEquals(ArtistPhase.List, s.phase)
        assertEquals(listOf(tulus), s.artists)
    }

    @Test
    fun openingAnArtistLoadsSongsAndResetsAlbumPart() {
        val base = reduce(ArtistSearchState(), ArtistEvent.SearchStarted("t", listOf(tulus)), ArtistEvent.SetTab(ArtistTab.Albums))
        val opened = reduce(base, ArtistEvent.Opened(tulus, false, listOf(tulus), null))
        assertEquals(ArtistPhase.Loading, opened.phase)
        assertEquals(ArtistTab.Songs, opened.tab)
        assertEquals(tulus, opened.selected)
        val loaded = reduce(opened, ArtistEvent.SongsLoaded(songs))
        assertEquals(ArtistPhase.Songs, loaded.phase)
        assertEquals(ArtistPhase.Songs, reduce(base, ArtistEvent.Opened(tulus, false, listOf(tulus), songs)).phase)
    }

    @Test
    fun backGoesToListUnlessOpenedFromRecentOrNothingSearched() {
        val searched = reduce(ArtistSearchState(), ArtistEvent.SearchStarted("t", listOf(tulus)))
        val fromList = reduce(searched, ArtistEvent.Opened(tulus, false, listOf(tulus), songs), ArtistEvent.Back)
        assertEquals(ArtistPhase.List, fromList.phase)
        assertNull(fromList.selected)
        val fromRecent = reduce(searched, ArtistEvent.Opened(tulus, true, listOf(tulus), songs), ArtistEvent.Back)
        assertEquals(ArtistPhase.Idle, fromRecent.phase)
        val fresh = reduce(ArtistSearchState(), ArtistEvent.Opened(tulus, false, listOf(tulus), songs), ArtistEvent.Back)
        assertEquals(ArtistPhase.Idle, fresh.phase)
    }

    @Test
    fun clearKeepsModeAndRecentButDropsResults() {
        val s =
            reduce(
                ArtistSearchState(mode = SearchMode.Artist, recent = listOf(tulus)),
                ArtistEvent.SearchStarted("t", listOf(tulus)),
                ArtistEvent.Clear,
            )
        assertEquals(SearchMode.Artist, s.mode)
        assertEquals(listOf(tulus), s.recent)
        assertEquals(ArtistPhase.Idle, s.phase)
        assertEquals("", s.submitted)
        assertTrue(s.artists.isEmpty())
    }

    @Test
    fun albumsFallBackToAlbumsDerivedFromLoadedSongs() {
        val opened = reduce(ArtistSearchState(), ArtistEvent.Opened(tulus, false, listOf(tulus), songs))
        val derived = reduce(opened, ArtistEvent.AlbumsFallback(failed = true))
        assertEquals(LoadPhase.Ready, derived.albumsPhase)
        assertEquals(listOf("Manusia"), derived.albums.map { it.title })
        val none = reduce(ArtistSearchState(), ArtistEvent.AlbumsFallback(failed = true))
        assertEquals(LoadPhase.Error, none.albumsPhase)
        assertEquals(LoadPhase.Ready, reduce(ArtistSearchState(), ArtistEvent.AlbumsFallback(failed = false)).albumsPhase)
    }

    @Test
    fun albumOpenLoadCloseCycle() {
        val album = Album("9", "Manusia", null, "2022", "Album", false)
        val loading = reduce(ArtistSearchState(), ArtistEvent.AlbumOpened(album, null))
        assertEquals(LoadPhase.Loading, loading.albumPhase)
        val ready = reduce(loading, ArtistEvent.AlbumSongsLoaded(songs))
        assertEquals(LoadPhase.Ready, ready.albumPhase)
        assertEquals(LoadPhase.Error, reduce(loading, ArtistEvent.AlbumSongsFailed).albumPhase)
        val closed = reduce(ready, ArtistEvent.CloseAlbum)
        assertNull(closed.album)
        assertEquals(LoadPhase.Idle, closed.albumPhase)
    }

    @Test
    fun recentMovesToFrontWithoutDuplicatesAndCapsAtEight() {
        assertEquals(listOf(raisa, tulus), recentWith(raisa, listOf(tulus)))
        assertEquals(listOf(tulus, raisa), recentWith(tulus, listOf(raisa, tulus)))
        val many = (1..8).map { Artist("x$it", "N$it", null, 0) }
        val next = recentWith(tulus, many)
        assertEquals(8, next.size)
        assertEquals("x7", next.last().id)
    }

    @Test
    fun recentLoadedNeverOverwritesExistingRecent() {
        assertEquals(listOf(tulus), reduce(ArtistSearchState(), ArtistEvent.RecentLoaded(listOf(tulus))).recent)
        assertEquals(listOf(raisa), reduce(ArtistSearchState(recent = listOf(raisa)), ArtistEvent.RecentLoaded(listOf(tulus))).recent)
    }

    @Test
    fun azSortIsCaseInsensitiveAndPopularKeepsSourceOrder() {
        val s = ArtistSearchState(songs = songs)
        assertEquals(listOf("a", "b"), s.sortedSongs().map { it.id.value })
        assertEquals(listOf("b", "a"), s.copy(sort = ArtistSort.Az).sortedSongs().map { it.id.value })
    }
}
