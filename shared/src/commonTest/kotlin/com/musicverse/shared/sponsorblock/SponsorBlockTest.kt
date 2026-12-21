package com.musicverse.shared.sponsorblock

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SponsorBlockParseTest {
    @Test
    fun parsesSortsAndDropsInvalid() {
        val raw =
            """[
              {"segment":[50.5,60],"category":"sponsor","actionType":"skip"},
              {"segment":[10,20],"category":"music_offtopic"},
              {"segment":[5,5],"category":"sponsor","actionType":"skip"},
              {"segment":[-1,3],"category":"sponsor","actionType":"skip"},
              {"segment":[1,2],"category":"poi_highlight","actionType":"poi"},
              {"segment":[1],"category":"sponsor"},
              "junk"
            ]"""
        val out = parseSkipSegments(raw)
        assertEquals(listOf(SkipSegment(10.0, 20.0, "music_offtopic"), SkipSegment(50.5, 60.0, "sponsor")), out)
    }

    @Test
    fun badJsonIsEmpty() {
        assertTrue(parseSkipSegments("not json").isEmpty())
        assertTrue(parseSkipSegments("{}").isEmpty())
    }

    @Test
    fun flagReadDefaultsOff() {
        assertFalse(readSponsorBlock(null))
        assertTrue(readSponsorBlock("true"))
        assertEquals("false", sponsorBlockText(false))
    }
}

class NextSkipTargetTest {
    private val segs = listOf(SkipSegment(10.0, 20.0, "a"), SkipSegment(50.0, 60.0, "b"))

    @Test
    fun insideSegmentReturnsItsEnd() {
        assertEquals(0 to 20.0, nextSkipTarget(segs, 12.0, emptySet()))
        assertEquals(0 to 20.0, nextSkipTarget(segs, 9.8, emptySet())) // dalam toleransi awal
        assertNull(nextSkipTarget(segs, 9.0, emptySet()))
        assertNull(nextSkipTarget(segs, 20.0, emptySet())) // akhir eksklusif
        assertEquals(1 to 60.0, nextSkipTarget(segs, 55.0, setOf(0)))
    }

    @Test
    fun doneSegmentIsNotSkippedAgainAndDurationClamps() {
        assertNull(nextSkipTarget(segs, 12.0, setOf(0)))
        assertEquals(1 to 55.0, nextSkipTarget(segs, 52.0, emptySet(), durationSeconds = 55.0))
    }
}

class SponsorBlockSkipperTest {
    @Test
    fun fetchesOncePerVideoAndSeeksOncePerSegment() =
        runTest {
            var fetches = 0
            val seeks = mutableListOf<Double>()
            var video: String? = "vid1"
            var pos = 0.0
            val skipper =
                SponsorBlockSkipper(
                    scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
                    source = SkipSegmentSource { fetches++; listOf(SkipSegment(10.0, 20.0, "music_offtopic")) },
                    enabled = { true },
                    videoId = { video },
                    position = { pos },
                    duration = { 200.0 },
                    seek = { seeks += it },
                )
            skipper.tick()
            pos = 11.0
            skipper.tick()
            assertEquals(listOf(20.0), seeks)
            pos = 12.0 // pengguna mundur ke dalam segmen yang sama: tidak ditarik lagi
            skipper.tick()
            assertEquals(listOf(20.0), seeks)
            assertEquals(1, fetches)
            video = "vid2"
            skipper.tick()
            pos = 15.0
            skipper.tick()
            assertEquals(listOf(20.0, 20.0), seeks)
            assertEquals(2, fetches)
        }

    @Test
    fun disabledDoesNoNetworkAndNoSeek() =
        runTest {
            var fetches = 0
            val seeks = mutableListOf<Double>()
            val skipper =
                SponsorBlockSkipper(
                    scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
                    source = SkipSegmentSource { fetches++; listOf(SkipSegment(0.0, 20.0, "x")) },
                    enabled = { false },
                    videoId = { "vid" },
                    position = { 5.0 },
                    duration = { 100.0 },
                    seek = { seeks += it },
                )
            skipper.tick()
            skipper.tick()
            assertEquals(0, fetches)
            assertTrue(seeks.isEmpty())
        }
}
