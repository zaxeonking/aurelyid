package com.musicverse.shared.library

import com.musicverse.shared.sync.RemotePlaylistRef
import kotlin.test.Test
import kotlin.test.assertEquals

class RemoteListArrangeTest {
    private val order = Comparator<String> { a, b -> a.lowercase().compareTo(b.lowercase()) }
    private val refs =
        listOf(
            RemotePlaylistRef("1", "Zen", 10),
            RemotePlaylistRef("2", "alpha", null),
            RemotePlaylistRef("3", "Beta Mix", 40),
            RemotePlaylistRef("4", "Gamma", 40),
        )

    private fun ids(
        query: String = "",
        sort: RemoteSort = RemoteSort.Default,
    ) = arrangeRemoteRefs(refs, query, sort, order).map { it.id }

    @Test
    fun defaultKeepsServiceOrder() = assertEquals(listOf("1", "2", "3", "4"), ids())

    @Test
    fun queryFiltersByNameIgnoringCaseAndEdgeSpaces() {
        assertEquals(listOf("3"), ids(query = "  BETA "))
        assertEquals(emptyList(), ids(query = "nope"))
    }

    @Test
    fun nameSortUsesComparator() = assertEquals(listOf("2", "3", "4", "1"), ids(sort = RemoteSort.Name))

    @Test
    fun mostSongsIsStableAndPutsUnknownLast() = assertEquals(listOf("3", "4", "1", "2"), ids(sort = RemoteSort.MostSongs))

    @Test
    fun sortCyclesThroughAllThree() {
        assertEquals(RemoteSort.Name, RemoteSort.Default.next())
        assertEquals(RemoteSort.MostSongs, RemoteSort.Name.next())
        assertEquals(RemoteSort.Default, RemoteSort.MostSongs.next())
    }
}
