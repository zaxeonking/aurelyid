package com.musicverse.shared.library

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.source.ResolveOutcome
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class FakeClock(
    var now: Long = 0,
) : Clock {
    override fun nowMs(): Long = now
}

class AvailabilityTest {
    @Test
    fun cacheEntryExpiresAfterTwelveHours() =
        runTest {
            val clock = FakeClock()
            val cache = AvailabilityCache(clock)
            cache.remember("a")
            clock.now = AVAILABILITY_TTL_MS - 1
            assertTrue(cache.hasFresh("a"))
            clock.now = AVAILABILITY_TTL_MS
            assertFalse(cache.hasFresh("a"))
            assertEquals(0, cache.size())
        }

    @Test
    fun cacheDropsTheOldestBeyondTheLimit() =
        runTest {
            val cache = AvailabilityCache(FakeClock(), maxEntries = 3)
            for (k in listOf("a", "b", "c")) cache.remember(k)
            cache.remember("a") // a menjadi yang terbaru
            cache.remember("d") // b dibuang
            assertFalse(cache.hasFresh("b"))
            assertTrue(cache.hasFresh("a"))
            assertTrue(cache.hasFresh("c"))
            assertTrue(cache.hasFresh("d"))
            assertEquals(3, cache.size())
        }

    @Test
    fun resolveOutcomesMapToProbeResults() {
        assertEquals(ProbeResult.Available, ResolveOutcome.Ok.toProbeResult())
        assertEquals(ProbeResult.Unavailable, ResolveOutcome.NoMatch.toProbeResult())
        assertEquals(ProbeResult.Unavailable, ResolveOutcome.Rejected.toProbeResult())
        assertEquals(ProbeResult.Unavailable, ResolveOutcome.Timeout.toProbeResult())
        assertEquals(ProbeResult.Unavailable, ResolveOutcome.Failed.toProbeResult())
    }

    @Test
    fun neverMoreThanTwoProbesAtOnceAndEveryTrackGetsAFinalState() =
        runTest {
            var running = 0
            var peak = 0
            val checker =
                AvailabilityChecker(
                    probe =
                        AvailabilityProbe { track ->
                            running++
                            peak = maxOf(peak, running)
                            delay(100)
                            running--
                            if (track.title.endsWith("3")) ProbeResult.Unavailable else ProbeResult.Available
                        },
                    cache = AvailabilityCache(FakeClock()),
                )
            val states = HashMap<String, Availability>()
            checker.check((1..6).map { libTrack(it) }) { id, state -> states[id] = state }
            assertEquals(2, peak)
            assertEquals(Availability.Unavailable, states["t3"])
            assertEquals(5, states.values.count { it == Availability.Available })
        }

    @Test
    fun theGapIsAppliedAfterEachRealProbe() =
        runTest {
            val checker =
                AvailabilityChecker(
                    probe = AvailabilityProbe { ProbeResult.Available },
                    cache = AvailabilityCache(FakeClock()),
                    concurrency = 1,
                    gapMs = 250,
                )
            checker.check((1..3).map { libTrack(it) }) { _, _ -> }
            // tiga lagu, satu pekerja: jeda 250 ms setelah masing-masing
            assertEquals(750, currentTime)
        }

    @Test
    fun sameSongIsProbedOnceAndAllCopiesGetTheResult() =
        runTest {
            var calls = 0
            val checker =
                AvailabilityChecker(
                    probe =
                        AvailabilityProbe {
                            calls++
                            ProbeResult.Unavailable
                        },
                    cache = AvailabilityCache(FakeClock()),
                )
            val a = libTrack(1)
            val copy = a.copy(id = com.musicverse.shared.domain.track.TrackId("copy"))
            val states = HashMap<String, Availability>()
            checker.check(listOf(a, copy)) { id, state -> states[id] = state }
            assertEquals(1, calls)
            assertEquals(Availability.Unavailable, states["t1"])
            assertEquals(Availability.Unavailable, states["copy"])
        }

    @Test
    fun availableIsCachedButUnavailableAndUnknownAreNot() =
        runTest {
            var calls = 0
            val results = ArrayDeque(listOf(ProbeResult.Available, ProbeResult.Unavailable, ProbeResult.Unknown))
            val checker =
                AvailabilityChecker(
                    probe =
                        AvailabilityProbe {
                            calls++
                            results.removeFirst()
                        },
                    cache = AvailabilityCache(FakeClock()),
                )
            val tracks = listOf(libTrack(1), libTrack(2), libTrack(3))
            checker.check(tracks) { _, _ -> }
            assertEquals(3, calls)
            val second = HashMap<String, Availability>()
            results.addAll(listOf(ProbeResult.Available, ProbeResult.Available))
            checker.check(tracks) { id, state -> second[id] = state }
            assertEquals(5, calls) // lagu 1 dari cache; 2 dan 3 diperiksa ulang
            assertEquals(Availability.Available, second["t1"])
            assertEquals(Availability.Available, second["t2"])
        }

    @Test
    fun aThrowingProbeIsUnknown() =
        runTest {
            val states = HashMap<String, Availability>()
            val boom = AvailabilityChecker(AvailabilityProbe { error("jaringan") }, AvailabilityCache(FakeClock()))
            boom.check(listOf(libTrack(1))) { id, state -> states[id] = state }
            assertEquals(Availability.Unknown, states["t1"])

            val stray = AvailabilityChecker(AvailabilityProbe { throw CancellationException("batas waktu") }, AvailabilityCache(FakeClock()))
            stray.check(listOf(libTrack(2))) { id, state -> states[id] = state }
            assertEquals(Availability.Unknown, states["t2"])
        }

    @Test
    fun cancellingTheCallerStopsTheWork() =
        runTest {
            var started = 0
            val checker =
                AvailabilityChecker(
                    probe =
                        AvailabilityProbe {
                            started++
                            delay(1000)
                            ProbeResult.Available
                        },
                    cache = AvailabilityCache(FakeClock()),
                )
            val job = launch { checker.check((1..5).map { libTrack(it) }) { _, _ -> } }
            runCurrent()
            job.cancelAndJoin()
            assertTrue(job.isCancelled)
            assertEquals(2, started)
        }

    @Test
    fun markAvailableLetsTheNextCheckSkipTheProbe() =
        runTest {
            var calls = 0
            val checker =
                AvailabilityChecker(
                    probe =
                        AvailabilityProbe {
                            calls++
                            ProbeResult.Unavailable
                        },
                    cache = AvailabilityCache(FakeClock()),
                )
            val t = libTrack(1)
            checker.markAvailable(t)
            val states = HashMap<String, Availability>()
            checker.check(listOf(t)) { id, state -> states[id] = state }
            assertEquals(0, calls)
            assertEquals(Availability.Available, states["t1"])
            checker.forget(t)
            checker.check(listOf(t)) { id, state -> states[id] = state }
            assertEquals(1, calls)
        }

    @Test
    fun summaryCountsEachState() {
        val tracks: List<Track> = (1..5).map { libTrack(it) }
        val states =
            mapOf(
                "t1" to Availability.Available,
                "t2" to Availability.Unavailable,
                "t3" to Availability.Checking,
                "t4" to Availability.Unknown,
            )
        val s = summarizeAvailability(tracks, states)
        assertEquals(AvailabilitySummary(5, 1, 1, 1, 2), s)
        assertEquals(2, s.done)
        assertFalse(s.finished)
        assertTrue(s.needsAttention)
        assertEquals(listOf("t2"), unavailableTracks(tracks, states).map { it.id.value })
        val clean = summarizeAvailability(tracks.take(1), mapOf("t1" to Availability.Available))
        assertFalse(clean.needsAttention)
    }

    @Test
    fun lockOnlyWhileCheckingAndUnresolved() {
        assertTrue(isTrackLocked(true, null))
        assertTrue(isTrackLocked(true, Availability.Unknown))
        assertTrue(isTrackLocked(true, Availability.Checking))
        assertFalse(isTrackLocked(true, Availability.Available))
        assertTrue(isTrackLocked(true, Availability.Unavailable))
        assertFalse(isTrackLocked(false, Availability.Unavailable))
        assertFalse(isTrackLocked(false, Availability.Unknown))
        assertFalse(isTrackLocked(false, null))
    }
}
