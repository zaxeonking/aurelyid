package com.musicverse.shared.data.dto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DeezerExtrasDtoTest {
    private fun rows(json: String) = (Json.parseToJsonElement(json) as JsonArray).toList()

    private fun obj(json: String) = Json.parseToJsonElement(json) as JsonObject

    @Test
    fun trackRefIdsMustBeTruthyUnlikeTrackDtoId() {
        val refs =
            parseDeezerTrackRefs(
                rows(
                    """[{"id":0,"title":"A","artist":{"id":0},"album":{"id":0}},
                    {"id":"","title":"B"},{"id":"0","title":"C","artist":{"id":"9"},"album":{"id":"8"}},
                    {"id":5,"title":"D","artist":{"id":50},"album":{"id":500}}]""",
                ),
            )
        assertEquals(listOf("0", "", "0", "5"), refs.map { it.track.id })
        // legacy `if (row.id)`: 0 dan "" falsy; string "0" TRUTHY
        assertEquals(listOf(null, null, "0", "5"), refs.map { it.trackId })
        assertEquals(listOf(null, null, "9", "50"), refs.map { it.artistId })
        assertEquals(listOf(null, null, "8", "500"), refs.map { it.albumId })
    }

    @Test
    fun trackRefsSkipNonObjectsAndKeepOrder() {
        val refs = parseDeezerTrackRefs(rows("""[1,"x",null,{"id":2,"title":"B"},[],{"id":3}]"""))
        assertEquals(listOf("2", "3"), refs.map { it.trackId })
        assertEquals(listOf("B", null), refs.map { it.track.title })
    }

    @Test
    fun wrongTypedNestedObjectsGiveNullIds() {
        val ref = parseDeezerTrackRefs(rows("""[{"id":1,"title":"A","artist":"x","album":[1]}]""")).single()
        assertNull(ref.artistId)
        assertNull(ref.albumId)
    }

    @Test
    fun playlistFieldsAreReadAndWrongTypesBecomeNull() {
        val dto =
            parseDeezerPlaylists(
                rows(
                    """[{"id":1,"title":"T","description":"D","nb_tracks":12,"picture_big":"b","picture_xl":"x",
                    "picture_medium":"m","user":{"name":"U"},"creator":{"name":"C"}},
                    {"id":0,"title":5,"description":3,"nb_tracks":"9","user":"u","creator":null},7,null]""",
                ),
            )
        assertEquals(2, dto.size)
        val first = dto[0]
        assertEquals("1", first.id)
        assertEquals(12.0, first.trackCount)
        assertEquals("U", first.userName)
        assertEquals("C", first.creatorName)
        val second = dto[1]
        assertNull(second.id)
        assertNull(second.title)
        assertNull(second.description)
        assertNull(second.trackCount)
        assertNull(second.userName)
        assertNull(second.creatorName)
    }

    @Test
    fun playlistDetailSlicesFirst100RowsBeforeDroppingTitlelessOnes() {
        // legacy: (data ?? []).slice(0, 100) lalu mapDeezerRows: baris tanpa judul di 100 pertama MENGURANGI hasil.
        val untitled = (1..100).joinToString(",") { """{"id":$it}""" }
        val body = obj("""{"id":5,"title":"P","tracks":{"data":[$untitled,{"id":999,"title":"Terlambat"}]}}""")
        val detail = assertNotNull(parseDeezerPlaylistDetail(body))
        assertEquals(100, detail.tracks.size)
        assertEquals(emptyList(), detail.tracks.mapNotNull { it.title })
    }

    @Test
    fun playlistDetailWithoutTracksDataIsEmptyAndNonObjectTracksIgnored() {
        assertEquals(emptyList(), assertNotNull(parseDeezerPlaylistDetail(obj("""{"id":1,"title":"P"}"""))).tracks)
        val weird = obj("""{"id":1,"title":"P","tracks":{"data":"x"}}""")
        assertEquals(emptyList(), assertNotNull(parseDeezerPlaylistDetail(weird)).tracks)
        assertEquals(emptyList(), assertNotNull(parseDeezerPlaylistDetail(obj("""{"tracks":"x"}"""))).tracks)
    }

    @Test
    fun releasesReadIdsTitlesArtistAndCovers() {
        val dtos =
            parseDeezerReleases(
                rows(
                    """[{"id":9,"title":"R","cover_big":"b","cover_medium":"m","artist":{"name":"A"}},
                    {"id":0,"title":"Z"},{"title":"T"},"x",{"id":2,"title":1,"artist":"y"}]""",
                ),
            )
        assertEquals(listOf("9", null, null, "2"), dtos.map { it.id })
        assertEquals(listOf("R", "Z", "T", null), dtos.map { it.title })
        assertEquals("A", dtos[0].artistName)
        assertEquals("b", dtos[0].coverBig)
        assertEquals("m", dtos[0].coverMedium)
        assertNull(dtos[3].artistName)
    }

    @Test
    fun albumGenreIdsKeepOnlyPositiveJsonNumbers() {
        val ids =
            parseAlbumGenreIds(
                obj(
                    """{"genres":{"data":[{"id":113},{"id":0},{"id":-3},{"id":"5"},{"id":116.0},{"id":null},
                    {"name":"x"},7,"s",[],{"id":113},{"id":2.9}]}}""",
                ),
            )
        assertEquals(listOf(113L, 116L, 113L, 2L), ids)
    }

    @Test
    fun albumGenreIdsMissingOrWrongShapeIsEmpty() {
        assertEquals(emptyList(), parseAlbumGenreIds(obj("{}")))
        assertEquals(emptyList(), parseAlbumGenreIds(obj("""{"genres":"x"}""")))
        assertEquals(emptyList(), parseAlbumGenreIds(obj("""{"genres":{"data":{"id":1}}}""")))
    }

    @Test
    fun trackDetailReadsNumbersAndStringsOnly() {
        val ok = parseTrackDetail(obj("""{"bpm":123.4,"isrc":"USABC"}"""))
        assertEquals(123.4, ok.bpm)
        assertEquals("USABC", ok.isrc)
        val wrong = parseTrackDetail(obj("""{"bpm":"120","isrc":12345}"""))
        assertNull(wrong.bpm)
        assertNull(wrong.isrc)
    }
}
