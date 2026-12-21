package com.musicverse.shared.search

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.log.NoOpLogSink
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.audio.PlaybackMetadata
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.PlaylistUrlValidation
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchRunnerTest {
    private val playlistId = "37i9dQZF1DXcBWIGoYBM5M"
    private val playlistUrl = "https://open.spotify.com/playlist/$playlistId"

    private fun meta(
        title: String,
        id: String,
    ) = PlaybackMetadata(
        title = title,
        artistText = "Art",
        album = "Alb",
        durationSeconds = 100,
        year = null,
        coverUrl = null,
        spotifyUrl = "https://open.spotify.com/track/$id",
    )

    private fun remote(target: PlaylistUrlValidation.Valid) =
        RemotePlaylist(
            id = target.playlistId,
            url = target.normalizedUrl,
            title = "Top",
            coverUrl = null,
            author = null,
            tracks = listOf(Track(TrackId("0-AAA"), "Lagu A", "X", "", null, null, null, null)),
            kind = PlaylistKind.Remote,
            related = emptyList(),
        )

    private class FakeSource : SearchSource {
        var top: suspend (String) -> AppResult<PlaybackMetadata> = { Outcome.Err(MvError.Unsupported) }
        var link: suspend (String) -> AppResult<PlaybackMetadata> = { Outcome.Err(MvError.Unsupported) }
        var playlist: suspend (PlaylistUrlValidation.Valid) -> AppResult<RemotePlaylist> =
            { Outcome.Err(MvError.Unsupported) }
        var related: suspend (String) -> List<PlaybackMetadata> = { emptyList() }

        override suspend fun searchTop(query: String) = top(query)

        override suspend fun trackByLink(url: String) = link(url)

        override suspend fun fetchPlaylist(target: PlaylistUrlValidation.Valid) = playlist(target)

        override suspend fun related(query: String) = related.invoke(query)
    }

    private val store = InMemoryKeyValueStore()
    private val source = FakeSource()

    private fun TestScope.newRunner() =
        SearchRunner(backgroundScope, source, LastPlaylistStore(store), Logger("t", NoOpLogSink))

    @Test
    fun titleSearchShowsTopResultThenRelated() =
        runTest {
            source.top = { Outcome.Ok(meta("Hati-Hati di Jalan", "TOP1")) }
            source.related = { listOf(meta("Monokrom", "R1"), meta("Gajah", "R2")) }
            val runner = newRunner()
            assertTrue(runner.submit("hati hati"))
            advanceUntilIdle()
            val s = runner.state.value
            assertEquals(SearchStatus.Success, s.status)
            assertEquals(SearchInputKind.Search, s.kind)
            assertEquals("cari-hati-hati", s.result?.id)
            assertEquals(listOf("r0-R1", "r1-R2"), s.related.map { it.id.value })
            assertTrue(s.opened)
            assertTrue(s.canMixIntoQueue)
            assertNull(s.autoAddKey)
            assertEquals(s.related, runner.state.value.resultWithRelated()?.related)
        }

    @Test
    fun topResultAppearsBeforeRelatedArrives() =
        runTest {
            val gate = CompletableDeferred<List<PlaybackMetadata>>()
            source.top = { Outcome.Ok(meta("Top", "TOP1")) }
            source.related = { gate.await() }
            val runner = newRunner()
            runner.submit("judul lagu")
            runCurrent()
            assertEquals(SearchStatus.Success, runner.state.value.status)
            assertTrue(runner.state.value.related.isEmpty())
            gate.complete(listOf(meta("Lain", "R1")))
            runCurrent()
            assertEquals(1, runner.state.value.related.size)
        }

    @Test
    fun relatedFailureNeverBecomesAnError() =
        runTest {
            source.top = { Outcome.Ok(meta("Top", "TOP1")) }
            source.related = { error("boom") }
            val runner = newRunner()
            runner.submit("judul lagu")
            advanceUntilIdle()
            assertEquals(SearchStatus.Success, runner.state.value.status)
            assertTrue(runner.state.value.related.isEmpty())
        }

    @Test
    fun resultOfACancelledRequestNeverAppears() =
        runTest {
            val first = CompletableDeferred<AppResult<PlaybackMetadata>>()
            source.top = { q -> if (q == "aaa") first.await() else Outcome.Ok(meta("B", "B1")) }
            val runner = newRunner()
            runner.submit("aaa")
            runCurrent()
            runner.submit("bbb")
            runCurrent()
            first.complete(Outcome.Ok(meta("A", "A1")))
            advanceUntilIdle()
            val s = runner.state.value
            assertEquals("bbb", s.input)
            assertEquals("cari-bbb", s.result?.id)
        }

    @Test
    fun networkFailureShowsServerMessageAndSearchTitle() =
        runTest {
            source.top = { Outcome.Err(MvError.Network(timedOut = false)) }
            val runner = newRunner()
            runner.submit("judul lagu")
            advanceUntilIdle()
            val s = runner.state.value
            assertEquals(SearchStatus.Error, s.status)
            assertEquals("network", s.failure?.code)
            assertEquals("The server is having problems. Try again.", s.failure?.userMessage())
            assertEquals("Song not found", s.errorTitle)
            assertNull(s.result)
        }

    @Test
    fun cancelledErrorIsNotShown() =
        runTest {
            source.top = { Outcome.Err(MvError.Cancelled) }
            val runner = newRunner()
            runner.submit("judul lagu")
            advanceUntilIdle()
            assertEquals(SearchStatus.Loading, runner.state.value.status)
            assertNull(runner.state.value.failure)
        }

    @Test
    fun retryRunsAgainAfterAFailure() =
        runTest {
            source.top = { Outcome.Err(MvError.Network(timedOut = false)) }
            val runner = newRunner()
            runner.submit("judul lagu")
            advanceUntilIdle()
            source.top = { Outcome.Ok(meta("Top", "TOP1")) }
            runner.retry()
            advanceUntilIdle()
            val s = runner.state.value
            assertEquals(SearchStatus.Success, s.status)
            assertEquals(2L, s.requestId)
        }

    @Test
    fun retryIsIgnoredWithoutAFailure() =
        runTest {
            val runner = newRunner()
            runner.retry()
            assertEquals(0L, runner.state.value.requestId)
        }

    @Test
    fun blankInputStartsNothing() =
        runTest {
            val runner = newRunner()
            assertFalse(runner.submit("   "))
            assertEquals(SearchStatus.Idle, runner.state.value.status)
            assertEquals(0L, runner.state.value.requestId)
        }

    @Test
    fun trackLinkLoadsOneSongWithNormalizedUrl() =
        runTest {
            var asked: String? = null
            source.link = {
                asked = it
                Outcome.Ok(meta("Lagu Link", "XYZ789"))
            }
            val runner = newRunner()
            runner.submit("https://open.spotify.com/track/XYZ789?si=abc")
            advanceUntilIdle()
            val s = runner.state.value
            assertEquals("https://open.spotify.com/track/XYZ789", asked)
            assertEquals(SearchInputKind.Track, s.kind)
            assertEquals("lagu-XYZ789", s.result?.id)
            assertTrue(s.canMixIntoQueue)
        }

    @Test
    fun invalidPlaylistLinkFailsWithItsOwnMessage() =
        runTest {
            val runner = newRunner()
            runner.submit("https://example.com/playlist/abc")
            advanceUntilIdle()
            val s = runner.state.value
            assertEquals(SearchStatus.Error, s.status)
            assertEquals("invalid_url", s.failure?.code)
            assertEquals("The link must come from Spotify, Apple Music or YouTube Music.", s.failure?.userMessage())
            assertEquals("Playlist failed to load", s.errorTitle)
        }

    @Test
    fun playlistLinkLoadsSavesLastPlaylistAndAutoAddsOncePerResult() =
        runTest {
            source.playlist = { Outcome.Ok(remote(it)) }
            val runner = newRunner()
            runner.submit(playlistUrl)
            advanceUntilIdle()
            val s = runner.state.value
            assertEquals(SearchStatus.Success, s.status)
            assertEquals(playlistId, s.result?.id)
            assertEquals(s.requestId, s.autoAddKey)
            assertFalse(s.canMixIntoQueue)
            assertNotNull(store.get(LAST_PLAYLIST_KEY))
        }

    @Test
    fun searchResultsAreNotSavedAsLastPlaylist() =
        runTest {
            source.top = { Outcome.Ok(meta("Top", "TOP1")) }
            val runner = newRunner()
            runner.submit("judul lagu")
            advanceUntilIdle()
            assertNull(store.get(LAST_PLAYLIST_KEY))
        }

    @Test
    fun restoreLastShowsPlaylistWithoutOpeningResults() =
        runTest {
            LastPlaylistStore(store).save(remote(PlaylistUrlValidation.Valid(playlistId, playlistUrl)))
            val runner = newRunner()
            runner.restoreLast()
            advanceUntilIdle()
            val s = runner.state.value
            assertEquals(SearchStatus.Success, s.status)
            assertEquals(playlistId, s.result?.id)
            assertFalse(s.fresh)
            assertFalse(s.opened)
            assertNull(s.autoAddKey)
        }

    @Test
    fun restoreLastDoesNotOverrideARequestMadeMeanwhile() =
        runTest {
            LastPlaylistStore(store).save(remote(PlaylistUrlValidation.Valid(playlistId, playlistUrl)))
            val runner = newRunner()
            runner.restoreLast()
            runner.submit("abc")
            advanceUntilIdle()
            assertEquals("abc", runner.state.value.input)
        }

    @Test
    fun clearGoesBackToIdleAndForgetsTheLastPlaylist() =
        runTest {
            source.playlist = { Outcome.Ok(remote(it)) }
            val runner = newRunner()
            runner.submit(playlistUrl)
            advanceUntilIdle()
            runner.clear()
            advanceUntilIdle()
            assertEquals(SearchStatus.Idle, runner.state.value.status)
            assertNull(runner.state.value.result)
            assertNull(store.get(LAST_PLAYLIST_KEY))
        }

    @Test
    fun restoreFromCollectionIsIgnoredForTheActivePlaylist() =
        runTest {
            source.playlist = { Outcome.Ok(remote(it)) }
            val runner = newRunner()
            runner.submit(playlistUrl)
            advanceUntilIdle()
            val before = runner.state.value
            runner.restore(remote(PlaylistUrlValidation.Valid(playlistId, playlistUrl)))
            assertEquals(before, runner.state.value)
        }

    @Test
    fun restoreFromCollectionOpensResultsButStaysOutOfAutoAdd() =
        runTest {
            val runner = newRunner()
            runner.restore(remote(PlaylistUrlValidation.Valid(playlistId, playlistUrl)))
            val s = runner.state.value
            assertTrue(s.opened)
            assertFalse(s.fresh)
            assertNull(s.autoAddKey)
        }

    @Test
    fun restoreFromCollectionCancelsARunningRequest() =
        runTest {
            val gate = CompletableDeferred<AppResult<PlaybackMetadata>>()
            source.top = { gate.await() }
            val runner = newRunner()
            runner.submit("judul lagu")
            runCurrent()
            runner.restore(remote(PlaylistUrlValidation.Valid(playlistId, playlistUrl)))
            gate.complete(Outcome.Ok(meta("Top", "TOP1")))
            advanceUntilIdle()
            val s = runner.state.value
            assertEquals(playlistId, s.result?.id)
            assertFalse(s.fresh)
        }
}
