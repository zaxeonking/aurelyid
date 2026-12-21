package com.musicverse.shared.history

import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecapViewTest {
    private val day = 86_400_000L
    private val hour = 3_600_000L

    // Hari ke-100 sejak 1970, pukul 12.00 UTC; zona waktu UTC.
    private val today = 100L
    private val now = today * day + 12 * hour
    private val utc: (Long) -> Long = { 0L }

    private fun track(
        id: String,
        artist: String = "Tulus",
        seconds: Int? = 200,
    ) = Track(TrackId(id), "Judul $id", artist, "", seconds, null, null, null)

    private fun at(
        daysAgo: Long,
        hourOfDay: Int = 12,
    ) = (today - daysAgo) * day + hourOfDay * hour

    private fun entry(
        id: String,
        daysAgo: Long,
        hourOfDay: Int = 12,
        artist: String = "Tulus",
        seconds: Int? = 200,
    ) = PlayLogEntry(track(id, artist, seconds), at(daysAgo, hourOfDay), false)

    @Test
    fun weekdayOfEpochIsThursday() {
        assertEquals(3, recapWeekdayOf(0)) // Senin = 0, Kamis = 3
        assertEquals(0, recapWeekdayOf(4)) // 5 Jan 1970 = Senin
        assertEquals(6, recapWeekdayOf(3)) // 4 Jan 1970 = Minggu
    }

    @Test
    fun windowCountsOnlyDaysInsideRangeAndComparesWithPrevious() {
        val log =
            listOf(
                entry("a", 0),
                entry("b", 3),
                entry("c", 6), // masih di 7 hari terakhir
                entry("d", 7), // periode sebelumnya
                entry("e", 13), // periode sebelumnya
                entry("f", 14), // di luar kedua rentang
            )
        val r = computeRecap(log, RecapPeriod.Week, now, utc)
        assertEquals(3, r.plays)
        assertEquals(2, r.previousPlays)
        assertEquals(3, r.uniqueTracks)
        assertEquals(3, r.activeDays)
        assertEquals(7, r.spanDays)
    }

    @Test
    fun allPeriodHasNoPreviousAndKeepsUndatedEntries() {
        val log = listOf(entry("a", 1), PlayLogEntry(track("old"), 0L, false))
        val r = computeRecap(log, RecapPeriod.All, now, utc)
        assertNull(r.previousPlays)
        assertEquals(2, r.plays)
        assertEquals(1, r.activeDays)
        assertEquals(2, r.newTracks) // semua lagu dihitung baru di "Semua"
    }

    @Test
    fun windowedPeriodIgnoresUndatedEntries() {
        val log = listOf(entry("a", 1), PlayLogEntry(track("old"), 0L, false))
        assertEquals(1, computeRecap(log, RecapPeriod.Month, now, utc).plays)
    }

    @Test
    fun listeningTimeUsesDurationWithFallback() {
        val log = listOf(entry("a", 0, seconds = 100), entry("b", 0, seconds = null))
        val r = computeRecap(log, RecapPeriod.Week, now, utc)
        assertEquals((100 + 210) * 1000L, r.listeningMs)
    }

    @Test
    fun hourlyAndWeeklyBucketsAndPeaks() {
        val log = listOf(entry("a", 0, 21), entry("b", 0, 21), entry("c", 1, 8))
        val r = computeRecap(log, RecapPeriod.Week, now, utc)
        assertEquals(2, r.hourly[21])
        assertEquals(1, r.hourly[8])
        assertEquals(21, r.peakHour)
        assertEquals(3, r.weekly.sum())
        assertEquals(recapWeekdayOf(today), r.peakWeekday)
    }

    @Test
    fun timezoneOffsetShiftsHourAndDay() {
        // 23.30 UTC dengan zona +2 jam = 01.30 hari berikutnya.
        val t = today * day + 23 * hour + 30 * 60_000L
        val log = listOf(PlayLogEntry(track("a"), t, false))
        val r = computeRecap(log, RecapPeriod.All, now + 2 * hour, { 2 * hour })
        assertEquals(1, r.hourly[1])
        assertEquals(today + 1, r.busiestDay?.dayIndex)
    }

    @Test
    fun streaksCurrentAndLongest() {
        // Kemarin, 2 hari lalu, 3 hari lalu (tanpa hari ini) -> streak berjalan 3; lalu celah; lalu 5 & 6 hari lalu? beda.
        val log =
            listOf(entry("a", 1), entry("b", 2), entry("c", 3), entry("d", 10), entry("e", 11), entry("f", 12), entry("g", 13), entry("h", 14))
        val r = computeRecap(log, RecapPeriod.Year, now, utc)
        assertEquals(3, r.currentStreak)
        assertEquals(5, r.longestStreak)
    }

    @Test
    fun streakIsZeroWhenNothingYesterdayOrToday() {
        val log = listOf(entry("a", 2))
        assertEquals(0, computeRecap(log, RecapPeriod.Week, now, utc).currentStreak)
    }

    @Test
    fun discoveriesAreTracksFirstHeardInsideWindow() {
        val log =
            listOf(
                entry("new", 1),
                entry("new", 2),
                entry("old", 1), // juga diputar 20 hari lalu -> bukan penemuan baru
                entry("old", 20),
            )
        val r = computeRecap(log, RecapPeriod.Week, now, utc)
        assertEquals(1, r.newTracks)
        assertEquals(listOf("new" to 2), r.discoveries.map { it.track.id.value to it.count })
    }

    @Test
    fun replayNeedsAtLeastThreePlaysInOneDay() {
        val two = listOf(entry("a", 0), entry("a", 0), entry("a", 1))
        assertNull(computeRecap(two, RecapPeriod.Week, now, utc).replay)
        val four = listOf(entry("a", 0), entry("a", 0), entry("a", 0), entry("a", 0), entry("b", 0))
        val r = computeRecap(four, RecapPeriod.Week, now, utc).replay
        assertEquals("a", r?.track?.id?.value)
        assertEquals(4, r?.count)
    }

    @Test
    fun heatmapHasTwelveWeeksStartingOnMondayAndFutureDaysMarked() {
        val r = computeRecap(listOf(entry("a", 0)), RecapPeriod.Week, now, utc)
        assertEquals(RECAP_HEATMAP_WEEKS * 7, r.heatmap.size)
        assertEquals(0, recapWeekdayOf(r.heatmap.first().dayIndex))
        val todayCell = r.heatmap.first { it.dayIndex == today }
        assertEquals(1, todayCell.plays)
        assertTrue(r.heatmap.filter { it.dayIndex > today }.all { it.plays == -1 })
    }

    @Test
    fun personaRules() {
        val night = List(24) { if (it == 23) 24 else 0 }
        assertEquals(RecapPersona.Newcomer, classifyPersona(5, 5, 0.9f, List(24) { 0 }))
        assertEquals(RecapPersona.Loyalist, classifyPersona(20, 10, 0.5f, night))
        assertEquals(RecapPersona.NightOwl, classifyPersona(24, 20, 0.1f, night))
        assertEquals(RecapPersona.EarlyBird, classifyPersona(24, 20, 0.1f, List(24) { if (it == 8) 24 else 0 }))
        assertEquals(RecapPersona.Repeater, classifyPersona(30, 6, 0.1f, List(24) { 1 }))
        assertEquals(RecapPersona.Explorer, classifyPersona(20, 19, 0.1f, List(24) { 1 }))
        assertEquals(RecapPersona.Balanced, classifyPersona(20, 12, 0.1f, List(24) { 1 }))
    }

    @Test
    fun emptyLogGivesZeroedStats() {
        val r = computeRecap(emptyList(), RecapPeriod.Month, now, utc)
        assertEquals(0, r.plays)
        assertNull(r.peakHour)
        assertNull(r.busiestDay)
        assertEquals(RecapPersona.Newcomer, r.persona)
    }
}
