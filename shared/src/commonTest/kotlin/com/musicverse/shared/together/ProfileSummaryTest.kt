package com.musicverse.shared.together

import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileSummaryTest {
    private val day = 86_400_000L
    private val now = 100L * day + 12 * 3_600_000L
    private val utc: (Long) -> Long = { 0L }

    private fun entry(
        id: String,
        artist: String,
        daysAgo: Long,
        cover: String?,
    ) = PlayLogEntry(Track(TrackId(id), "Judul $id", artist, "", 180, cover, null, null), now - daysAgo * day, false)

    @Test
    fun summaryUsesLast30DaysAndCoverForArtist() {
        val log =
            listOf(
                entry("a", "Tulus", 0, "https://c/a.jpg"),
                entry("a", "Tulus", 1, "https://c/a.jpg"),
                entry("b", "NIKI, Tulus", 2, null),
                entry("old", "Lama", 90, "https://c/old.jpg"),
            )
        val s = buildProfileSummary(log, "Reza.Pahlevi", now, librarySongs = 12, libraryPlaylists = 3, libraryLikes = 7, offsetMs = utc)
        assertEquals("reza.pahlevi", s.handle)
        assertEquals(12, s.libSongs)
        assertEquals(3, s.libLists)
        assertEquals(7, s.libLikes)
        assertEquals(4, s.totalPlays) // seluruh riwayat, termasuk yang 90 hari lalu
        assertEquals("Tulus", s.topArtist)
        assertEquals(24, s.hourly.size)
        assertEquals(7, s.weekly.size)
        assertEquals(3, s.weekly.sum())
        assertEquals(2, s.uniqueTracks)
        assertEquals(2, s.songs.first().count)
        assertTrue(s.persona != null)
        assertEquals(3, s.plays) // yang 90 hari lalu tidak ikut
        assertEquals(9, s.minutes) // 3 x 180 dtk
        assertEquals("Judul a", s.songs.first().title)
        assertEquals("https://c/a.jpg", s.artists.first { it.name == "Tulus" }.img)
        assertNull(s.artists.firstOrNull { it.name == "NIKI" }?.img)
    }
}
