package com.musicverse.shared.history

import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals

class NewDiscoveriesTest {
    private val day = 86_400_000L
    private val now = 100 * day + 12 * 3_600_000L

    private fun track(id: String) = Track(TrackId(id), "Judul $id", "Artis", "", 200, null, null, null)

    private fun play(
        id: String,
        daysAgo: Int,
    ) = PlayLogEntry(track(id), now - daysAgo * day, false)

    @Test
    fun onlyTracksFirstHeardInsideWindowCount() {
        val log = listOf(play("baru", 2), play("lama", 1), play("lama", 40), play("baru2", 20))
        val got = recentDiscoveries(log, 10, now, { 0L }).map { it.track.id.value }
        assertEquals(listOf("baru"), got)
    }

    @Test
    fun orderedByPlayCountThenEarliestDiscovery() {
        val log = listOf(play("a", 5), play("b", 4), play("b", 3), play("c", 2), play("c", 1), play("d", 6))
        val got = recentDiscoveries(log, 30, now, { 0L }).map { it.track.id.value }
        assertEquals(listOf("b", "c", "d", "a"), got)
    }

    @Test
    fun undatedHistoryMakesTrackOld() {
        val log = listOf(play("x", 1), PlayLogEntry(track("x"), 0L, false))
        assertEquals(emptyList(), recentDiscoveries(log, 30, now, { 0L }))
    }

    @Test
    fun zeroDaysAndLimit() {
        val log = (1..5).map { play("t$it", 1) }
        assertEquals(emptyList(), recentDiscoveries(log, 0, now, { 0L }))
        assertEquals(2, recentDiscoveries(log, 30, now, { 0L }, limit = 2).size)
    }
}
