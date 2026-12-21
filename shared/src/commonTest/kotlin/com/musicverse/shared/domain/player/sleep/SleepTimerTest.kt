package com.musicverse.shared.domain.player.sleep

import com.musicverse.shared.core.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SleepTimerTest {
    @Test
    fun customMinutesAcceptOnlyWholeNumbersInRange() {
        assertEquals(SleepMinutesInput.Valid(20), parseSleepMinutes("20"))
        assertEquals(SleepMinutesInput.Valid(90), parseSleepMinutes(" 90 "))
        assertEquals(SleepMinutesInput.Valid(1), parseSleepMinutes("1"))
        assertEquals(SleepMinutesInput.Valid(720), parseSleepMinutes("720"))
        for (bad in listOf("", "  ", "0", "-5", "721", "1.5", "abc", "1e1")) {
            assertEquals(SleepMinutesInput.Invalid, parseSleepMinutes(bad), "'$bad'")
        }
    }

    @Test
    fun remainingSecondsRoundsUpAndNeverGoesNegative() {
        assertNull(sleepRemainingSeconds(null, 0))
        assertEquals(10, sleepRemainingSeconds(10_000, 0))
        assertEquals(10, sleepRemainingSeconds(10_000, 1))
        assertEquals(1, sleepRemainingSeconds(10_000, 9_001))
        assertEquals(0, sleepRemainingSeconds(10_000, 10_000))
        assertEquals(0, sleepRemainingSeconds(10_000, 99_000))
    }

    @Test
    fun labelPrefersRemainingThenTrackEndThenIdle() {
        assertEquals(SleepLabel.Remaining(5), sleepLabel(5_000, true, 0))
        assertEquals(SleepLabel.TrackEnd, sleepLabel(null, true, 0))
        assertEquals(SleepLabel.Idle, sleepLabel(null, false, 0))
    }

    private class Probe {
        val log = mutableListOf<String>()
        var fadeMs: Long? = null
        var stopAfter: Boolean? = null
        val events = mutableListOf<SleepTimerEvent>()
    }

    private fun TestScope.clock() =
        object : Clock {
            override fun nowMs(): Long = testScheduler.currentTime
        }

    private fun TestScope.controller(
        probe: Probe,
        remainingMs: Long? = null,
    ) = SleepTimerController(
            scope = backgroundScope,
            clock = clock(),
            pause = { probe.log += "pause" },
            startFade = {
                probe.fadeMs = it
                probe.log += "fade"
            },
            cancelFade = { probe.log += "cancelFade" },
            setStopAfterTrack = {
                probe.stopAfter = it
                probe.log += "stopAfter=$it"
            },
            onEvent = { probe.events += it },
            trackRemainingMs = { remainingMs },
        )

    private fun TestScope.at(ms: Long) {
        advanceTimeBy(ms - testScheduler.currentTime)
        runCurrent()
    }

    @Test
    fun trackEndModeReportsRemainingTrackTimeAsEstimate() =
        runTest {
            val probe = Probe()
            val timer = controller(probe, remainingMs = 95_000L)
            timer.startAtTrackEnd()
            assertEquals(listOf<SleepTimerEvent>(SleepTimerEvent.Started(null, 95_000L)), probe.events)
        }

    @Test
    fun trackEndReachedFiresOnceOnlyInTrackEndMode() =
        runTest {
            val probe = Probe()
            val timer = controller(probe)
            timer.trackEndReached() // tanpa mode akhir lagu: diabaikan
            assertTrue(probe.events.isEmpty())
            timer.startAtTrackEnd()
            timer.trackEndReached()
            timer.trackEndReached() // kedua kali diabaikan
            assertEquals(listOf(SleepTimerEvent.Started(null, null), SleepTimerEvent.Fired), probe.events)
        }

    @Test
    fun trackEndAbandonedCountsAsCancelledAndCannotFireAfterwards() =
        runTest {
            val probe = Probe()
            val timer = controller(probe)
            timer.startAtTrackEnd()
            timer.trackEndAbandoned()
            timer.trackEndReached()
            assertEquals(listOf(SleepTimerEvent.Started(null, null), SleepTimerEvent.Cancelled), probe.events)
        }

    @Test
    fun switchingToMinutesDisarmsTrackEndMode() =
        runTest {
            val probe = Probe()
            val timer = controller(probe)
            timer.startAtTrackEnd()
            timer.startMinutes(10)
            timer.trackEndReached()
            assertTrue(SleepTimerEvent.Fired !in probe.events)
        }

    @Test
    fun oneMinuteFadesForLastHalfThenPausesOnce() =
        runTest {
            val probe = Probe()
            val timer = controller(probe)
            timer.startMinutes(1)
            runCurrent()
            assertEquals(60_000L, timer.endsAtMs.value)
            assertEquals(false, probe.stopAfter)

            at(29_999)
            assertNull(probe.fadeMs)
            at(30_000)
            assertEquals(30_000L, probe.fadeMs)
            at(59_999)
            assertEquals(0, probe.log.count { it == "pause" })
            at(60_000)
            assertEquals(1, probe.log.count { it == "pause" })
            assertNull(timer.endsAtMs.value)
            // jeda lebih dulu, baru volume dikembalikan
            val pauseAt = probe.log.indexOf("pause")
            assertEquals("cancelFade", probe.log[pauseAt + 1])
        }

    @Test
    fun cancelBeforeFireNeverPausesAndRestoresVolume() =
        runTest {
            val probe = Probe()
            val timer = controller(probe)
            timer.startMinutes(1)
            at(40_000)
            timer.cancel()
            at(120_000)
            assertEquals(0, probe.log.count { it == "pause" })
            assertNull(timer.endsAtMs.value)
            assertEquals(false, probe.stopAfter)
            assertTrue("cancelFade" in probe.log)
        }

    @Test
    fun startingAnotherTimerReplacesTheFirst() =
        runTest {
            val probe = Probe()
            val timer = controller(probe)
            timer.startMinutes(1)
            at(10_000)
            timer.startMinutes(2)
            runCurrent()
            assertEquals(130_000L, timer.endsAtMs.value)
            at(61_000)
            assertEquals(0, probe.log.count { it == "pause" })
            at(130_000)
            assertEquals(1, probe.log.count { it == "pause" })
        }

    @Test
    fun trackEndModeClearsMinuteTimerAndArmsMachineFlag() =
        runTest {
            val probe = Probe()
            val timer = controller(probe)
            timer.startMinutes(1)
            at(5_000)
            timer.startAtTrackEnd()
            at(120_000)
            assertNull(timer.endsAtMs.value)
            assertEquals(true, probe.stopAfter)
            assertEquals(0, probe.log.count { it == "pause" })
        }

    @Test
    fun minuteTimerTurnsTrackEndModeOff() =
        runTest {
            val probe = Probe()
            val timer = controller(probe)
            timer.startAtTrackEnd()
            timer.startMinutes(15)
            runCurrent()
            assertEquals(false, probe.stopAfter)
            assertEquals(900_000L, timer.endsAtMs.value)
        }

    @Test
    fun extendDuringFadeCancelsFadeAndPushesEndLater() =
        runTest {
            val probe = Probe()
            val timer = controller(probe)
            timer.startMinutes(1)
            at(45_000)
            assertEquals(15_000L, probe.fadeMs?.let { 60_000L - 45_000L })
            assertTrue(timer.extend(15))
            assertEquals(60_000L + 15 * 60_000L, timer.endsAtMs.value)
            at(60_000)
            assertEquals(0, probe.log.count { it == "pause" })
            at(60_000L + 15 * 60_000L)
            assertEquals(1, probe.log.count { it == "pause" })
        }

    @Test
    fun extendWithoutMinuteTimerDoesNothing() =
        runTest {
            val probe = Probe()
            val timer = controller(probe)
            assertEquals(false, timer.extend(15))
            timer.startAtTrackEnd()
            assertEquals(false, timer.extend(15))
            assertNull(timer.endsAtMs.value)
        }

    @Test
    fun extendIsCappedAtTwelveHoursFromNow() =
        runTest {
            val probe = Probe()
            val timer = controller(probe)
            timer.startMinutes(SLEEP_CUSTOM_MAX)
            assertTrue(timer.extend(15))
            assertEquals(SLEEP_CUSTOM_MAX * 60_000L, timer.endsAtMs.value)
        }
}
