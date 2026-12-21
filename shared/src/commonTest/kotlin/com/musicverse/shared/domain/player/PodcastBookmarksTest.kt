package com.musicverse.shared.domain.player

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PodcastBookmarksTest {
    private fun bm(
        s: Int,
        l: String = "",
        at: Long = 0,
    ) = PodcastBookmark(s, l, at)

    private val episode = Track(TrackId("ytpod:1"), "Eps 12", "Show A", "", 3600, null, null, null)
    private val sameEpisodeOtherId = episode.copy(id = TrackId("copy-9"))

    @Test
    fun addKeepsListSortedByTime() {
        val l = addBookmark(addBookmark(emptyList(), 300, "b", 1), 60, "a", 2)
        assertEquals(listOf(60, 300), l.map { it.seconds })
    }

    @Test
    fun nearbyBookmarksMergeAndKeepOldLabelWhenNewIsBlank() {
        val l = addBookmark(listOf(bm(100, "lucu", 5)), 101, "  ", 9)
        assertEquals(1, l.size)
        assertEquals("lucu", l[0].label)
        assertEquals(101, l[0].seconds)
        assertEquals(5L, l[0].createdAtMs)
        assertEquals("baru", addBookmark(l, 100, "baru", 10)[0].label)
    }

    @Test
    fun negativeSecondsClampToZero() {
        assertEquals(0, addBookmark(emptyList(), -4, "", 1)[0].seconds)
    }

    @Test
    fun capDropsOldestCreatedNotEarliestTime() {
        var l = emptyList<PodcastBookmark>()
        for (i in 0 until MAX_BOOKMARKS_PER_EPISODE) l = addBookmark(l, i * 10, "", i.toLong() + 10)
        l = addBookmark(l, 5_000, "", 1_000)
        assertEquals(MAX_BOOKMARKS_PER_EPISODE, l.size)
        assertEquals(5_000, l.last().seconds)
        assertEquals(false, l.any { it.seconds == 0 })
    }

    @Test
    fun nextAndPreviousSkipTheOneYouAreOn() {
        val l = listOf(bm(60), bm(300), bm(900))
        assertEquals(300, nextBookmark(l, 60.0)?.seconds)
        assertEquals(60, nextBookmark(l, 0.0)?.seconds)
        assertNull(nextBookmark(l, 900.0))
        assertEquals(60, previousBookmark(l, 302.0)?.seconds)
        assertEquals(300, previousBookmark(l, 310.0)?.seconds)
        assertNull(previousBookmark(l, 61.0))
    }

    @Test
    fun roundTripsAndRejectsGarbage() {
        val l = listOf(bm(10, "a \"quote\"", 3), bm(20, "", 4))
        assertEquals(l, parseBookmarks(bookmarksText(l)))
        assertEquals(emptyList(), parseBookmarks(null))
        assertEquals(emptyList(), parseBookmarks("bukan json"))
        assertEquals(listOf(7), parseBookmarks("""[{"s":7},{"s":-1},{"x":1},5,{"s":7}]""").map { it.seconds })
    }

    @Test
    fun storeSharesBookmarksAcrossCopiesOfTheSameEpisode() =
        runTest {
            val store = PodcastBookmarks(InMemoryKeyValueStore())
            store.add(episode, 120, "intro selesai", 1)
            assertEquals(listOf(120), store.list(sameEpisodeOtherId).map { it.seconds })
            assertEquals(1, store.episodeCount())
            store.remove(sameEpisodeOtherId, 120)
            assertEquals(0, store.episodeCount())
        }
}
