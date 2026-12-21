package com.musicverse.shared.library

import com.musicverse.shared.domain.library.LibraryPrefs
import com.musicverse.shared.domain.library.LibrarySort
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryArrangeTest {
    private val byLower = Comparator<String> { a, b -> a.lowercase().compareTo(b.lowercase()) }

    @Test
    fun recentIsNewestFirstAndStable() {
        val list = listOf(saved("a", 5), saved("b", 9), saved("c", 5))
        val titles = arrangeCollection(list, LibrarySort.Recent, byLower).map { it.playlist.title }
        assertEquals(listOf("b", "a", "c"), titles)
    }

    @Test
    fun nameUsesGivenComparator() {
        val list = listOf(saved("beta", 1), saved("Alfa", 2), saved("charlie", 3))
        val titles = arrangeCollection(list, LibrarySort.Name, byLower).map { it.playlist.title }
        assertEquals(listOf("Alfa", "beta", "charlie"), titles)
    }

    @Test
    fun likedFirstThenPinnedThenRestKeepingStoredOrder() {
        val list = listOf(mine("my-1"), mine("my-liked"), mine("my-2", pinned = true), mine("my-3"), mine("my-4", pinned = true))
        assertEquals(listOf("my-liked", "my-2", "my-4", "my-1", "my-3"), arrangeUserPlaylists(list).map { it.id })
    }

    @Test
    fun pinOnLikedIsIgnoredAndLikedIsNotInvented() {
        assertEquals(listOf("my-liked", "my-1"), arrangeUserPlaylists(listOf(mine("my-1"), mine("my-liked", pinned = true))).map { it.id })
        assertEquals(listOf("my-1"), arrangeUserPlaylists(listOf(mine("my-1"))).map { it.id })
    }

    @Test
    fun mineIsEmptyOnlyWhenNothingButEmptyLiked() {
        val prefs = LibraryPrefs()
        fun content(vararg m: com.musicverse.shared.domain.playlist.UserPlaylist) = buildLibraryContent(emptyList(), emptyList(), m.toList(), prefs, byLower)
        assertTrue(content(mine("my-liked")).mineEmpty)
        assertFalse(content(mine("my-liked"), mine("my-1")).mineEmpty)
        assertFalse(content(mine("my-liked", tracks = listOf(libTrack(1)))).mineEmpty)
        assertTrue(content().collectionEmpty && content().recentEmpty)
    }

    @Test
    fun likedPodcastsFollowsLikedSongsAndCountsAsBuiltIn() {
        val list = listOf(mine("my-1"), mine("my-liked-podcasts"), mine("my-liked"), mine("my-2", pinned = true))
        assertEquals(listOf("my-liked", "my-liked-podcasts", "my-2", "my-1"), arrangeUserPlaylists(list).map { it.id })
        val content =
            buildLibraryContent(emptyList(), emptyList(), listOf(mine("my-liked"), mine("my-liked-podcasts")), LibraryPrefs(), byLower)
        assertTrue(content.mineEmpty)
    }
}
