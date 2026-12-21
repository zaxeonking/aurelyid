package com.musicverse.shared.domain.player

import com.musicverse.shared.domain.track.Track
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class RadioRefillTest {
    private fun refill(
        auto: Boolean = true,
        active: Boolean = false,
        repeat: RepeatMode = RepeatMode.Off,
        stopAfter: Boolean = false,
        index: Int? = 0,
        upcoming: Int = 12,
    ) = shouldRefillRadio(auto, active, repeat, stopAfter, index, upcoming)

    @Test
    fun refillDecision() {
        assertTrue(refill())
        assertTrue(refill(upcoming = 0))
        assertFalse(refill(upcoming = 13))
        assertFalse(refill(auto = false))
        assertTrue(refill(auto = false, active = true))
        assertFalse(refill(repeat = RepeatMode.One))
        assertTrue(refill(repeat = RepeatMode.Once))
        assertFalse(refill(stopAfter = true))
        assertFalse(refill(index = null))
    }

    @Test
    fun trackKeyIgnoresCaseAccentsAndSecondaryArtists() {
        val a = trackBy(0, "Beyoncé, Jay", "Café")
        val b = trackBy(1, "BEYONCE", " cafe ")
        assertEquals(radioTrackKey(a), radioTrackKey(b))
        assertEquals("cafe|beyonce", radioTrackKey(a))
        assertEquals(listOf("A", "B"), splitArtistNames(" A , ,B,"))
    }

    private fun finder(
        online: SimilarTrackSource? = null,
        log: List<Track> = emptyList(),
    ) = RadioFinder(online, { log }, Random(1))

    @Test
    fun onlineResultsAreFilteredAndCappedAtABatch() =
        runTest {
            val seed = trackBy(0, "S")
            val excluded = trackBy(1, "E")
            val results =
                listOf(seed, excluded, trackBy(50, "E", "T1")) +
                    List(20) { trackBy(100 + it, "O$it") } +
                    trackBy(300, "O0", "T100") // kunci sama dengan trackBy(100, "O0")
            val out = finder(online = SimilarTrackSource { results }).findSimilar(seed, setOf(radioTrackKey(excluded)))
            assertEquals(RadioPolicy.BATCH, out.size)
            assertTrue(out.none { it.id == seed.id || it.id == excluded.id })
            assertEquals(out.map(::radioTrackKey).distinct(), out.map(::radioTrackKey))
        }

    @Test
    fun failingOnlineFallsBackToHistoryWithSameArtistFirst() =
        runTest {
            val seed = trackBy(0, "Sia, Lain")
            val log =
                listOf(
                    trackBy(1, "Lain"),
                    trackBy(2, "Orang"),
                    trackBy(3, "Sia"),
                    trackBy(4, "Lain"),
                    trackBy(5, "Orang"),
                    trackBy(1, "Lain"),
                    seed,
                )
            val out = finder(online = SimilarTrackSource { error("offline") }, log = log).findSimilar(seed, emptySet())
            assertEquals(5, out.size) // satu per kunci, tanpa seed
            assertEquals(setOf("t1", "t3", "t4"), out.take(3).map { it.id.value }.toSet())
            assertEquals(setOf("t2", "t5"), out.drop(3).map { it.id.value }.toSet())
        }

    @Test
    fun cancellationIsNotSwallowed() =
        runTest {
            val f = finder(online = SimilarTrackSource { throw CancellationException("batal") })
            assertFailsWith<CancellationException> { f.findSimilar(trackBy(0, "S"), emptySet()) }
        }

    @Test
    fun endlessTriesOtherQueueTracksNewestFirst() =
        runTest {
            val queue = listOf(trackBy(0, "A"), trackBy(1, "B"), trackBy(2, "C"))
            val asked = mutableListOf<String>()
            val source =
                SimilarTrackSource {
                    asked += it.id.value
                    if (it.id.value == "t1") listOf(trackBy(10, "X"), trackBy(11, "Y")) else emptyList()
                }
            val out = finder(online = source).findEndless(queue[2], queue)
            assertEquals(listOf("t10", "t11"), out.map { it.id.value })
            assertEquals(listOf("t2", "t1"), asked)
        }

    @Test
    fun endlessRecyclesHistoryOlderThanTheLastTwenty() =
        runTest {
            val queue = List(25) { trackBy(it, "Artis$it") }
            val out = finder(log = queue).findEndless(queue.last(), queue)
            assertEquals(setOf("t0", "t1", "t2", "t3", "t4"), out.map { it.id.value }.toSet())
        }

    @Test
    fun endlessIsEmptyOnlyWhenHistoryIsEmpty() =
        runTest {
            val queue = listOf(trackBy(0, "A"))
            assertEquals(emptyList(), finder().findEndless(queue[0], queue))
        }

    @Test
    fun batchSpreadsArtistsAndCapsOneArtist() =
        runTest {
            val seed = trackBy(0, "Seed")
            // Relevansi tertinggi dikuasai satu artis (A); artis lain di belakang.
            val results = List(6) { trackBy(10 + it, "A") } + List(4) { trackBy(30 + it, "B$it") }
            val out = finder(online = SimilarTrackSource { results }).findSimilar(seed, emptySet())
            assertEquals(10, out.size)
            val artists = out.map { it.artistText }
            // Tidak ada dua artis A berurutan selama masih ada artis lain; 3 pertama sebelum artis lain terselip.
            assertEquals("A", artists[0])
            assertTrue(artists[1] != "A")
            assertTrue(artists.take(7).count { it == "A" } <= RadioPolicy.ARTIST_CAP)
        }

    @Test
    fun recentlyPlayedHistoryIsDemotedNotDropped() =
        runTest {
            val seed = trackBy(0, "Seed")
            val results = List(4) { trackBy(10 + it, "O$it") }
            val log = listOf(results[0], results[1]) // baru diputar
            val out = finder(online = SimilarTrackSource { results }, log = log).findSimilar(seed, emptySet())
            assertEquals(listOf("t12", "t13"), out.take(2).map { it.id.value })
            assertEquals(setOf("t10", "t11"), out.drop(2).map { it.id.value }.toSet())
        }

    @Test
    fun diversifyKeepsEverythingWhenOnlyOneArtistRemains() {
        val same = List(5) { trackBy(it, "Solo") }
        assertEquals(5, diversifyByArtist(same, limit = 15).size)
    }
}
