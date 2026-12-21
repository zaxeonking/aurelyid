package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.text.encodeUriComponent
import com.musicverse.shared.domain.audio.PlaybackMetadata
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.PlaylistUrlValidation
import com.musicverse.shared.domain.track.validateSpotifyPlaylistUrl
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private val PLAYLIST_JSON =
    """
    {"status":true,"author":"Someone","data":{"title":"Mix","cover":"https://img.test/c.jpg"},
    "tracks":[
    {"title":"Song A","artists":"Artist A","album":"Album A","duration":"3:05",
    "cover":"https://img.test/a.jpg","url":"https://open.spotify.com/track/AAA111"},
    {"title":"Song B","artists":"Artist B","album":"","duration":"","cover":"",
    "url":"https://open.spotify.com/track/BBB222"}]}
    """.trimIndent()

private val PLAYBACK_JSON =
    """
    {"status":true,"data":{"title":"Song A","artist":"Artist A","album":"Album A","duration":"3:05",
    "year":2020,"cover":"https://img.test/a.jpg","spotify_url":"https://open.spotify.com/track/AAA111",
    "mp3_url":"https://cdn.test/clip.mp3"}}
    """.trimIndent()

private fun validPlaylist(): PlaylistUrlValidation.Valid {
    val validation = validateSpotifyPlaylistUrl("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc")
    return assertIs<PlaylistUrlValidation.Valid>(validation)
}

class NexaApiTest {
    private fun nexa(
        base: String?,
        onRequest: (String) -> Unit = {},
        status: HttpStatusCode = HttpStatusCode.OK,
        body: String,
    ): NexaApi =
        NexaApi(
            ApiHttp(
                HttpClient(
                    MockEngine { request ->
                        onRequest(request.url.toString())
                        respond(content = body, status = status)
                    },
                ),
            ),
            ApiEndpoints(nexaBaseUrl = base),
        )

    @Test
    fun fetchPlaylistBuildsEndpointAndMapsResult() =
        runTest {
            val valid = validPlaylist()
            var seen: String? = null
            val client = nexa(base = "https://nexa.test/", onRequest = { seen = it }, body = PLAYLIST_JSON)

            val result = client.fetchPlaylist(valid)

            val expectedUrl = "https://nexa.test/api/spotifypl?url=" + encodeUriComponent(valid.normalizedUrl)
            assertEquals(expectedUrl, seen)
            val playlist = assertIs<Outcome.Ok<*>>(result).value as RemotePlaylist
            assertEquals(valid.playlistId, playlist.id)
            assertEquals("Mix", playlist.title)
            assertEquals("Someone", playlist.author)
            assertEquals(listOf("Song A", "Song B"), playlist.tracks.map { it.title })
            assertNull(playlist.tracks[1].coverUrl)
        }

    @Test
    fun fetchPlaylistWithoutBaseIsUnsupported() =
        runTest {
            val result = nexa(base = null, body = PLAYLIST_JSON).fetchPlaylist(validPlaylist())
            assertEquals(Outcome.Err(MvError.Unsupported), result)
            val blank = nexa(base = "  /  ", body = PLAYLIST_JSON).fetchPlaylist(validPlaylist())
            assertEquals(Outcome.Err(MvError.Unsupported), blank)
        }

    @Test
    fun fetchPlaylistStatusFalseAndHttpErrorsAreMapped() =
        runTest {
            val statusFalse =
                nexa(base = "https://nexa.test", body = "{\"status\":false}").fetchPlaylist(validPlaylist())
            assertEquals(Outcome.Err(MvError.BadResponse("status_false")), statusFalse)

            val notJson = nexa(base = "https://nexa.test", body = "<html>").fetchPlaylist(validPlaylist())
            assertEquals(Outcome.Err(MvError.BadResponse("not_json")), notJson)

            val http404 =
                nexa(base = "https://nexa.test", status = HttpStatusCode.NotFound, body = "{}")
                    .fetchPlaylist(validPlaylist())
            assertEquals(Outcome.Err(MvError.BadResponse("http_404")), http404)
        }

    @Test
    fun searchPlaybackEncodesTrimmedQueryAndReturnsMetadataWithoutAudioUrl() =
        runTest {
            var seen: String? = null
            val client = nexa(base = "https://nexa.test", onRequest = { seen = it }, body = PLAYBACK_JSON)

            val result = client.searchPlayback("  Lagu & Cinta  ")

            assertEquals("https://nexa.test/api/spotifyplay?q=Lagu%20%26%20Cinta", seen)
            val meta = assertIs<Outcome.Ok<*>>(result).value as PlaybackMetadata
            assertEquals("Song A", meta.title)
            assertEquals("Artist A", meta.artistText)
            assertEquals(185, meta.durationSeconds)
            assertEquals(2020, meta.year)
        }

    @Test
    fun searchPlaybackBlankQueryFailsBeforeAnyRequest() =
        runTest {
            var requests = 0
            val client = nexa(base = "https://nexa.test", onRequest = { requests++ }, body = PLAYBACK_JSON)

            val result = client.searchPlayback(" \u00A0 ")

            assertEquals(Outcome.Err(MvError.BadResponse("invalid_query")), result)
            assertEquals(0, requests)
        }

    @Test
    fun searchPlaybackMissingMp3UrlIsNoAudio() =
        runTest {
            val body = "{\"status\":true,\"data\":{\"title\":\"x\",\"mp3_url\":\"\"}}"
            val result = nexa(base = "https://nexa.test", body = body).searchPlayback("x")
            assertEquals(Outcome.Err(MvError.Playback(PlayerErrorCode.NoAudio)), result)
        }

    @Test
    fun endpointsNormalizeBase() {
        assertEquals("https://a.test", ApiEndpoints("  https://a.test//  ").nexaBase())
        assertNull(ApiEndpoints().nexaBase())
        assertNull(ApiEndpoints("   ").nexaBase())
    }
}
