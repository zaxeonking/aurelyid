package com.musicverse.shared.data.dto

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * Fixture SINTETIS (bentuk dari kontrak `types/spotify.ts`), bukan payload server asli: sampel asli belum ada
 * (G3). Ekspektasi diambil dari `parsePlaylistResponse` legacy yang dijalankan di Node.
 */
class SpotifyPlaylistDtoTest {
    private fun ok(body: String): SpotifyPlaylistDto {
        val result = parseSpotifyPlaylistResponse(body)
        assertIs<Outcome.Ok<SpotifyPlaylistDto>>(result, "harus Ok: $body")
        return result.value
    }

    private fun failure(body: String): String {
        val result = parseSpotifyPlaylistResponse(body)
        assertIs<Outcome.Err<MvError.BadResponse>>(result, "harus Err: $body")
        return result.error.detail
    }

    @Test
    fun parsesValidPlaylistAndDropsInvalidTracks() {
        val dto =
            ok(
                """
                {"status":true,"author":"Ani","data":{"title":" Mix ","cover":"c"},
                 "tracks":[
                  {"cover":"c1","title":" T1 ","artists":"A","album":"X","duration":"3:05",
                   "url":" https://open.spotify.com/track/abc123 ","isrc":"ZZ"},
                  {"title":"","url":"u"},
                  {"title":"T3","url":"u3","artists":7,"album":null,"duration":5,"cover":{}},
                  "x", null]}
                """.trimIndent(),
            )
        assertEquals("Ani", dto.author)
        assertEquals("Mix", dto.title)
        assertEquals("c", dto.cover)
        assertEquals(2, dto.tracks.size)
        assertEquals(
            SpotifyTrackDto("c1", "T1", "A", "X", "3:05", "https://open.spotify.com/track/abc123"),
            dto.tracks[0],
        )
        // Field bertipe salah menjadi string kosong, bukan galat (seperti legacy).
        assertEquals(SpotifyTrackDto("", "T3", "", "", "", "u3"), dto.tracks[1])
    }

    @Test
    fun emptyTrackListIsValid() {
        val dto = ok("""{"status":true,"data":{"title":"t"},"tracks":[]}""")
        assertEquals(0, dto.tracks.size)
        assertEquals("", dto.cover)
    }

    @Test
    fun nonStringAuthorIsNull() {
        assertNull(ok("""{"status":true,"author":5,"data":{"title":"t"},"tracks":[]}""").author)
    }

    @Test
    fun rejectsNonObjectBodies() {
        for (body in listOf("[]", "null", "\"s\"")) {
            assertEquals(SpotifyPlaylistParseError.NOT_OBJECT, failure(body), body)
        }
    }

    @Test
    fun rejectsMissingOrWrongTypedStatus() {
        for (body in listOf(
            """{"data":{"title":"t"},"tracks":[]}""",
            """{"status":"true","data":{"title":"t"},"tracks":[]}""",
            """{"status":null}""",
        )) {
            assertEquals(SpotifyPlaylistParseError.MISSING_STATUS, failure(body), body)
        }
    }

    @Test
    fun statusFalseIsFailureWithoutServerMessage() {
        val detail = failure("""{"status":false,"message":"rahasia dari server"}""")
        assertEquals(SpotifyPlaylistParseError.STATUS_FALSE, detail)
    }

    @Test
    fun rejectsIncompleteData() {
        for (body in listOf(
            """{"status":true,"data":{"title":" "},"tracks":[]}""",
            """{"status":true,"tracks":[]}""",
            """{"status":true,"data":[],"tracks":[]}""",
        )) {
            assertEquals(SpotifyPlaylistParseError.DATA_INCOMPLETE, failure(body), body)
        }
    }

    @Test
    fun rejectsTracksThatAreNotAnArray() {
        assertEquals(
            SpotifyPlaylistParseError.TRACKS_NOT_ARRAY,
            failure("""{"status":true,"data":{"title":"t"},"tracks":{}}"""),
        )
    }

    @Test
    fun failsWhenEveryTrackIsInvalid() {
        assertEquals(
            SpotifyPlaylistParseError.ALL_TRACKS_INVALID,
            failure("""{"status":true,"data":{"title":"t"},"tracks":[{"title":"","url":""}]}"""),
        )
    }

    @Test
    fun invalidJsonTextIsNotJson() {
        assertEquals(SpotifyPlaylistParseError.NOT_JSON, failure("{bukan json"))
    }
}
