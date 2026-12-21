package com.musicverse.shared.library

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.domain.playlist.LIKED_PODCASTS_ID
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PodcastPlaylistsTest {
    @Test
    fun parseIsTolerant() {
        assertEquals(emptySet(), parsePodcastIds(null))
        assertEquals(emptySet(), parsePodcastIds("bukan json"))
        assertEquals(emptySet(), parsePodcastIds("{\"a\":1}"))
        assertEquals(setOf("my-a", "my-b"), parsePodcastIds("[\"my-a\",1,\"\",\"my-b\",\"my-a\",null]"))
    }

    @Test
    fun likedSongsIsNeverAPodcast() {
        assertEquals(emptySet(), parsePodcastIds("[\"$LIKED_ID\"]"))
        assertEquals(emptySet(), podcastIdsWith(emptySet(), LIKED_ID, true))
    }

    @Test
    fun markAndUnmark() {
        val on = podcastIdsWith(emptySet(), "my-a", true)
        assertEquals(setOf("my-a"), on)
        assertEquals(on, podcastIdsWith(on, "my-a", true))
        assertEquals(emptySet(), podcastIdsWith(on, "my-a", false))
        assertEquals(emptySet(), podcastIdsWith(emptySet(), "my-zzz", false))
    }

    @Test
    fun splitsPlaylistsFromPodcastsKeepingOrder() {
        val all = listOf(mine(LIKED_ID), mine("my-1"), mine("my-2"), mine("my-3"))
        val ids = setOf("my-3", "my-1", LIKED_ID)
        assertEquals(listOf(LIKED_ID, "my-2"), all.withoutPodcasts(setOf("my-1", "my-3")).map { it.id })
        assertEquals(listOf("my-1", "my-3"), all.podcastsOnly(ids).map { it.id })
    }

    @Test
    fun storeRoundTripsAndSurvivesCorruption() =
        runTest {
            val kv = InMemoryKeyValueStore()
            val store = PodcastPlaylistStore(kv)
            // "Liked Podcasts" bawaan selalu dianggap podcast, walau tak ada tanda tersimpan.
            assertEquals(setOf(LIKED_PODCASTS_ID), store.read())
            store.write(setOf("my-a", "my-b"))
            assertEquals(setOf("my-a", "my-b", LIKED_PODCASTS_ID), store.read())
            kv.set(PODCAST_PLAYLISTS_KEY, "{rusak")
            assertEquals(setOf(LIKED_PODCASTS_ID), store.read())
        }

    @Test
    fun keyIsPartOfBackups() {
        assertTrue(com.musicverse.shared.data.storage.isBackupKey(PODCAST_PLAYLISTS_KEY))
    }

    @Test
    fun likedPodcastsIsBuiltInAndAlwaysFirstInPodcasts() {
        val all = listOf(mine(LIKED_ID), mine("my-1"), mine(LIKED_PODCASTS_ID), mine("my-2"))
        val ids = setOf("my-1", "my-2")
        // Tanda tersimpan tidak pernah memuat id bawaan.
        assertEquals(emptySet(), parsePodcastIds("[\"$LIKED_PODCASTS_ID\"]"))
        assertEquals(emptySet(), podcastIdsWith(emptySet(), LIKED_PODCASTS_ID, true))
        // Podcasts: Liked Podcasts paling atas walau tak ada di [ids]; Liked Songs tak pernah ikut.
        assertEquals(listOf(LIKED_PODCASTS_ID, "my-1", "my-2"), all.podcastsOnly(ids).map { it.id })
        // Daftar Playlist di Pustaka tidak pernah memuat Liked Podcasts.
        assertEquals(listOf(LIKED_ID), all.withoutPodcasts(ids).map { it.id })
    }
}
