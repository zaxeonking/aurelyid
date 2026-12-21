package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.policy.RetryPolicy
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.audio.PlaybackMetadata
import com.musicverse.shared.domain.playlist.RemotePlaylist
import com.musicverse.shared.domain.track.PlaylistUrlValidation
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val PL_ID = "37i9dQZF1DXabcdefghijk"
private val VALID = PlaylistUrlValidation.Valid(PL_ID, "https://open.spotify.com/playlist/$PL_ID")
private val NO_RETRY = RetryPolicy(maxRetries = 0, baseDelayMs = 0, maxDelayMs = 0)
private val NF = Reply("", HttpStatusCode.NotFound)
private const val NEXA = "https://nexa.test"
private const val NEXA_TRACK_BODY =
    "{\"status\":true,\"data\":{\"title\":\"B - Art\",\"artist\":\"Art\",\"duration\":\"2:00\"}}"

private class Rig(
    nexaBase: String?,
    retry: RetryPolicy = NO_RETRY,
    val requests: MutableList<Req> = mutableListOf(),
    handler: (Req) -> Reply,
) {
    private val http = fakeSpotifyHttp(requests, handler)
    val source =
        SpotifySourceApi(
            SpotifyDirectApi(http, FIXED_CLOCK),
            NexaApi(http, ApiEndpoints(nexaBaseUrl = nexaBase)),
            retry,
        )
}

private fun embedOk(req: Req) = req.url.startsWith("https://open.spotify.com/embed/")

class SpotifySourceApiTest {
    @Test
    fun importerRetryMatchesLegacyConstants() {
        assertEquals(5, SPOTIFY_IMPORTER_RETRY.maxRetries)
        val delays = (1..5).map { SPOTIFY_IMPORTER_RETRY.delayAfterFailureMs(it) }
        assertEquals(listOf(800L, 1_600L, 3_200L, 5_000L, 5_000L), delays)
    }

    @Test
    fun playlistComesFromDirectWithoutTouchingNexa() =
        runTest {
            val rig =
                Rig(NEXA) { req ->
                    when {
                        embedOk(req) -> Reply(embedWithToken("tokA"))
                        req.url.contains("/tracks?offset=0") -> Reply(apiPage(apiTrackJson("t1", "One")))
                        req.url.contains("?fields=name") -> Reply("{\"name\":\"Mix\"}")
                        else -> NF
                    }
                }

            val playlist = (rig.source.fetchPlaylist(VALID) as Outcome.Ok<RemotePlaylist>).value

            assertEquals("Mix", playlist.title)
            assertEquals(PL_ID, playlist.id)
            assertTrue(rig.requests.none { it.url.startsWith(NEXA) })
        }

    @Test
    fun playlistFallsBackToNexaWhenDirectFails() =
        runTest {
            val nexaBody =
                "{\"status\":true,\"data\":{\"title\":\"Cadangan\",\"cover\":\"\"}," +
                    "\"tracks\":[{\"title\":\"N1\",\"url\":\"https://open.spotify.com/track/n1\"}]}"
            val rig =
                Rig(NEXA) { req -> if (req.url.startsWith(NEXA)) Reply(nexaBody) else NF }

            val playlist = (rig.source.fetchPlaylist(VALID) as Outcome.Ok<RemotePlaylist>).value

            assertEquals("Cadangan", playlist.title)
        }

    @Test
    fun withoutNexaConfigTheDirectErrorSurfaces() =
        runTest {
            val rig = Rig(null) { NF }

            assertEquals(
                Outcome.Err(MvError.BadResponse(SpotifyDirectError.FAILED)),
                rig.source.fetchPlaylist(VALID),
            )
        }

    @Test
    fun invalidTrackLinkIsRejectedWithoutRequests() =
        runTest {
            val rig = Rig(NEXA) { NF }

            assertEquals(
                Outcome.Err(MvError.BadResponse(SPOTIFY_INVALID_LINK)),
                rig.source.trackByLink("https://example.com/x"),
            )
            assertTrue(rig.requests.isEmpty())
        }

    @Test
    fun trackByLinkUsesDirectThenNexa() =
        runTest {
            val direct =
                Rig(NEXA) { req ->
                    when {
                        embedOk(req) -> Reply(embedWithToken("tokA"))
                        req.url.startsWith("https://api.spotify.com/v1/tracks/") -> Reply(apiTrackJson("t1", "One"))
                        else -> NF
                    }
                }
            val first = direct.source.trackByLink("open.spotify.com/track/t1?si=x")
            val meta = (first as Outcome.Ok<PlaybackMetadata>).value
            assertEquals("One", meta.title)
            assertEquals(185, meta.durationSeconds)

            val backup =
                Rig(NEXA) { req ->
                    if (req.url.startsWith("$NEXA/api/spotify?url=")) {
                        Reply(NEXA_TRACK_BODY)
                    } else {
                        NF
                    }
                }
            val second = backup.source.trackByLink("https://open.spotify.com/track/t2")
            val viaNexa = (second as Outcome.Ok<PlaybackMetadata>).value
            assertEquals("B - Art", viaNexa.title)
            assertEquals("https://open.spotify.com/track/t2", viaNexa.spotifyUrl)
            assertEquals(120, viaNexa.durationSeconds)
            val expected = "$NEXA/api/spotify?url=https%3A%2F%2Fopen.spotify.com%2Ftrack%2Ft2"
            assertTrue(backup.requests.any { it.url == expected })
        }

    @Test
    fun searchRaceTakesFirstSuccessAndCancelsTheOther() =
        runTest {
            val rig =
                Rig(NEXA) { req ->
                    when {
                        req.url.startsWith(NEXA) ->
                            Reply("{\"status\":true,\"data\":{\"title\":\"X\",\"mp3_url\":\"https://a/b.mp3\"}}")
                        else -> NF
                    }
                }

            val result = rig.source.searchTrackByTitle(" song ")

            assertEquals("X", (result as Outcome.Ok<PlaybackMetadata>).value.title)
        }

    @Test
    fun searchFailsOnlyWhenBothFailAndShowsNexaError() =
        runTest {
            val rig = Rig(NEXA) { NF }

            val result = rig.source.searchTrackByTitle("song")

            assertEquals(Outcome.Err(MvError.BadResponse("http_404")), result)
        }

    @Test
    fun emptySearchTitleFailsFast() =
        runTest {
            val rig = Rig(NEXA) { NF }
            assertEquals(
                Outcome.Err(MvError.BadResponse(SPOTIFY_INVALID_QUERY)),
                rig.source.searchTrackByTitle("  "),
            )
            assertTrue(rig.requests.isEmpty())
        }

    @Test
    fun relatedTracksEmptyOnFailure() =
        runTest {
            assertEquals(emptyList(), Rig(NEXA) { NF }.source.searchRelatedTracks("q"))
        }

    @Test
    fun raceReturnsDirectErrorWhenBackupUnsupported() =
        runTest {
            val result =
                raceDirectAndBackup<String>(
                    direct = { Outcome.Err(MvError.BadResponse("d")) },
                    backup = { Outcome.Err(MvError.Unsupported) },
                )
            assertEquals(Outcome.Err(MvError.BadResponse("d")), result)
        }

    @Test
    fun raceCancelsLoserWhenOtherSucceeds() =
        runTest {
            val loserCancelled = CompletableDeferred<Boolean>()
            val result =
                async {
                    raceDirectAndBackup<String>(
                        direct = {
                            try {
                                awaitCancellation()
                            } finally {
                                loserCancelled.complete(true)
                            }
                        },
                        backup = { Outcome.Ok("win") },
                    )
                }
            advanceUntilIdle()
            assertEquals(Outcome.Ok("win"), result.await())
            assertTrue(loserCancelled.await())
        }

    @Test
    fun firstValidPicksFirstAcceptableAndIgnoresFailures() =
        runTest {
            val winner =
                firstValid<String>(
                    listOf(
                        { null },
                        { throw IllegalStateException("x") },
                        { "bad" },
                        { "good" },
                    ),
                ) { it == "good" }
            assertEquals("good", winner)
            assertEquals(null, firstValid<String>(emptyList()))
            assertEquals(null, firstValid<String>(listOf({ null }, { "no" })) { false })
        }
}
