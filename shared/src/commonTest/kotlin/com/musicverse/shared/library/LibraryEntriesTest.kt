package com.musicverse.shared.library

import com.musicverse.shared.domain.library.LibrarySort
import com.musicverse.shared.domain.playlist.UserPlaylistSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryEntriesTest {
    private val byLower = Comparator<String> { a, b -> a.lowercase().compareTo(b.lowercase()) }

    private fun mineAt(
        id: String,
        at: Long,
        pinned: Boolean = false,
        sourceId: String? = null,
    ): UserPlaylistSummary = UserPlaylistSummary(id, id, 0, at, sourceId, pinned, trackCount = 0)

    private fun keys(entries: List<LibraryEntry>) = entries.map { it.key }

    @Test
    fun likedThenPinnedThenTheRestByRecentAcrossBothKinds() {
        val mine = listOf(mineAt("my-1", 10), mineAt("my-liked", 1), mineAt("my-2", 5, pinned = true), mineAt("my-3", 30))
        val saved = listOf(saved("x", 20), saved("y", 40))
        val e = arrangeLibraryEntries(mine, saved, LibrarySort.Recent, byLower)
        assertEquals(listOf("m:my-liked", "m:my-2", "s:id-y", "m:my-3", "s:id-x", "m:my-1"), keys(e))
    }

    @Test
    fun nameSortOrdersWithinTheFreeGroupOnly() {
        val mine = listOf(mineAt("my-b", 1), mineAt("my-liked", 1), mineAt("my-z", 1, pinned = true))
        val saved = listOf(saved("alfa", 1), saved("Charlie", 1))
        val e = arrangeLibraryEntries(mine, saved, LibrarySort.Name, byLower)
        assertEquals(listOf("m:my-liked", "m:my-z", "s:id-alfa", "s:id-Charlie", "m:my-b"), keys(e))
    }

    @Test
    fun savedCardOfADownloadedPlaylistIsHiddenBehindItsMineCopy() {
        val mine = listOf(mineAt("my-1", 1, sourceId = "id-a"))
        val saved = listOf(saved("a", 5), saved("b", 4))
        assertEquals(listOf("m:my-1", "s:id-b"), keys(arrangeLibraryEntries(mine, saved, LibrarySort.Recent, byLower)))
    }

    @Test
    fun sameIdInBothKindsKeepsDistinctKeys() {
        val mine = listOf(mineAt("id-a", 1))
        val e = arrangeLibraryEntries(mine, listOf(saved("a", 1)), LibrarySort.Recent, byLower)
        assertEquals(setOf("m:id-a", "s:id-a"), keys(e).toSet())
    }

    @Test
    fun tiesKeepMineBeforeSaved() {
        val e = arrangeLibraryEntries(listOf(mineAt("my-1", 7)), listOf(saved("s", 7)), LibrarySort.Recent, byLower)
        assertEquals(listOf("m:my-1", "s:id-s"), keys(e))
    }

    @Test
    fun pinOnLikedIsIgnoredAndLikedCannotBeSelected() {
        val e = arrangeLibraryEntries(listOf(mineAt("my-1", 9, pinned = true), mineAt("my-liked", 0, pinned = true)), emptyList(), LibrarySort.Recent, byLower)
        assertEquals(listOf("m:my-liked", "m:my-1"), keys(e))
        assertTrue(e.first().locked)
        assertEquals(listOf("m:my-1"), keys(e.selectable()))
        assertFalse(e.last().locked)
    }

    @Test
    fun countsUseAllMineIncludingLiked() {
        val mine = listOf(mineAt("my-liked", 0), mineAt("my-1", 1))
        val e = arrangeLibraryEntries(mine, listOf(saved("s", 1)), LibrarySort.Recent, byLower)
        assertEquals(LibraryEntryCounts(total = 3, mine = 2), libraryEntryCounts(e, mine))
    }
}
