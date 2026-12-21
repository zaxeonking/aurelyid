package com.musicverse.shared.home

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.history.PlayLogEntry
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ListenSignalsTest {
    @Test
    fun classifiesSkipFinishAndUnknown() {
        assertEquals(ListenOutcome.Unknown, classifyListen(1_000, 200)) // terlalu singkat: kemungkinan gagal putar
        assertEquals(ListenOutcome.Skipped, classifyListen(10_000, 200))
        assertEquals(ListenOutcome.Skipped, classifyListen(10_000, null))
        assertEquals(ListenOutcome.Unknown, classifyListen(90_000, 300)) // sebagian: tidak jelas
        assertEquals(ListenOutcome.Finished, classifyListen(190_000, 200))
        assertEquals(ListenOutcome.Unknown, classifyListen(20 * 60_000, 200)) // dijeda lama
        assertEquals(ListenOutcome.Finished, classifyListen(20_000, 20)) // lagu pendek diputar penuh
    }

    @Test
    fun trackerJudgesThePreviousTrackOnly() {
        val tracker = ListenTracker()
        assertNull(tracker.onStart(homeTrack("a"), 0L))
        val (track, outcome) = tracker.onStart(homeTrack("b"), 10_000L)!!
        assertEquals("a", track.id.value)
        assertEquals(ListenOutcome.Skipped, outcome)
        assertNull(tracker.onStart(homeTrack("c"), 10_500L)) // 0,5 dtk = gagal putar, bukan sinyal
    }

    @Test
    fun multiplierMovesWithSkipsAndFinishes() {
        val signals =
            ListenSignals(
                mapOf(
                    "disukai" to ArtistSignal(finishes = 12, skips = 0),
                    "dilewati" to ArtistSignal(finishes = 0, skips = 12),
                ),
            )
        assertEquals(1.0, signals.multiplier("baru"), 1e-9)
        assertTrue(signals.multiplier("disukai") > 1.0)
        assertTrue(signals.multiplier("dilewati") < 0.7)
        assertTrue(signals.multiplier("dilewati") >= 0.3)
    }

    @Test
    fun storeAccumulatesAndSurvivesRestart() =
        runTest {
            val kv = InMemoryKeyValueStore()
            val store = ListenSignalStore(kv)
            val t = homeTrack("x", artist = "Tulus, Tamu")
            store.add(t, ListenOutcome.Skipped)
            store.add(t, ListenOutcome.Skipped)
            store.add(t, ListenOutcome.Finished)
            store.add(t, ListenOutcome.Unknown)
            val read = ListenSignalStore(kv).read()
            assertEquals(ArtistSignal(finishes = 1, skips = 2), read.byArtist.getValue("tulus"))
            assertEquals(setOf("tulus"), read.byArtist.keys) // hanya artis utama
        }

    @Test
    fun corruptStoredValueReadsAsEmpty() =
        runTest {
            val kv = InMemoryKeyValueStore()
            kv.set("mv:taste:signals:k1", "{bukan json")
            assertTrue(ListenSignalStore(kv).read().byArtist.isEmpty())
        }

    @Test
    fun skippedArtistFallsInTheTasteRanking() {
        val now = 100 * DAY_MS
        val log =
            (1..6).map { PlayLogEntry(homeTrack("a$it", "Aaa"), now - DAY_MS, false) } +
                (1..5).map { PlayLogEntry(homeTrack("b$it", "Bbb"), now - DAY_MS, false) }
        val plain = buildTasteProfile(log, emptyList(), emptyList(), now)
        assertEquals("Aaa", plain.artists.first().name)
        val skipped = ListenSignals(mapOf("aaa" to ArtistSignal(finishes = 0, skips = 15)))
        val withSignals = buildTasteProfile(log, emptyList(), emptyList(), now, skipped)
        assertEquals("Bbb", withSignals.artists.first().name)
    }

    @Test
    fun likedTracksLiftTheirArtist() {
        val now = 100 * DAY_MS
        val log =
            (1..6).map { PlayLogEntry(homeTrack("a$it", "Aaa"), now - DAY_MS, false) } +
                (1..5).map { PlayLogEntry(homeTrack("b$it", "Bbb"), now - DAY_MS, false) }
        val liked = (1..3).map { homeTrack("l$it", "Bbb") }
        val profile = buildTasteProfile(log, emptyList(), emptyList(), now, likedTracks = liked)
        assertEquals("Bbb", profile.artists.first().name)
        // Batas per artis: 100 lagu disukai tidak menutup artis lain.
        val many = (1..100).map { homeTrack("m$it", "Bbb") }
        val capped = buildTasteProfile(log, emptyList(), emptyList(), now, likedTracks = many)
        val bbb = capped.artists.first { it.name == "Bbb" }.weight
        val plain = buildTasteProfile(log, emptyList(), emptyList(), now).artists.first { it.name == "Bbb" }.weight
        assertTrue(bbb - plain <= 4.0 + 1e-9)
    }
}
