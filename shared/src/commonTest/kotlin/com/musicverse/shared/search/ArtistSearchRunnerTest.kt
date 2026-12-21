package com.musicverse.shared.search

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.log.NoOpLogSink
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.catalog.Album
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArtistSearchRunnerTest {
    private val tulus = Artist("1", "Tulus", null, 10)
    private val raisa = Artist("2", "Raisa", null, 5)
    private val songs = listOf(searchTrack("a", "Sewindu", "Tulus", "Manusia"))

    private class FakeSource : ArtistSearchSource {
        var searchCalls = 0
        var songCalls = 0
        var search: suspend (String) -> AppResult<List<Artist>> = { Outcome.Ok(emptyList()) }
        var artistSongs: suspend (Artist) -> AppResult<List<Track>> = { Outcome.Ok(emptyList()) }
        var albums: suspend (String) -> AppResult<List<Album>> = { Outcome.Ok(emptyList()) }
        var albumSongs: suspend (Album) -> AppResult<List<Track>> = { Outcome.Ok(emptyList()) }

        override suspend fun searchArtists(query: String): AppResult<List<Artist>> {
            searchCalls++
            return search(query)
        }

        override suspend fun artistSongs(artist: Artist): AppResult<List<Track>> {
            songCalls++
            return artistSongs.invoke(artist)
        }

        override suspend fun artistAlbums(artistId: String) = albums(artistId)

        override suspend fun albumSongs(
            album: Album,
            artistName: String,
        ) = albumSongs.invoke(album)
    }

    private class TestClock : Clock {
        var now = 0L

        override fun nowMs() = now
    }

    private val source = FakeSource()
    private val kv = InMemoryKeyValueStore()
    private val clock = TestClock()

    private fun TestScope.newRunner() = ArtistSearchRunner(backgroundScope, source, ArtistRecentStore(kv), clock, Logger("t", NoOpLogSink))

    @Test
    fun searchShowsListAndCachesForThirtyMinutes() =
        runTest {
            source.search = { Outcome.Ok(listOf(tulus)) }
            val r = newRunner()
            r.search("Tulus")
            advanceUntilIdle()
            assertEquals(ArtistPhase.List, r.state.value.phase)
            r.search(" tulus ")
            assertEquals(ArtistPhase.List, r.state.value.phase)
            assertEquals(1, source.searchCalls)
            clock.now = 31 * 60_000L
            r.search("tulus")
            advanceUntilIdle()
            assertEquals(2, source.searchCalls)
        }

    @Test
    fun emptyResultIsNotCachedAndFailureIsError() =
        runTest {
            val r = newRunner()
            r.search("zzz")
            advanceUntilIdle()
            assertTrue(r.state.value.artists.isEmpty())
            r.search("zzz")
            advanceUntilIdle()
            assertEquals(2, source.searchCalls)
            source.search = { Outcome.Err(MvError.Network(false)) }
            r.search("err")
            advanceUntilIdle()
            assertEquals(ArtistPhase.Error, r.state.value.phase)
        }

    @Test
    fun lateResultOfReplacedSearchNeverAppears() =
        runTest {
            val first = CompletableDeferred<AppResult<List<Artist>>>()
            source.search = { q -> if (q == "aaa") first.await() else Outcome.Ok(listOf(raisa)) }
            val r = newRunner()
            r.search("aaa")
            runCurrent()
            r.search("bbb")
            advanceUntilIdle()
            first.complete(Outcome.Ok(listOf(tulus)))
            advanceUntilIdle()
            assertEquals(listOf(raisa), r.state.value.artists)
        }

    @Test
    fun openLoadsSongsRemembersRecentAndPersistsIt() =
        runTest {
            source.artistSongs = { Outcome.Ok(songs) }
            val r = newRunner()
            r.open(tulus)
            assertEquals(ArtistPhase.Loading, r.state.value.phase)
            advanceUntilIdle()
            assertEquals(ArtistPhase.Songs, r.state.value.phase)
            assertEquals(songs, r.state.value.songs)
            assertEquals(listOf(tulus), r.state.value.recent)
            assertEquals(listOf(tulus), ArtistRecentStore(kv).read())
            r.open(tulus)
            assertEquals(ArtistPhase.Songs, r.state.value.phase)
            assertEquals(1, source.songCalls)
        }

    @Test
    fun songsFailureThenRetryReloads() =
        runTest {
            source.artistSongs = { Outcome.Err(MvError.Network(false)) }
            val r = newRunner()
            r.open(tulus)
            advanceUntilIdle()
            assertEquals(ArtistPhase.Error, r.state.value.phase)
            source.artistSongs = { Outcome.Ok(songs) }
            r.retry()
            advanceUntilIdle()
            assertEquals(ArtistPhase.Songs, r.state.value.phase)
        }

    @Test
    fun albumsTabLoadsDiscographyOrFallsBackToSongs() =
        runTest {
            source.artistSongs = { Outcome.Ok(songs) }
            source.albums = { Outcome.Err(MvError.Network(false)) }
            val r = newRunner()
            r.open(tulus)
            advanceUntilIdle()
            r.setTab(ArtistTab.Albums)
            advanceUntilIdle()
            assertEquals(LoadPhase.Ready, r.state.value.albumsPhase)
            assertEquals(listOf("Manusia"), r.state.value.albums.map { it.title })
            val local = r.state.value.albums.single()
            r.openAlbum(local)
            assertEquals(LoadPhase.Ready, r.state.value.albumPhase)
            assertEquals(songs, r.state.value.albumSongs)
            r.closeAlbum()
            assertNull(r.state.value.album)
        }

    @Test
    fun remoteAlbumLoadsItsSongs() =
        runTest {
            val album = Album("9", "Manusia", null, "2022", "Album", false)
            source.albums = { Outcome.Ok(listOf(album)) }
            source.albumSongs = { Outcome.Ok(songs) }
            val r = newRunner()
            r.open(tulus)
            r.setTab(ArtistTab.Albums)
            advanceUntilIdle()
            r.openAlbum(album)
            assertEquals(LoadPhase.Loading, r.state.value.albumPhase)
            advanceUntilIdle()
            assertEquals(songs, r.state.value.albumSongs)
        }

    @Test
    fun loadRecentRestoresStoredArtists() =
        runTest {
            ArtistRecentStore(kv).write(listOf(raisa, tulus))
            val r = newRunner()
            r.loadRecent()
            advanceUntilIdle()
            assertEquals(listOf(raisa, tulus), r.state.value.recent)
            r.clearRecent()
            advanceUntilIdle()
            assertEquals(emptyList(), ArtistRecentStore(kv).read())
        }

    @Test
    fun cachedSearchReturnsEmptyOnFailureAndReusesCache() =
        runTest {
            source.search = { Outcome.Err(MvError.Network(false)) }
            val r = newRunner()
            assertEquals(emptyList(), r.cachedSearch("a"))
            source.search = { Outcome.Ok(listOf(tulus)) }
            assertEquals(listOf(tulus), r.cachedSearch("a"))
            assertEquals(listOf(tulus), r.cachedSearch("A "))
            assertEquals(2, source.searchCalls)
        }
}
