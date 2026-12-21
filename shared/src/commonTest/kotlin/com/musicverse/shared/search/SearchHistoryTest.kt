package com.musicverse.shared.search

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchHistoryTest {
    @Test
    fun parseRejectsNonArraysAndBrokenJson() {
        assertEquals(emptyList(), parseSearchHistory(null))
        assertEquals(emptyList(), parseSearchHistory("{}"))
        assertEquals(emptyList(), parseSearchHistory("[[}"))
        assertEquals(emptyList(), parseSearchHistory("\"abc\""))
    }

    @Test
    fun parseKeepsOnlyNonBlankStringsAsIs() {
        assertEquals(listOf("a b", " c "), parseSearchHistory("""["a b", 3, null, "  ", " c ", true, ""]"""))
    }

    @Test
    fun parseCapsAtTwenty() {
        val raw = (1..30).joinToString(prefix = "[", postfix = "]") { "\"q$it\"" }
        val out = parseSearchHistory(raw)
        assertEquals(20, out.size)
        assertEquals("q1", out.first())
        assertEquals("q20", out.last())
    }

    @Test
    fun recordTrimsAndCollapsesWhitespace() {
        assertEquals(listOf("hati hati"), recordSearchIn(emptyList(), "  hati \t  hati "))
    }

    @Test
    fun recordRejectsTooShortOrTooLong() {
        assertNull(recordSearchIn(listOf("x"), "a"))
        assertNull(recordSearchIn(listOf("x"), "   a   "))
        assertNull(recordSearchIn(listOf("x"), "a".repeat(81)))
        assertEquals(listOf("ab"), recordSearchIn(emptyList(), "ab"))
        assertEquals(listOf("a".repeat(80)), recordSearchIn(emptyList(), "a".repeat(80)))
    }

    @Test
    fun recordMovesDuplicateToFrontIgnoringCase() {
        assertEquals(listOf("Dewa 19", "b", "c"), recordSearchIn(listOf("b", "dewa 19", "c"), "Dewa 19"))
    }

    @Test
    fun recordKeepsAtMostTwenty() {
        val old = (1..20).map { "q$it" }
        val next = recordSearchIn(old, "baru")!!
        assertEquals(20, next.size)
        assertEquals("baru", next.first())
        assertEquals("q19", next.last())
    }

    @Test
    fun storeRoundTripAndClear() =
        runTest {
            val store = SearchHistoryStore(InMemoryKeyValueStore())
            assertEquals(emptyList(), store.read())
            store.record("noah")
            store.record("  peterpan ")
            store.record("x") // ditolak
            assertEquals(listOf("peterpan", "noah"), store.read())
            store.clear()
            assertEquals(emptyList(), store.read())
        }

    @Test
    fun podcastHistoryIsSeparateFromSongHistory() =
        runTest {
            val kv = InMemoryKeyValueStore()
            val songs = SearchHistoryStore(kv)
            val podcasts = SearchHistoryStore(kv, PODCAST_SEARCH_HISTORY_KEY)
            songs.record("noah")
            podcasts.record("easy pace")
            assertEquals(listOf("noah"), songs.read())
            assertEquals(listOf("easy pace"), podcasts.read())
            podcasts.clear()
            assertEquals(emptyList(), podcasts.read())
            assertEquals(listOf("noah"), songs.read())
        }
}
