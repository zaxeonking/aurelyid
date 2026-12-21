package com.musicverse.shared.domain.player.lifecycle

import com.musicverse.shared.domain.player.SystemEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AppForegroundTrackerTest {
    @Test
    fun startsInForegroundWithoutEvents() =
        runTest {
            val events = mutableListOf<SystemEvent>()
            val tracker = AppForegroundTracker(backgroundScope, { events += it })
            tracker.activityStarted()
            runCurrent()
            assertTrue(events.isEmpty())
            assertTrue(tracker.isForeground)
        }

    @Test
    fun backgroundIsReportedOnlyAfterTheDebounce() =
        runTest {
            val events = mutableListOf<SystemEvent>()
            val tracker = AppForegroundTracker(backgroundScope, { events += it }, debounceMs = 700)
            tracker.activityStarted()
            tracker.activityStopped()
            advanceTimeBy(699)
            runCurrent()
            assertTrue(events.isEmpty())
            advanceTimeBy(1)
            runCurrent()
            assertEquals(listOf<SystemEvent>(SystemEvent.AppBackgrounded), events)
            assertFalse(tracker.isForeground)
        }

    @Test
    fun screenRotationIsNotBackground() =
        runTest {
            val events = mutableListOf<SystemEvent>()
            val tracker = AppForegroundTracker(backgroundScope, { events += it }, debounceMs = 700)
            tracker.activityStarted()
            tracker.activityStopped()
            advanceTimeBy(100)
            tracker.activityStarted() // Activity baru setelah rotasi
            advanceTimeBy(5_000)
            runCurrent()
            assertTrue(events.isEmpty())
            assertTrue(tracker.isForeground)
        }

    @Test
    fun comingBackAfterBackgroundReportsForegroundOnce() =
        runTest {
            val events = mutableListOf<SystemEvent>()
            val tracker = AppForegroundTracker(backgroundScope, { events += it }, debounceMs = 700)
            tracker.activityStarted()
            tracker.activityStopped()
            advanceTimeBy(700)
            runCurrent()
            tracker.activityStarted()
            tracker.activityStarted() // dua Activity: tetap satu laporan
            runCurrent()
            assertEquals(listOf(SystemEvent.AppBackgrounded, SystemEvent.AppForegrounded), events)
            assertTrue(tracker.isForeground)
        }

    @Test
    fun twoActivitiesNeedBothStoppedToBackground() =
        runTest {
            val events = mutableListOf<SystemEvent>()
            val tracker = AppForegroundTracker(backgroundScope, { events += it }, debounceMs = 700)
            tracker.activityStarted()
            tracker.activityStarted()
            tracker.activityStopped()
            advanceTimeBy(5_000)
            runCurrent()
            assertTrue(events.isEmpty())
            tracker.activityStopped()
            advanceTimeBy(700)
            runCurrent()
            assertEquals(listOf<SystemEvent>(SystemEvent.AppBackgrounded), events)
        }

    @Test
    fun debounceDefaultIsSevenHundredMs() {
        assertEquals(700L, BACKGROUND_DEBOUNCE_MS)
    }
}
