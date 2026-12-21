package com.musicverse.shared.search

import com.musicverse.shared.domain.catalog.Artist
import kotlin.test.Test
import kotlin.test.assertEquals

class ArtistRecentStoreTest {
    @Test
    fun parseToleratesBrokenInputLikeLegacy() {
        assertEquals(emptyList(), ArtistRecentStore.parse(null))
        assertEquals(emptyList(), ArtistRecentStore.parse("bukan json"))
        assertEquals(emptyList(), ArtistRecentStore.parse("{\"a\":1}"))
        val raw = """[{"id":"1","name":"Tulus","picture":"u","fans":12},{"id":5,"name":"X"},{"id":"2","name":"Raisa","picture":3,"fans":"a"},7]"""
        assertEquals(
            listOf(Artist("1", "Tulus", "u", 12), Artist("2", "Raisa", null, 0)),
            ArtistRecentStore.parse(raw),
        )
    }

    @Test
    fun parseKeepsAtMostEight() {
        val raw = (1..10).joinToString(",", "[", "]") { """{"id":"$it","name":"N$it","picture":"","fans":0}""" }
        assertEquals(8, ArtistRecentStore.parse(raw).size)
    }

    @Test
    fun writeUsesLegacyShape() =
        kotlinx.coroutines.test.runTest {
            val kv = com.musicverse.shared.data.storage.InMemoryKeyValueStore()
            ArtistRecentStore(kv).write(listOf(Artist("1", "Tulus", null, 12)))
            assertEquals("""[{"id":"1","name":"Tulus","picture":"","fans":12}]""", kv.get(ARTIST_RECENT_KEY))
        }
}
