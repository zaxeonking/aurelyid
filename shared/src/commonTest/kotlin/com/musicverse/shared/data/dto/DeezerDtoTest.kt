package com.musicverse.shared.data.dto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DeezerDtoTest {
    private fun rows(json: String) = (Json.parseToJsonElement(json) as JsonArray).toList()

    @Test
    fun artistIdMustBeTruthy() {
        val dtos = parseDeezerArtists(rows("""[{"id":1},{"id":0},{"id":"8"},{"id":""},{"id":null},{"id":true},{}]"""))
        assertEquals(listOf("1", null, "8", null, null, null, null), dtos.map { it.id })
    }

    @Test
    fun trackIdKeepsZeroAndEmptyString() {
        val dtos = parseDeezerTracks(rows("""[{"id":0},{"id":""},{"id":"abc"},{"id":12},{"id":true},{}]"""))
        assertEquals(listOf("0", "", "abc", "12", null, null), dtos.map { it.id })
    }

    @Test
    fun wrongTypedFieldsBecomeNull() {
        val dto =
            parseDeezerTracks(
                rows(
                    """[{"id":1,"title":5,"duration":"185","link":7,"artist":"x",
                    "album":{"title":null,"cover_medium":3}}]""",
                ),
            ).single()
        assertNull(dto.title)
        assertNull(dto.duration)
        assertNull(dto.link)
        assertNull(dto.artistName)
        assertNull(dto.albumTitle)
        assertNull(dto.albumCoverMedium)
    }

    @Test
    fun firstTrackArtistReadsNestedArtistOfFirstRowOnly() {
        val body = """[{"artist":{"id":77,"name":"P","picture_big":"u","nb_fan":9}},{"artist":{"id":1}}]"""
        val dto = parseFirstTrackArtist(rows(body))
        assertEquals("77", dto?.id)
        assertEquals("P", dto?.name)
        assertEquals("u", dto?.pictureBig)
        assertNull(parseFirstTrackArtist(rows("[]")))
        assertNull(parseFirstTrackArtist(rows("""[{"title":"x"}]""")))
    }

    @Test
    fun itunesRowsKeepTrackIdZeroButDropArtistIdZero() {
        val body = """[{"artistId":0,"trackId":0},{"artistId":900,"trackId":"t"},{"trackTimeMillis":"5"}]"""
        val dtos = parseItunesRows(rows(body))
        assertEquals(listOf(null, "900", null), dtos.map { it.artistId })
        assertEquals(listOf("0", "t", null), dtos.map { it.trackId })
        assertNull(dtos[2].trackTimeMillis)
    }
}
