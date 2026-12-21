package com.musicverse.shared.domain.player.sleep

import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SleepLogTest {
    private val day = 86_400_000L
    private val hour = 3_600_000L
    private val minute = 60_000L

    private fun track(id: String) = Track(TrackId(id), "Judul $id", "Artis", "", 200, null, null, null)

    @Test
    fun startFireProducesFinishedRecordWithTrack() =
        runTest {
            val log = SleepLog(InMemoryKeyValueStore())
            log.started(30, track("a"), 1000L)
            log.fired(track("b"), 2000L)
            val r = log.records().single()
            assertEquals(2000L, r.endedAtMs)
            assertEquals("b", r.track?.id?.value)
            assertEquals(2000L, r.sleepAtMs)
        }

    @Test
    fun cancelDropsUnfinishedButKeepsFinished() =
        runTest {
            val log = SleepLog(InMemoryKeyValueStore())
            log.started(30, null, 1000L)
            log.cancelled()
            assertEquals(0, log.records().size)
            log.started(30, null, 1000L)
            log.fired(null, 2000L)
            log.cancelled()
            assertEquals(1, log.records().size)
        }

    @Test
    fun restartReplacesUnfinishedAndExtendAddsMinutes() =
        runTest {
            val log = SleepLog(InMemoryKeyValueStore())
            log.started(15, null, 1000L)
            log.started(45, null, 5000L)
            log.extended(15)
            val r = log.records().single()
            assertEquals(60, r.minutes)
            assertEquals(5000L + 60 * minute, r.sleepAtMs)
        }

    @Test
    fun trackEndModeHasNullMinutes() =
        runTest {
            val log = SleepLog(InMemoryKeyValueStore())
            log.started(null, track("a"), 1000L)
            log.extended(15)
            assertNull(log.records().single().minutes)
        }

    @Test
    fun trackEndModeUsesExpectedEndUntilFiredIsRecorded() =
        runTest {
            val store = InMemoryKeyValueStore()
            val log = SleepLog(store)
            log.started(null, track("a"), 10 * hour, expectedEndMs = 10 * hour + 3 * minute)
            // Dibaca ulang dari penyimpanan: perkiraan ikut tersimpan.
            val pending = SleepLog(store).records().single()
            assertEquals(10 * hour + 3 * minute, pending.expectedEndMs)
            assertEquals(10 * hour + 3 * minute, pending.sleepAtMs)
            log.fired(track("a"), 10 * hour + 4 * minute)
            val done = log.records().single()
            assertEquals(10 * hour + 4 * minute, done.sleepAtMs)
        }

    @Test
    fun trackEndModeWithoutEstimateFallsBackToStartTime() =
        runTest {
            val log = SleepLog(InMemoryKeyValueStore())
            log.started(null, null, 5 * hour)
            assertEquals(5 * hour, log.records().single().sleepAtMs)
        }

    @Test
    fun capsAtMaxRecords() =
        runTest {
            val log = SleepLog(InMemoryKeyValueStore())
            repeat(SLEEP_LOG_MAX + 5) {
                log.started(15, null, it * 1000L)
                log.fired(null, it * 1000L + 1)
            }
            assertEquals(SLEEP_LOG_MAX, log.records().size)
        }

    private fun night(
        daysAgo: Int,
        atHour: Int,
        atMin: Int,
        now: Long,
        track: Track?,
    ): SleepRecord {
        val t = (now / day - daysAgo) * day + atHour * hour + atMin * minute
        return SleepRecord(t - 30 * minute, 30, t, track)
    }

    @Test
    fun statsNeedAtLeastThreeNights() {
        val now = 100 * day + 12 * hour
        val two = listOf(night(1, 23, 0, now, null), night(2, 23, 0, now, null))
        assertNull(computeSleepStats(two, now) { 0L })
    }

    @Test
    fun typicalTimeIsMedianAndPastMidnightBelongsToSameNight() {
        val now = 100 * day + 12 * hour
        val a = track("a")
        val records =
            listOf(
                night(1, 23, 30, now, a),
                night(2, 23, 50, now, a),
                night(3, 0, 20, now, track("b")), // 00.20 = malam sebelumnya
                night(5, 23, 40, now, a),
            )
        val stats = assertNotNull(computeSleepStats(records, now) { 0L })
        assertEquals(4, stats.nights)
        assertEquals(23 * 60 + 40, stats.typicalMinute)
        assertEquals("a", stats.companions.first().track.id.value)
        assertEquals(3, stats.companions.first().count)
        assertEquals(30, stats.avgTimerMinutes)
    }

    @Test
    fun daytimeNapsAndOldRecordsIgnored() {
        val now = 100 * day + 12 * hour
        val records =
            listOf(
                night(1, 14, 0, now, null),
                night(2, 23, 0, now, null),
                night(3, 23, 10, now, null),
                night(4, 23, 20, now, null),
                night(90, 23, 0, now, null),
            )
        val stats = assertNotNull(computeSleepStats(records, now) { 0L })
        assertEquals(3, stats.nights)
    }

    @Test
    fun timezoneOffsetShiftsLocalClock() {
        val now = 100 * day + 12 * hour
        val records = (1..3).map { night(it, 16, 0, now, null) } // 16.00 UTC = 23.00 di UTC+7
        val stats = assertNotNull(computeSleepStats(records, now) { 7 * hour })
        assertEquals(23 * 60, stats.typicalMinute)
        assertEquals("23.00", formatClockMinute(stats.typicalMinute))
    }
}
