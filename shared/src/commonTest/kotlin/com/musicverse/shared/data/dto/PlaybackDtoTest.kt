package com.musicverse.shared.data.dto

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.core.result.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * Fixture SINTETIS (bentuk dari `types/spotify.ts`), bukan payload server asli (G3); status endpoint masih [?].
 * Ekspektasi diambil dari `parsePlaybackResponse` legacy yang dijalankan di Node (harness `verify/cases.ts`).
 */
class PlaybackDtoTest {
    private val nbsp = "\u00a0"

    private fun data(
        title: String = "\"T\"",
        year: String = "2020",
        mp3: String = "\"https://x.test/a.mp3\"",
    ) = """{"title":$title,"artist":"A","album":"Al","duration":"3:05","year":$year,"cover":"c",
        |"spotify_url":"s","mp3_url":$mp3}""".trimMargin()

    private fun ok(body: String): PlaybackResponseDto {
        val result = parsePlaybackResponse(body)
        assertIs<Outcome.Ok<PlaybackResponseDto>>(result, "harus Ok: $body")
        return result.value
    }

    private fun error(body: String): MvError {
        val result = parsePlaybackResponse(body)
        assertIs<Outcome.Err<MvError>>(result, "harus Err: $body")
        return result.error
    }

    private fun bad(body: String): String {
        val e = error(body)
        assertIs<MvError.BadResponse>(e, "harus BadResponse: $body")
        return e.detail
    }

    @Test
    fun parsesFullResponse() {
        val dto = ok("""{"status":true,"author":"me","data":${data()}}""")
        assertEquals("me", dto.author)
        assertEquals("T", dto.data.title)
        assertEquals("A", dto.data.artist)
        assertEquals("Al", dto.data.album)
        assertEquals("3:05", dto.data.duration)
        assertEquals(2020, dto.data.year)
        assertEquals("c", dto.data.cover)
        assertEquals("s", dto.data.spotifyUrl)
        assertEquals("https://x.test/a.mp3", dto.data.mp3Url)
    }

    @Test
    fun authorOnlyWhenString() {
        assertNull(ok("""{"status":true,"data":${data()}}""").author)
        assertNull(ok("""{"status":true,"author":5,"data":${data()}}""").author)
    }

    @Test
    fun nonObjectBodiesAreNotObject() {
        for (body in listOf("[]", "null", "\"x\"", "5")) {
            assertEquals(PlaybackParseError.NOT_OBJECT, bad(body), body)
        }
    }

    @Test
    fun statusMustBeRealBoolean() {
        val d = data()
        assertEquals(PlaybackParseError.MISSING_STATUS, bad("""{"data":$d}"""))
        assertEquals(PlaybackParseError.MISSING_STATUS, bad("""{"status":"true","data":$d}"""))
        assertEquals(PlaybackParseError.MISSING_STATUS, bad("""{"status":1,"data":$d}"""))
        assertEquals(PlaybackParseError.MISSING_STATUS, bad("""{"status":null,"data":$d}"""))
    }

    @Test
    fun statusFalseDropsServerMessage() {
        assertEquals(PlaybackParseError.STATUS_FALSE, bad("""{"status":false}"""))
        assertEquals(PlaybackParseError.STATUS_FALSE, bad("""{"status":false,"message":"boom"}"""))
        assertEquals(PlaybackParseError.STATUS_FALSE, bad("""{"status":false,"error":" e "}"""))
    }

    @Test
    fun dataMustBeObject() {
        for (data in listOf("", ",\"data\":null", ",\"data\":[]", ",\"data\":\"x\"")) {
            assertEquals(PlaybackParseError.DATA_INCOMPLETE, bad("""{"status":true$data}"""), data)
        }
    }

    @Test
    fun missingOrBlankAudioUrlIsNoAudio() {
        val noAudio = MvError.Playback(PlayerErrorCode.NoAudio)
        val variants = listOf("", "\"mp3_url\":\"\"", "\"mp3_url\":\"   \"", "\"mp3_url\":5", "\"mp3_url\":null")
        for (v in variants) {
            val body = """{"status":true,"data":{"title":"T"${if (v.isEmpty()) "" else ",$v"}}}"""
            assertEquals(noAudio, error(body), v)
        }
    }

    @Test
    fun nonHttpAudioUrlIsInvalid() {
        for (url in listOf("ftp://x.test/a", "/a.mp3", "x.test/a.mp3")) {
            val body = """{"status":true,"data":${data(mp3 = "\"$url\"")}}"""
            assertEquals(PlaybackParseError.INVALID_AUDIO_URL, bad(body), url)
        }
    }

    @Test
    fun audioUrlIsTrimmedLikeJs() {
        assertEquals(
            "https://x.test/a.mp3",
            ok("""{"status":true,"data":${data(mp3 = "\"  https://x.test/a.mp3  \"")}}""").data.mp3Url,
        )
        // NBSP dipangkas oleh trim() JS (dan trimJs), bukan oleh trim() Kotlin.
        assertEquals(
            "https://x.test/a.mp3",
            ok("""{"status":true,"data":${data(mp3 = "\"${nbsp}https://x.test/a.mp3$nbsp\"")}}""").data.mp3Url,
        )
        assertEquals(
            "http://x.test/a.mp3?x=1",
            ok("""{"status":true,"data":${data(mp3 = "\"http://x.test/a.mp3?x=1\"")}}""").data.mp3Url,
        )
    }

    @Test
    fun yearKeepsOnlyNumbers() {
        fun year(raw: String) = ok("""{"status":true,"data":${data(year = raw)}}""").data.year
        assertEquals(2020, year("2020"))
        assertEquals(0, year("0"))
        assertEquals(-5, year("-5"))
        assertNull(year("\"2020\""))
        assertNull(year("null"))
        // D13: legacy mempertahankan 2020.7; Kotlin memotongnya.
        assertEquals(2020, year("2020.7"))
        assertNull(year("1e12"))
    }

    @Test
    fun wrongTypedFieldsBecomeEmptyAndMissingFieldsToo() {
        val wrong =
            ok(
                """{"status":true,"data":{"title":1,"artist":null,"album":[],"duration":185,"cover":{},
                |"spotify_url":true,"mp3_url":"https://x.test/a"}}""".trimMargin(),
            ).data
        assertEquals("", wrong.title)
        assertEquals("", wrong.artist)
        assertEquals("", wrong.album)
        assertEquals("", wrong.duration)
        assertEquals("", wrong.cover)
        assertEquals("", wrong.spotifyUrl)
        assertNull(wrong.year)

        val only = ok("""{"status":true,"data":{"mp3_url":"https://x.test/a"}}""").data
        assertEquals("", only.title)
        assertEquals("https://x.test/a", only.mp3Url)
    }

    @Test
    fun textFieldsAreNotTrimmed() {
        assertEquals("  T  ", ok("""{"status":true,"data":${data(title = "\"  T  \"")}}""").data.title)
    }

    @Test
    fun invalidJsonIsNotJson() {
        assertEquals(PlaybackParseError.NOT_JSON, bad("{oops"))
        assertEquals(PlaybackParseError.NOT_JSON, bad(""))
    }

    @Test
    fun toStringDoesNotLeakAudioUrl() {
        val dto = ok("""{"status":true,"data":${data(mp3 = "\"https://secret.test/token123.mp3\"")}}""")
        assertFalse(dto.data.toString().contains("secret.test"))
        assertFalse(dto.data.toString().contains("token123"))
    }
}
