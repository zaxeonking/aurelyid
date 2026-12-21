package com.musicverse.shared.history

import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HistoryViewTest {
    private val day = 86_400_000L

    private fun track(
        id: String,
        artist: String = "Tulus",
    ) = Track(TrackId(id), "Judul $id", artist, "", 200, null, null, null)

    private fun entry(
        id: String,
        at: Long,
        artist: String = "Tulus",
    ) = PlayLogEntry(track(id, artist), at, false)

    @Test
    fun statsCountPlaysAndUniqueSongs() {
        val log = listOf(entry("a", 5), entry("b", 4), entry("a", 3), entry("a", 2), entry("b", 1))
        val s = computeHistoryStats(log)
        assertEquals(5, s.total)
        assertEquals(2, s.unique)
        assertEquals(listOf("a" to 3, "b" to 2), s.topTracks.map { it.track.id.value to it.count })
    }

    @Test
    fun statsTieKeepsFirstSeenOrderAndLimit() {
        val log = (1..8).map { entry("t$it", it.toLong()) }
        val s = computeHistoryStats(log, top = 3)
        assertEquals(listOf("t1", "t2", "t3"), s.topTracks.map { it.track.id.value })
    }

    @Test
    fun statsSplitArtistsByComma() {
        val log = listOf(entry("a", 2, "Tulus, Raisa"), entry("b", 1, "Raisa"))
        val s = computeHistoryStats(log)
        assertEquals(listOf("Raisa" to 2, "Tulus" to 1), s.topArtists.map { it.name to it.count })
    }

    @Test
    fun emptyLogGivesEmptyStats() {
        val s = computeHistoryStats(emptyList())
        assertEquals(0, s.total)
        assertEquals(0, s.unique)
        assertEquals(emptyList(), s.topTracks)
    }

    @Test
    fun groupsByLocalDayNewestFirst() {
        val now = 10 * day + 12 * 3_600_000L
        val log = listOf(entry("a", now - 1000), entry("b", now - 2000), entry("c", now - day), entry("d", now - 5 * day))
        val g = groupHistoryByDay(log, now) { 0L }
        assertEquals(listOf(0, 1, 5), g.map { it.daysAgo })
        assertEquals(listOf(2, 1, 1), g.map { it.entries.size })
    }

    @Test
    fun timezoneOffsetMovesDayBoundary() {
        // 23:30 UTC = 06:30 hari berikutnya di UTC+7: sudah "hari ini" bagi pengguna yang `now`-nya 08:00 lokal.
        val now = 10 * day + 1 * 3_600_000L // 01:00 UTC = 08:00 WIB
        val at = 9 * day + 23 * 3_600_000L + 30 * 60_000L // 06:30 WIB hari ke-10
        val g = groupHistoryByDay(listOf(entry("a", at)), now) { 7 * 3_600_000L }
        assertEquals(0, g.single().daysAgo)
    }

    @Test
    fun undatedEntriesGoLastWithNullDaysAgo() {
        val now = 10 * day
        val g = groupHistoryByDay(listOf(entry("old", 0L), entry("a", now - 10)), now) { 0L }
        assertEquals(listOf(0, null), g.map { it.daysAgo })
        assertNull(g.last().daysAgo)
    }

    @Test
    fun futureEntriesClampToToday() {
        val now = 10 * day
        val g = groupHistoryByDay(listOf(entry("a", now + 3 * day)), now) { 0L }
        assertEquals(0, g.single().daysAgo)
    }
}
