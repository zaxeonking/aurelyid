package com.musicverse.shared.home

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.domain.catalog.NewAlbumHit
import com.musicverse.shared.domain.catalog.PlaylistHit
import com.musicverse.shared.domain.catalog.PlaylistHitWithTracks
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeCacheTest {
    private class FakeClock(
        var now: Long,
    ) : Clock {
        override fun nowMs(): Long = now
    }

    private val ttl = 1_000L
    private val key = "mv:home:test"
    private val codec = ListCodec(TextCodec)
    private val store = InMemoryKeyValueStore()
    private val clock = FakeClock(10_000)
    private val cache = HomeCache(store, clock)

    @Test
    fun missLoadsAndStores() =
        runTest {
            var calls = 0
            val out = cache.cached(key, ttl, codec) { calls++; listOf("a") }
            assertEquals(listOf("a"), out)
            assertEquals(1, calls)
            assertEquals(
                """{"at":10000,"data":["a"]}""",
                store.get(key),
            )
        }

    @Test
    fun freshCopyIsServedWithoutLoading() =
        runTest {
            cache.cached(key, ttl, codec) { listOf("a") }
            clock.now += 999
            var calls = 0
            val out = cache.cached(key, ttl, codec) { calls++; listOf("b") }
            assertEquals(listOf("a"), out)
            assertEquals(0, calls)
        }

    @Test
    fun expiredCopyIsRefreshedAtExactlyTtl() =
        runTest {
            cache.cached(key, ttl, codec) { listOf("a") }
            clock.now += ttl // legacy: `now - at < ttl` -> tepat ttl sudah basi
            val out = cache.cached(key, ttl, codec) { listOf("b") }
            assertEquals(listOf("b"), out)
        }

    @Test
    fun failedRefreshFallsBackToStaleCopy() =
        runTest {
            cache.cached(key, ttl, codec) { listOf("a") }
            clock.now += 5 * ttl
            assertEquals(listOf("a"), cache.cached(key, ttl, codec) { null })
            // Salinan lama tidak ditimpa/dihapus oleh kegagalan.
            assertEquals(listOf("a"), cache.cached(key, ttl, codec) { null })
        }

    @Test
    fun failedLoadWithoutCopyIsNull() =
        runTest {
            assertNull(cache.cached(key, ttl, codec) { null })
            assertNull(store.get(key))
        }

    @Test
    fun corruptOrForeignEntriesCountAsMissing() =
        runTest {
            val broken =
                listOf(
                    "[[}",
                    "[]",
                    """{"at":"x","data":["a"]}""",
                    """{"at":1}""",
                    """{"at":1,"data":"bukan daftar"}""",
                )
            for (raw in broken) {
                store.set(key, raw)
                var calls = 0
                val out = cache.cached(key, ttl, codec) { calls++; listOf("baru") }
                assertEquals(listOf("baru"), out, raw)
                assertEquals(1, calls, raw)
            }
        }

    @Test
    fun legacyTypeScriptShapedTracksAreIgnored() =
        runTest {
            // Cache legacy memakai `artists`/`cover`, bukan `artistText`/`coverUrl`: tidak boleh terbaca sebagian.
            store.set(
                key,
                """{"at":10000,"data":[{"id":"1","title":"T","artists":"A","album":"","cover":"c","durationSec":1}]}""",
            )
            var calls = 0
            val out = cache.cached(key, ttl, ListCodec(TrackCodec)) { calls++; null }
            assertNull(out)
            assertEquals(1, calls)
        }

    private val track = Track(TrackId("1"), "T", "A", "Alb", 215, "c", "https://open.spotify.com/track/x", "ISRC1")
    private val bare = Track(TrackId("2"), "U", "B", "", null, null, null, null)

    private fun <T : Any> roundTrip(
        c: CacheCodec<T>,
        v: T,
    ): T? = c.decode(Json.parseToJsonElement(c.encode(v).toString()))

    @Test
    fun codecsRoundTrip() {
        assertEquals(track, roundTrip(TrackCodec, track))
        assertEquals(bare, roundTrip(TrackCodec, bare))
        val artist = Artist("9", "N", "http://p", 12_345_678_901L)
        assertEquals(artist, roundTrip(ArtistCodec, artist))
        assertEquals(artist.copy(pictureUrl = null), roundTrip(ArtistCodec, artist.copy(pictureUrl = null)))
        val genre = Genre("1", "Pop", null)
        assertEquals(genre, roundTrip(GenreCodec, genre))
        val hit = PlaylistHit("5", "P", "c", "xl", 42, "Deezer", "desk")
        assertEquals(hit, roundTrip(PlaylistHitCodec, hit))
        val bareHit = hit.copy(coverUrl = null, coverXlUrl = null, createdBy = null, description = null)
        assertEquals(bareHit, roundTrip(PlaylistHitCodec, bareHit))
        val album = NewAlbumHit("7", "Alb", "Art", null)
        assertEquals(album, roundTrip(NewAlbumHitCodec, album))
        val full = PlaylistHitWithTracks(hit, listOf(track, bare))
        assertEquals(full, roundTrip(PlaylistHitWithTracksCodec, full))
        assertEquals("deskripsi", roundTrip(TextCodec, "deskripsi"))
    }

    @Test
    fun listCodecRejectsWholeListWhenOneItemIsBroken() {
        val c = ListCodec(ArtistCodec)
        assertNull(c.decode(Json.parseToJsonElement("""[{"id":"1","name":"a"},{"id":"2"}]""")))
        val lenient = Json.parseToJsonElement("""[{"id":"1","name":"a"},{"id":"2","name":"b","fans":"x"}]""")
        assertEquals(2, c.decode(lenient)?.size)
        assertEquals(emptyList(), c.decode(Json.parseToJsonElement("[]")))
    }

    @Test
    fun keysUseK1VersionAndNeverTheLegacyOnes() {
        assertEquals("mv:home:radio:k1:42", HomeCacheKeys.radio("42"))
        assertEquals("mv:home:shelf:k1:indie", HomeCacheKeys.shelf("indie"))
        assertEquals("mv:browse:mood:k1:deep focus", HomeCacheKeys.mood("deep focus"))
        assertEquals(6 * 3_600_000L, HomeTtl.CHART)
        assertEquals(30 * 86_400_000L, HomeTtl.ARTIST)
    }
}
