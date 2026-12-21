package com.musicverse.shared.home

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.catalog.NewAlbumHit
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.SearchView
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class HomeShelvesTest {
    private val source = FakeHomeSource()
    private val service = HomeFeedService(source, HomeCache(InMemoryKeyValueStore(), HomeFakeClock()))

    private fun def(
        id: String,
        src: ShelfSource,
        layout: ShelfLayout = ShelfLayout.Row,
    ) = ShelfDef(id, id, src, layout)

    @Test
    fun releasesBecomeAlbums() =
        runTest {
            source.newReleases = Outcome.Ok(listOf(NewAlbumHit("1", "Album", "Artis", null)))
            val data = service.loadShelf(def("r", ShelfSource.Releases))
            assertEquals(1, assertIs<ShelfData.Albums>(data).size)
        }

    @Test
    fun emptyReleasesAreNotAShelf() =
        runTest {
            source.newReleases = Outcome.Ok(emptyList())
            assertNull(service.loadShelf(def("r", ShelfSource.Releases)))
        }

    @Test
    fun chartPlaylistsKeepOnlyCoveredOnes() =
        runTest {
            source.chartPlaylists = Outcome.Ok(listOf(homePlaylist("P1"), homePlaylist("P2", cover = null)))
            val data = assertIs<ShelfData.Playlists>(service.loadShelf(def("c", ShelfSource.ChartPlaylists)))
            assertEquals(listOf("P1"), data.items.map { it.id })
        }

    @Test
    fun chartTracksAreSlicedLikeArraySlice() =
        runTest {
            source.chartTracks = Outcome.Ok((1..5).map { homeTrack("t$it") })
            val mid = assertIs<ShelfData.Tracks>(service.loadShelf(def("q", ShelfSource.ChartTracks(1, 2))))
            assertEquals(listOf("t2", "t3"), mid.items.map { it.id.value })
            val tail = assertIs<ShelfData.Tracks>(service.loadShelf(def("q2", ShelfSource.ChartTracks(3, 18))))
            assertEquals(listOf("t4", "t5"), tail.items.map { it.id.value })
            assertNull(service.loadShelf(def("q3", ShelfSource.ChartTracks(9, 3))))
        }

    @Test
    fun failedSourceIsNotAShelf() =
        runTest {
            assertNull(service.loadShelf(def("p", ShelfSource.Playlists(listOf("a"), 1))))
        }

    @Test
    fun presentationFollowsLayoutAndItemCount() {
        val tracks = ShelfData.Tracks((1..3).map { homeTrack("t$it") })
        val two = ShelfData.Playlists(listOf(homePlaylist("a"), homePlaylist("b")))
        val three = ShelfData.Playlists(listOf(homePlaylist("a"), homePlaylist("b"), homePlaylist("c")))
        assertEquals(ShelfPresentation.Chart, shelfPresentation(ShelfLayout.Chart, tracks))
        assertEquals(ShelfPresentation.Row, shelfPresentation(ShelfLayout.Chart, three))
        assertEquals(ShelfPresentation.Feature, shelfPresentation(ShelfLayout.Feature, three))
        assertEquals(ShelfPresentation.Row, shelfPresentation(ShelfLayout.Feature, two))
        assertEquals(ShelfPresentation.Magazine, shelfPresentation(ShelfLayout.Magazine, three))
        assertEquals(ShelfPresentation.Row, shelfPresentation(ShelfLayout.Row, three))
    }

    @Test
    fun itemsCarryLegacyLabelsAndActions() {
        val album = ShelfData.Albums(listOf(NewAlbumHit("9", "Judul", "Artis", "https://c"))).toItems().single()
        assertEquals("Open album Judul by Artis", album.label)
        assertEquals("JudulArtis", album.seed)
        assertEquals(AppRoute.Search(SearchView.Album, "9"), album.action.route())

        val playlist = ShelfData.Playlists(listOf(homePlaylist("P1"))).toItems().single()
        assertEquals("Open playlist Playlist P1", playlist.label)
        assertEquals(AppRoute.Search(SearchView.Playlist, "P1"), playlist.action.route())

        val tracks = (1..2).map { homeTrack("t$it", artist = if (it == 1) "A" else "") }
        val items = ShelfData.Tracks(tracks).toItems()
        assertEquals("Play Judul t1 by A", items[0].label)
        assertEquals("Play Judul t2", items[1].label)
        assertEquals(ShelfAction.PlayTracks(tracks, 1), items[1].action)
        assertNull(items[1].action.route())
    }

    @Test
    fun chartPreviewAndToggleLabel() {
        val rows = (1..10).toList()
        assertEquals(6, chartRows(rows, expanded = false).size)
        assertEquals(10, chartRows(rows, expanded = true).size)
        assertNull(chartToggleLabel(6, expanded = false))
        assertEquals("Show all 10 songs", chartToggleLabel(10, expanded = false))
        assertEquals("Show less", chartToggleLabel(10, expanded = true))
    }
}
