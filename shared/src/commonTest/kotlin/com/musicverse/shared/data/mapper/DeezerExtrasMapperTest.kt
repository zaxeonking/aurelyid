package com.musicverse.shared.data.mapper

import com.musicverse.shared.data.dto.DeezerPlaylistDetailDto
import com.musicverse.shared.data.dto.DeezerPlaylistDto
import com.musicverse.shared.data.dto.DeezerReleaseDto
import com.musicverse.shared.data.dto.DeezerTrackDetailDto
import com.musicverse.shared.data.dto.DeezerTrackDto
import com.musicverse.shared.data.dto.DeezerTrackRefDto
import com.musicverse.shared.domain.catalog.NewAlbumHit
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DeezerExtrasMapperTest {
    private fun playlist(
        id: String? = "1",
        title: String? = "T",
        description: String? = null,
        count: Double? = null,
        big: String? = null,
        xl: String? = null,
        medium: String? = null,
        user: String? = null,
        creator: String? = null,
    ) = DeezerPlaylistDto(id, title, description, count, big, xl, medium, user, creator)

    private fun track(
        id: String? = "7",
        title: String? = "Lagu",
    ) = DeezerTrackDto(id, title, 185.0, "https://www.deezer.com/track/7", "Art", "Alb", "https://img.test/c.jpg")

    @Test
    fun playlistCoverOrderIsBigMediumXlForCardsAndXlBigMediumForBanner() {
        val all = assertNotNull(mapPlaylistHit(playlist(big = "b", medium = "m", xl = "x")))
        assertEquals("b", all.coverUrl)
        assertEquals("x", all.coverXlUrl)
        val noBig = assertNotNull(mapPlaylistHit(playlist(medium = "m", xl = "x")))
        assertEquals("m", noBig.coverUrl)
        val onlyXl = assertNotNull(mapPlaylistHit(playlist(xl = "x")))
        assertEquals("x", onlyXl.coverUrl)
        val emptyBig = assertNotNull(mapPlaylistHit(playlist(big = "", medium = "m")))
        assertEquals("m", emptyBig.coverUrl)
        assertEquals("m", emptyBig.coverXlUrl)
        val none = assertNotNull(mapPlaylistHit(playlist()))
        assertNull(none.coverUrl)
        assertNull(none.coverXlUrl)
    }

    @Test
    fun playlistCreatedByPrefersUserThenCreatorAndEmptyBecomesNull() {
        assertEquals("U", mapPlaylistHit(playlist(user = "U", creator = "C"))?.createdBy)
        assertEquals("C", mapPlaylistHit(playlist(user = "", creator = "C"))?.createdBy)
        assertNull(mapPlaylistHit(playlist(user = "", creator = ""))?.createdBy)
    }

    @Test
    fun playlistDescriptionIsTrimmedWithJsWhitespaceAndCountDefaultsToZero() {
        val hit = assertNotNull(mapPlaylistHit(playlist(description = "\u00A0 Santai \n", count = 42.0)))
        assertEquals("Santai", hit.description)
        assertEquals(42, hit.trackCount)
        assertNull(mapPlaylistHit(playlist(description = "  "))?.description)
        assertEquals(0, mapPlaylistHit(playlist())?.trackCount)
    }

    @Test
    fun playlistWithoutIdOrTitleIsDropped() {
        assertNull(mapPlaylistHit(playlist(id = null)))
        assertNull(mapPlaylistHit(playlist(title = null)))
        assertNull(mapPlaylistHit(playlist(title = "")))
        assertEquals(listOf("2"), mapPlaylistHits(listOf(playlist(id = null), playlist(id = "2"))).map { it.id })
    }

    @Test
    fun playlistDetailMapsTracksAndReturnsNullForInvalidPlaylist() {
        val detail =
            mapPlaylistDetail(
                DeezerPlaylistDetailDto(playlist(description = " d "), listOf(track("1", "A"), track("2", null))),
            )
        assertEquals("d", detail?.playlist?.description)
        assertEquals(listOf(TrackId("dz-1")), detail?.tracks?.map { it.id })
        assertNull(mapPlaylistDetail(DeezerPlaylistDetailDto(playlist(title = null), listOf(track()))))
        assertNull(mapPlaylistDetail(null))
    }

    @Test
    fun newReleasesCoverOrderAndDefaultArtist() {
        val out =
            mapNewReleases(
                listOf(
                    DeezerReleaseDto("1", "A", "Art", "big", "med"),
                    DeezerReleaseDto("2", "B", null, null, "med"),
                    DeezerReleaseDto("3", "C", "X", "", ""),
                    DeezerReleaseDto(null, "D", "X", "b", "m"),
                    DeezerReleaseDto("5", null, "X", "b", "m"),
                ),
            )
        assertEquals(
            listOf(
                NewAlbumHit("1", "A", "Art", "big"),
                NewAlbumHit("2", "B", "", "med"),
                NewAlbumHit("3", "C", "X", null),
            ),
            out,
        )
    }

    @Test
    fun radioCandidatesMapEachRowAloneSoIdlessRowsAreAllDz0() {
        val out =
            mapRadioCandidates(
                listOf(
                    DeezerTrackRefDto(track("7", "A"), "7", "70", "700"),
                    DeezerTrackRefDto(track(null, "B"), null, null, null),
                    DeezerTrackRefDto(track(null, "C"), null, null, null),
                    DeezerTrackRefDto(track("0", "Z"), null, null, null),
                    DeezerTrackRefDto(track("9", null), "9", null, null),
                ),
            )
        assertEquals(listOf("dz-7", "dz-0", "dz-0", "dz-0"), out.map { it.track.id.value })
        assertEquals(listOf("7", null, null, null), out.map { it.deezerTrackId })
        assertEquals(listOf("700", null, null, null), out.map { it.albumId })
    }

    @Test
    fun trackLookupRowsAreRawAndKeepEveryRow() {
        val rows =
            mapTrackLookupRows(
                listOf(
                    DeezerTrackRefDto(track("5", "T"), "5", "50", "500"),
                    DeezerTrackRefDto(track("0", null), null, null, null),
                ),
            )
        assertEquals(2, rows.size)
        assertEquals("5", rows[0].deezerTrackId)
        assertEquals("T", rows[0].title)
        assertEquals("Art", rows[0].artistName)
        assertEquals("50", rows[0].artistId)
        assertEquals("500", rows[0].albumId)
        assertEquals(185.0, rows[0].durationSeconds)
        assertNull(rows[1].deezerTrackId)
        assertNull(rows[1].title)
    }

    @Test
    fun tempoMustBeFinitePositive() {
        assertEquals(123.4, mapTrackTempo(DeezerTrackDetailDto(123.4, null)))
        assertNull(mapTrackTempo(DeezerTrackDetailDto(0.0, null)))
        assertNull(mapTrackTempo(DeezerTrackDetailDto(-5.0, null)))
        assertNull(mapTrackTempo(DeezerTrackDetailDto(Double.POSITIVE_INFINITY, null)))
        assertNull(mapTrackTempo(DeezerTrackDetailDto(Double.NaN, null)))
        assertNull(mapTrackTempo(DeezerTrackDetailDto(null, null)))
    }

    @Test
    fun isrcIsTrimmedWithJsWhitespaceAndUppercased() {
        assertEquals("USABC1234567", mapTrackIsrc(DeezerTrackDetailDto(null, " usabc1234567 ")))
        assertEquals("AB", mapTrackIsrc(DeezerTrackDetailDto(null, "\u00A0ab\u00A0")))
        assertNull(mapTrackIsrc(DeezerTrackDetailDto(null, "")))
        assertNull(mapTrackIsrc(DeezerTrackDetailDto(null, " \u00A0 ")))
        assertNull(mapTrackIsrc(DeezerTrackDetailDto(null, null)))
    }
}
