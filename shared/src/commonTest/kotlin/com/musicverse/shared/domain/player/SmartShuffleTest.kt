package com.musicverse.shared.domain.player

import com.musicverse.shared.data.stored.readRadioAuto
import com.musicverse.shared.data.stored.readSmartShuffle
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal fun trackBy(
    i: Int,
    artist: String,
    title: String = "T$i",
) = Track(TrackId("t$i"), title, artist, "", 200, null, "https://x/$i", null)

/** Angka dicocokkan dengan cermin Python (`smart.py`): pembobotan dan properti artis berdampingan. */
class SmartShuffleTest {
    private val distinct = List(5) { trackBy(it, "Artis${'A' + it}") }

    @Test
    fun rarelyPlayedTracksComeEarlierAndFavouritesLast() {
        val counts = mapOf(recentKey(distinct[1]) to 999)
        val late = SmartShuffle({ counts }, nextDouble = { 0.99999 })
        assertEquals(listOf(0, 4, 3, 2, 1), late.order(distinct, 0))
        val first = SmartShuffle({ counts }, nextDouble = { 0.0 })
        assertEquals(listOf(0, 1, 2, 3, 4), first.order(distinct, 0))
    }

    @Test
    fun sameArtistIsNotAdjacentWhileOthersRemain() {
        val queue = "XXYYZZ".mapIndexed { i, c -> trackBy(i, c.toString()) }
        repeat(50) { seed ->
            val order = SmartShuffle({ emptyMap() }, Random(seed)).order(queue, 0)
            assertEquals(queue.indices.toList(), order.sorted())
            assertEquals(0, order.first())
            order.zipWithNext().forEach { (a, b) ->
                assertTrue(leadArtist(queue[a]) != leadArtist(queue[b]), "seed $seed order $order")
            }
        }
    }

    @Test
    fun startIndexIsAlwaysFirstAndOutOfRangeStartIsStillAPermutation() {
        val queue = "XXXYYZ".mapIndexed { i, c -> trackBy(i, c.toString()) }
        repeat(20) {
            val o = SmartShuffle({ emptyMap() }, Random(it)).order(queue, 3)
            assertEquals(3, o.first())
            assertEquals(queue.indices.toList(), o.sorted())
        }
        assertEquals(queue.indices.toList(), SmartShuffle({ emptyMap() }).order(queue, -1).sorted())
    }

    @Test
    fun shortQueuesUsePlainShuffle() {
        val two = listOf(trackBy(0, "A"), trackBy(1, "A"))
        assertEquals(listOf(1, 0), SmartShuffle({ emptyMap() }).order(two, 1))
        assertEquals(emptyList(), SmartShuffle({ emptyMap() }).order(emptyList(), 0))
    }

    @Test
    fun playCountsUseRecentKeyAndCapTheLog() {
        val a = trackBy(0, "A")
        val b = trackBy(1, "B")
        val log = List(1_600) { PlayLogEntry(a, 1_000L - it, false) } + PlayLogEntry(b, 1L, false)
        val counts = playCountsOf(log)
        assertEquals(1_500, counts[recentKey(a)])
        assertEquals(null, counts[recentKey(b)]) // di luar 1.500 terbaru
        assertEquals(2, playCountsOf(listOf(PlayLogEntry(b, 2, false), PlayLogEntry(b, 1, true)))[recentKey(b)])
    }

    @Test
    fun switchableShuffleFollowsTheFlag() {
        var smart = false
        val s = SwitchableShuffle({ smart }, { _, _ -> listOf(9) }, { _, _ -> listOf(8) })
        assertEquals(listOf(8), s.order(distinct, 0))
        smart = true
        assertEquals(listOf(9), s.order(distinct, 0))
    }

    @Test
    fun legacySettingsReaders() {
        // Bawaan MENYALA: hanya JSON `false` sungguhan yang mematikan.
        assertTrue(readSmartShuffle(null))
        assertTrue(readSmartShuffle("""{"on":true}"""))
        assertTrue(readSmartShuffle("""{"on":"false"}"""))
        assertFalse(readSmartShuffle("""{"on":false}"""))
        assertTrue(readSmartShuffle("[true]"))
        assertTrue(readSmartShuffle("bukan json"))
        assertTrue(readRadioAuto(null))
        assertTrue(readRadioAuto("""{"auto":true}"""))
        assertFalse(readRadioAuto("""{"auto":false}"""))
        assertTrue(readRadioAuto("""{"auto":"false"}"""))
        assertTrue(readRadioAuto("bukan json"))
    }
}
