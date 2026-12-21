package com.musicverse.shared.search

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.data.storage.isBackupKey
import com.musicverse.shared.domain.catalog.Artist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FollowedArtistsTest {
    private val tulus = Artist("1", "Tulus", "u", 12)
    private val raisa = Artist("2", "Raisa", null, 0)

    @Test
    fun followPutsNewestFirstWithoutDuplicates() {
        val a = followedWith(emptyList(), tulus, nowMs = 10)
        val b = followedWith(a, raisa, nowMs = 20)
        assertEquals(listOf("2", "1"), b.map { it.artist.id })
        assertEquals(listOf(20L, 10L), b.map { it.followedAtMs })
    }

    @Test
    fun followingAgainKeepsOrderAndOriginalTimeButRefreshesDetails() {
        val base = followedWith(followedWith(emptyList(), tulus, 10), raisa, 20)
        val again = followedWith(base, tulus.copy(fans = 99), nowMs = 30)
        assertEquals(listOf("2", "1"), again.map { it.artist.id })
        assertEquals(10L, again.last().followedAtMs)
        assertEquals(99L, again.last().artist.fans)
    }

    @Test
    fun followIsCappedAndDropsTheOldest() {
        var list = emptyList<FollowedArtist>()
        for (i in 1..MAX_FOLLOWED_ARTISTS + 5) list = followedWith(list, Artist("$i", "A$i", null, 0), i.toLong())
        assertEquals(MAX_FOLLOWED_ARTISTS, list.size)
        assertEquals("${MAX_FOLLOWED_ARTISTS + 5}", list.first().artist.id)
        assertFalse(isFollowing(list, "1"))
    }

    @Test
    fun toggleFollowsThenUnfollows() {
        val on = toggleFollow(emptyList(), tulus, 5)
        assertTrue(on.following)
        assertTrue(isFollowing(on.list, "1"))
        val off = toggleFollow(on.list, tulus, 6)
        assertFalse(off.following)
        assertEquals(emptyList(), off.list)
    }

    @Test
    fun unfollowUnknownIdChangesNothing() {
        val list = followedWith(emptyList(), tulus, 1)
        assertEquals(list, followedWithout(list, "zzz"))
    }

    @Test
    fun parseToleratesBrokenInput() {
        assertEquals(emptyList(), FollowedArtistStore.parse(null))
        assertEquals(emptyList(), FollowedArtistStore.parse("bukan json"))
        assertEquals(emptyList(), FollowedArtistStore.parse("{\"a\":1}"))
        val raw =
            """[{"id":"1","name":"Tulus","picture":"u","fans":12,"at":7},{"id":5,"name":"X"},""" +
                """{"id":"2","name":"Raisa","picture":3,"fans":"a","at":"b"},{"id":"1","name":"Kembar"},7]"""
        assertEquals(
            listOf(FollowedArtist(tulus, 7), FollowedArtist(raisa, 0)),
            FollowedArtistStore.parse(raw),
        )
    }

    @Test
    fun storeRoundTripsThroughKv() =
        kotlinx.coroutines.test.runTest {
            val kv = InMemoryKeyValueStore()
            val store = FollowedArtistStore(kv)
            assertEquals(emptyList(), store.read())
            val list = listOf(FollowedArtist(raisa, 20), FollowedArtist(tulus, 10))
            store.write(list)
            assertEquals(list, store.read())
        }

    @Test
    fun keyIsPartOfBackups() {
        assertTrue(isBackupKey(ARTIST_FOLLOWED_KEY))
    }
}
