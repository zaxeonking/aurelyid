package com.musicverse.shared.data.mapper

import com.musicverse.shared.data.dto.LocalAudioDto
import com.musicverse.shared.domain.download.DEFAULT_LOCAL_TITLE
import com.musicverse.shared.domain.download.LocalMediaState
import com.musicverse.shared.domain.download.LocalScanStatus
import com.musicverse.shared.domain.download.LocalTrack
import com.musicverse.shared.domain.download.sortLocalTracks
import com.musicverse.shared.domain.download.toTrack
import com.musicverse.shared.domain.download.totalBytes
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Ekspektasi dari `parseTrack` dan `toLocalPlaylistTrack` legacy (`native/localMusic.ts`) yang dijalankan di Node [V].
 * Bentuk bertipe-salah dari jembatan Capacitor tidak ada lagi karena DTO sudah bertipe (lihat `LocalAudioDto`).
 */
class LocalAudioMapperTest {
    private fun row(
        id: String = "1",
        title: String? = "T",
        durationMs: Long = 5000,
        size: Long = 0,
        addedAt: Long = 0,
        artist: String? = "",
        album: String? = "",
    ) = LocalAudioDto(id, title, artist, album, durationMs, size, addedAt)

    @Test
    fun fullRowMapsEveryField() {
        val t = row("123", "T", 215_500, 5_000_000, 1_700_000_000_000, "A", "Al").toLocalTrack()
        assertNotNull(t)
        assertEquals("123", t.id)
        assertEquals("T", t.title)
        assertEquals("A", t.artistText)
        assertEquals("Al", t.album)
        assertEquals(215, t.durationSeconds)
        assertEquals(5_000_000L, t.bytes)
        assertEquals(1_700_000_000_000L, t.addedAt)
    }

    @Test
    fun emptyTitleGetsDefaultButWhitespaceTitleIsKept() {
        assertEquals(DEFAULT_LOCAL_TITLE, row(title = "").toLocalTrack()?.title)
        assertEquals(DEFAULT_LOCAL_TITLE, row(title = null).toLocalTrack()?.title)
        assertEquals("  ", row(title = "  ", artist = " ").toLocalTrack()?.title)
        assertEquals(" ", row(title = "  ", artist = " ").toLocalTrack()?.artistText)
        assertEquals("", row(artist = null, album = null).toLocalTrack()?.artistText)
    }

    @Test
    fun idMustBeOneToEighteenAsciiDigits() {
        assertNotNull(row(id = "123456789012345678").toLocalTrack())
        assertNotNull(row(id = "007").toLocalTrack())
        val invalid = listOf("1234567890123456789", "", "12a", "-5", "12\n", " 1")
        for (id in invalid) assertNull(row(id = id).toLocalTrack(), id)
    }

    @Test
    fun nonPositiveDurationDropsRowButUnderOneSecondKeepsItWithNullSeconds() {
        assertNull(row(durationMs = 0).toLocalTrack())
        assertNull(row(durationMs = -5).toLocalTrack())
        assertNull(row(durationMs = 400).toLocalTrack()?.durationSeconds)
        assertNotNull(row(durationMs = 400).toLocalTrack())
        assertNull(row(durationMs = 999).toLocalTrack()?.durationSeconds)
        assertEquals(1, row(durationMs = 1000).toLocalTrack()?.durationSeconds)
        assertEquals(1, row(durationMs = 1999).toLocalTrack()?.durationSeconds)
    }

    @Test
    fun durationBeyondIntRangeBecomesNull() {
        assertEquals(Int.MAX_VALUE, row(durationMs = 2_147_483_647_000).toLocalTrack()?.durationSeconds)
        assertNull(row(durationMs = 2_147_483_648_000).toLocalTrack()?.durationSeconds)
    }

    @Test
    fun negativeSizeAndAddedAtBecomeZero() {
        val t = row(durationMs = 5000, size = -9, addedAt = -9).toLocalTrack()
        assertEquals(0L, t?.bytes)
        assertEquals(0L, t?.addedAt)
    }

    @Test
    fun mapLocalAudioDropsInvalidRowsKeepingOrder() {
        val tracks = mapLocalAudio(listOf(row(id = "2"), row(id = "x"), row(id = "1"), row(id = "3", durationMs = 0)))
        assertEquals(listOf("2", "1"), tracks.map { it.id })
    }

    @Test
    fun toTrackUsesLcKeyAndLocalUrl() {
        val track = row("123", "T", 215_500, artist = "A", album = "Al").toLocalTrack()!!.toTrack()
        assertEquals(TrackId("lc-123"), track.id)
        assertEquals("T", track.title)
        assertEquals("A", track.artistText)
        assertEquals("Al", track.album)
        assertEquals(215, track.durationSeconds)
        assertNull(track.coverUrl)
        assertEquals("local:123", track.externalUrl)
        assertNull(track.isrc)
        assertNull(row(durationMs = 400).toLocalTrack()!!.toTrack().durationSeconds)
    }

    private fun lt(
        title: String,
        artist: String,
        addedAt: Long,
    ) = LocalTrack(id = "$title-$artist-$addedAt", title, artist, "", 100, 10, addedAt)

    @Test
    fun sortUsesTitleThenArtistThenAddedAtWithInjectedComparator() {
        val ci = Comparator<String> { a, b -> a.lowercase().compareTo(b.lowercase()) }
        val sorted =
            sortLocalTracks(
                listOf(lt("b", "x", 1), lt("A", "z", 2), lt("a", "y", 3), lt("a", "y", 1), lt("B", "x", 0)),
                ci,
            )
        assertEquals(listOf("a-y-1", "a-y-3", "A-z-2", "B-x-0", "b-x-1"), sorted.map { it.id })
    }

    @Test
    fun sortIsStableWhenEverythingTies() {
        val same = Comparator<String> { _, _ -> 0 }
        val input = listOf(lt("a", "x", 5).copy(id = "first"), lt("b", "y", 5).copy(id = "second"))
        assertEquals(listOf("first", "second"), sortLocalTracks(input, same).map { it.id })
    }

    @Test
    fun initialStateAndTotals() {
        assertEquals(LocalScanStatus.Idle, LocalMediaState.Initial.status)
        assertTrue(LocalMediaState.Initial.tracks.isEmpty())
        assertEquals(0L, LocalMediaState.Initial.scannedAt)
        assertEquals(30L, listOf(lt("a", "x", 1), lt("b", "y", 2), lt("c", "z", 3)).totalBytes())
    }
}
