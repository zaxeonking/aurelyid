package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.PlaybackParseError
import com.musicverse.shared.domain.audio.PlaybackMetadata
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class NexaApiTrackInfoTest {
    private val link = "https://open.spotify.com/track/abc"

    @Test
    fun mapsTrackInfoAndDropsAudio() =
        runTest {
            val urls = mutableListOf<String>()
            val body =
                "{\"status\":true,\"data\":{\"title\":\"S - A\",\"artist\":\"A\",\"duration\":\"3:05\"," +
                    "\"thumbnail\":\"https://t\",\"url\":\"https://audio\",\"preview\":\"https://p\"}}"
            val api = NexaApi(fakeApiHttp(urls) { Reply(body) }, ApiEndpoints("https://nexa.test/"))

            val result = api.trackInfo(link)

            assertEquals(
                Outcome.Ok(PlaybackMetadata("S - A", "A", "", 185, null, "https://t", link)),
                result,
            )
            val expected = "https://nexa.test/api/spotify?url=https%3A%2F%2Fopen.spotify.com%2Ftrack%2Fabc"
            assertEquals(listOf(expected), urls)
        }

    @Test
    fun unsupportedWithoutBaseAndBadBodiesAreErrors() =
        runTest {
            assertEquals(
                Outcome.Err(MvError.Unsupported),
                NexaApi(fakeApiHttp { Reply("{}") }, ApiEndpoints()).trackInfo(link),
            )
            val cases =
                mapOf(
                    "[]" to PlaybackParseError.NOT_OBJECT,
                    "{}" to PlaybackParseError.MISSING_STATUS,
                    "{\"status\":false}" to PlaybackParseError.STATUS_FALSE,
                    "{\"status\":true}" to PlaybackParseError.DATA_INCOMPLETE,
                    "nope" to PlaybackParseError.NOT_JSON,
                )
            for ((body, code) in cases) {
                val api = NexaApi(fakeApiHttp { Reply(body) }, ApiEndpoints("https://nexa.test"))
                assertEquals(Outcome.Err(MvError.BadResponse(code)), api.trackInfo(link))
            }
        }
}
