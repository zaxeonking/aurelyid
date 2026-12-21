package com.musicverse.shared.library

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.playlist.BulkAddResult
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SRC = "37i9dQZF1DXcBWIGoYBM5M"

private fun withSource(
    id: String = "my-1",
    source: String? = SRC,
    tracks: List<Track> = emptyList(),
) = UserPlaylist(id, id, 0, 0, tracks, sourceId = source)

private fun remote(
    tracks: List<Track>,
    id: String = SRC,
    title: String = "Mix",
) = RemotePlaylist(id, "https://open.spotify.com/playlist/$id", title, null, null, tracks, PlaylistKind.Remote, emptyList())

class RefreshPlanTest {
    @Test
    fun refreshSourceNeedsASourceIdAndNotTheLikedPlaylist() {
        assertEquals(SRC, refreshSourceOf(withSource())?.playlistId)
        assertEquals("https://open.spotify.com/playlist/$SRC", refreshSourceOf(withSource())?.normalizedUrl)
        assertNull(refreshSourceOf(withSource(source = null)))
        assertNull(refreshSourceOf(withSource(source = "   ")))
        assertNull(refreshSourceOf(withSource(id = LIKED_ID)))
        assertNull(refreshSourceOf(withSource(source = "abc")))
    }

    @Test
    fun planKeepsSpotifyOrderAndDropsKnownAndDuplicates() {
        val plan = planRefresh(existing = listOf(libTrack(1)), fetched = listOf(libTrack(1), libTrack(2), libTrack(2), libTrack(3)))
        assertEquals(listOf("t2", "t3"), plan.fresh.map { it.id.value })
        assertEquals(4, plan.totalOnSpotify)
    }

    @Test
    fun noticeSaysUpToDateWhenNothingWasAdded() {
        val none = RefreshPlan(emptyList(), 12)
        assertEquals(LibraryNotice.RefreshUpToDate(12), refreshNotice(none, null))
        val some = RefreshPlan(listOf(libTrack(1)), 12)
        assertEquals(LibraryNotice.RefreshUpToDate(12), refreshNotice(some, BulkAddResult(0, 1)))
        assertEquals(LibraryNotice.RefreshAdded(1), refreshNotice(some, BulkAddResult(1, 0)))
    }

    @Test
    fun errorNoticeMapping() {
        assertNull(refreshErrorNotice(MvError.Cancelled))
        assertEquals(LibraryNotice.ServerProblem, refreshErrorNotice(MvError.Network(false)))
        assertEquals(LibraryNotice.ServerProblem, refreshErrorNotice(MvError.BadResponse("x")))
        assertEquals(LibraryNotice.Failure(StorageError.Limit), refreshErrorNotice(MvError.Storage(StorageError.Limit)))
    }

    @Test
    fun refresherAddsOnlyNewTracks() =
        runTest {
            var addedTo: String? = null
            var addedIds: List<String> = emptyList()
            val refresher =
                PlaylistRefresher(
                    fetch = { Outcome.Ok(remote(listOf(libTrack(1), libTrack(2), libTrack(3)))) },
                    add = { id, tracks ->
                        addedTo = id
                        addedIds = tracks.map { it.id.value }
                        Outcome.Ok(BulkAddResult(tracks.size, 0))
                    },
                )
            val notice = refresher.refresh(withSource(tracks = listOf(libTrack(1))))
            assertEquals(LibraryNotice.RefreshAdded(2), notice)
            assertEquals("my-1", addedTo)
            assertEquals(listOf("t2", "t3"), addedIds)
        }

    @Test
    fun refresherReportsUpToDateWithoutWriting() =
        runTest {
            var wrote = false
            val refresher =
                PlaylistRefresher(
                    fetch = { Outcome.Ok(remote(listOf(libTrack(1), libTrack(2)))) },
                    add = { _, _ ->
                        wrote = true
                        Outcome.Ok(BulkAddResult(0, 0))
                    },
                )
            val notice = refresher.refresh(withSource(tracks = listOf(libTrack(1), libTrack(2))))
            assertEquals(LibraryNotice.RefreshUpToDate(2), notice)
            assertTrue(!wrote)
        }

    @Test
    fun refresherMapsFetchAndStorageFailures() =
        runTest {
            val offline = PlaylistRefresher(fetch = { Outcome.Err(MvError.Network(true)) }, add = { _, _ -> Outcome.Ok(BulkAddResult(0, 0)) })
            assertEquals(LibraryNotice.ServerProblem, offline.refresh(withSource()))
            val full =
                PlaylistRefresher(
                    fetch = { Outcome.Ok(remote(listOf(libTrack(9)))) },
                    add = { _, _ -> Outcome.Err(MvError.Storage(StorageError.Limit)) },
                )
            assertEquals(LibraryNotice.Failure(StorageError.Limit), full.refresh(withSource()))
            val cancelled = PlaylistRefresher(fetch = { Outcome.Err(MvError.Cancelled) }, add = { _, _ -> Outcome.Ok(BulkAddResult(0, 0)) })
            assertNull(cancelled.refresh(withSource()))
        }

    @Test
    fun refresherWithoutSourceIsAGenericNotice() =
        runTest {
            val refresher = PlaylistRefresher(fetch = { error("tidak boleh dipanggil") }, add = { _, _ -> error("tidak boleh dipanggil") })
            assertEquals(LibraryNotice.Generic, refresher.refresh(withSource(source = null)))
        }
}
