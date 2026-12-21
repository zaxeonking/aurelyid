package com.musicverse.shared.search

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SearchFlowTest {
    private fun track(n: Int) = Track(TrackId("t$n"), "T$n", "A", "", null, null, null, null)

    private fun submit(
        s: SearchState<String> = SearchState(),
        kind: SearchInputKind = SearchInputKind.Search,
        input: String = "x",
    ) = reduceSearch(s, SearchEvent.Submit(kind, input))

    @Test
    fun submitShowsSkeletonAndKeepsPreviousResultForLaterError() {
        val first = reduceSearch(submit(), SearchEvent.Loaded(1, "hasil"))
        val s = submit(first, input = "baru")
        assertEquals(SearchStatus.Loading, s.status)
        assertEquals(2, s.requestId)
        assertEquals("hasil", s.result) // legacy `{...prev, status: 'loading'}`
        assertNull(s.failure)
        assertEquals("baru", s.input)
        assertTrue(s.fresh)
    }

    @Test
    fun staleResultsFromCancelledRequestsNeverAppear() {
        var s = submit() // id 1
        s = submit(s, input = "lain") // id 2, id 1 dibatalkan
        val afterStale = reduceSearch(s, SearchEvent.Loaded(1, "basi"))
        assertSame(s, afterStale)
        assertSame(s, reduceSearch(s, SearchEvent.Related(1, listOf(track(1)))))
        assertSame(s, reduceSearch(s, SearchEvent.Failed(1, SearchFailure("network"))))
        val ok = reduceSearch(s, SearchEvent.Loaded(2, "segar"))
        assertEquals("segar", ok.result)
        assertEquals(SearchStatus.Success, ok.status)
    }

    @Test
    fun relatedArrivesLaterWithoutHoldingTopResult() {
        var s = submit()
        s = reduceSearch(s, SearchEvent.Loaded(1, "top"))
        assertEquals(SearchStatus.Success, s.status)
        assertTrue(s.related.isEmpty())
        s = reduceSearch(s, SearchEvent.Related(1, (1..15).map(::track)))
        assertEquals(RELATED_LIMIT, s.related.size)
        assertEquals("t1", s.related.first().id.value)
        assertEquals("top", s.result)
    }

    @Test
    fun emptyRelatedIsIgnoredAndKeepsExisting() {
        var s = reduceSearch(submit(), SearchEvent.Loaded(1, "top"))
        s = reduceSearch(s, SearchEvent.Related(1, listOf(track(1))))
        val same = reduceSearch(s, SearchEvent.Related(1, emptyList()))
        assertSame(s, same)
        assertEquals(1, same.related.size)
    }

    @Test
    fun failureKeepsPreviousResultAndRetryRestartsSameRequest() {
        var s = submit(kind = SearchInputKind.Playlist, input = "https://x")
        s = reduceSearch(s, SearchEvent.Failed(1, SearchFailure("network")))
        assertEquals(SearchStatus.Error, s.status)
        assertEquals("Playlist failed to load", s.errorTitle)
        val loaded = reduceSearch(submit(), SearchEvent.Loaded(1, "lama"))
        val withOld = reduceSearch(loaded, SearchEvent.Submit(SearchInputKind.Search, "b"))
        val failedWithOld = reduceSearch(withOld, SearchEvent.Failed(2, SearchFailure("network")))
        assertEquals(SearchStatus.Error, failedWithOld.status)
        assertEquals("lama", failedWithOld.result) // "Playlist sebelumnya tetap ditampilkan"
        val retried = reduceSearch(s, SearchEvent.Retry)
        assertEquals(SearchStatus.Loading, retried.status)
        assertEquals(2, retried.requestId)
        assertEquals(SearchInputKind.Playlist, retried.kind)
        assertEquals("https://x", retried.input)
    }

    @Test
    fun retryOnlyWhenRetryableError() {
        val idle = SearchState<String>()
        assertSame(idle, reduceSearch(idle, SearchEvent.Retry))
        val loading = submit()
        assertSame(loading, reduceSearch(loading, SearchEvent.Retry))
        val blocked = reduceSearch(submit(), SearchEvent.Failed(1, SearchFailure("invalid_url", "x", canRetry = false)))
        assertSame(blocked, reduceSearch(blocked, SearchEvent.Retry))
    }

    @Test
    fun errorTitleDependsOnKind() {
        assertEquals("Song not found", SearchInputKind.Search.errorTitle())
        assertEquals("Playlist failed to load", SearchInputKind.Track.errorTitle())
        assertEquals("Playlist failed to load", SearchInputKind.Playlist.errorTitle())
        assertNull(SearchState<String>().errorTitle)
        assertNull(submit().errorTitle)
    }

    @Test
    fun userMessagesMatchLegacy() {
        for (code in listOf("network", "http", "api", "invalid_response")) {
            assertEquals("The server is having problems. Try again.", SearchFailure(code, "mentah").userMessage())
        }
        assertEquals("Tautan tidak valid", SearchFailure("invalid_url", "Tautan tidak valid").userMessage())
        assertEquals("no_audio", SearchFailure("no_audio").userMessage())
        assertEquals("invalid_query", SearchFailure("invalid_query", "").userMessage())
        assertEquals("An unexpected error occurred. Try again.", SearchFailure(null, "apa saja").userMessage())
    }

    @Test
    fun errorMappingTreatsCancellationAsNotAnError() {
        assertNull(failureOf(MvError.Cancelled))
        assertEquals("network", failureOf(MvError.Network(timedOut = true))?.code)
        assertEquals("invalid_response", failureOf(MvError.BadResponse("x"))?.code)
        assertNull(failureOf(MvError.Unexpected("Boom"))?.code)
        assertNull(failureOf(MvError.Playback(PlayerErrorCode.NoAudio))?.code)
        assertTrue(failureOf(MvError.Unsupported)!!.canRetry)
    }

    @Test
    fun loadedResultReplacesRelatedOfPreviousResult() {
        var s = reduceSearch(submit(), SearchEvent.Loaded(1, "a"))
        s = reduceSearch(s, SearchEvent.Related(1, listOf(track(1))))
        s = reduceSearch(s, SearchEvent.Submit(SearchInputKind.Search, "b"))
        s = reduceSearch(s, SearchEvent.Loaded(2, "b"))
        assertTrue(s.related.isEmpty())
    }

    @Test
    fun restoreWithOpenShowsResultButNeverAutoAdds() {
        val restore = SearchEvent.Restore(SearchInputKind.Playlist, "u", "pl", open = true)
        val s = reduceSearch(SearchState<String>(), restore)
        assertFalse(s.fresh)
        assertTrue(s.opened) // legacy `searchResults.set(true)`
        assertNull(s.autoAddKey)
        assertFalse(reduceSearch(s, SearchEvent.Submit(SearchInputKind.Search, "x")).openedByUser)
    }

    @Test
    fun restoredResultIsNotOpenedAndNotAutoAdded() {
        val s = reduceSearch(SearchState<String>(), SearchEvent.Restore(SearchInputKind.Playlist, "u", "pl"))
        assertEquals(SearchStatus.Success, s.status)
        assertFalse(s.fresh)
        assertFalse(s.opened) // jelajah tidak ditutup
        assertNull(s.autoAddKey) // tidak disimpan ulang ke Koleksi
        assertEquals("pl", s.result)
    }

    @Test
    fun autoAddOnlyForFreshPlaylistResults() {
        val pl = reduceSearch(submit(kind = SearchInputKind.Playlist), SearchEvent.Loaded(1, "p"))
        assertEquals(1L, pl.autoAddKey)
        assertNull(submit(kind = SearchInputKind.Playlist).autoAddKey) // belum sukses
        val search = reduceSearch(submit(kind = SearchInputKind.Search), SearchEvent.Loaded(1, "p"))
        assertNull(search.autoAddKey)
        val track = reduceSearch(submit(kind = SearchInputKind.Track), SearchEvent.Loaded(1, "p"))
        assertNull(track.autoAddKey)
        // Permintaan baru = kunci baru ("sekali per hasil").
        val second = reduceSearch(submit(pl, SearchInputKind.Playlist, "y"), SearchEvent.Loaded(2, "q"))
        assertEquals(2L, second.autoAddKey)
    }

    @Test
    fun queueMixingExcludesPlaylistLinks() {
        assertTrue(submit(kind = SearchInputKind.Search).canMixIntoQueue)
        assertTrue(submit(kind = SearchInputKind.Track).canMixIntoQueue)
        assertFalse(submit(kind = SearchInputKind.Playlist).canMixIntoQueue)
    }

    @Test
    fun clearReturnsToBrowseAndCancelsInFlight() {
        val loading = submit()
        val cleared = reduceSearch(loading, SearchEvent.Clear)
        assertEquals(SearchStatus.Idle, cleared.status)
        assertFalse(cleared.opened)
        assertSame(cleared, reduceSearch(cleared, SearchEvent.Loaded(loading.requestId, "basi")))
    }

    @Test
    fun openedOnlyForUserRequests() {
        assertFalse(SearchState<String>().opened)
        assertTrue(submit().opened)
    }
}
