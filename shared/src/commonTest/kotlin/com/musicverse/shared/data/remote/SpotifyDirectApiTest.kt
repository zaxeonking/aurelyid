package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.SpotifyPlaylistDto
import com.musicverse.shared.data.dto.SpotifyTrackMetaDto
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val PL = "37i9dQZF1DXabcdefghijk"
private const val HASH = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
private const val EMBED_PL = "https://open.spotify.com/embed/playlist/$PL"
private const val INFO_BODY =
    "{\"name\":\"Mix\",\"owner\":{\"display_name\":\"Me\"},\"images\":[{\"url\":\"https://cv\"}]}"
private val NOT_FOUND = Reply("", HttpStatusCode.NotFound)

private fun ok(result: Outcome<SpotifyPlaylistDto, MvError>): SpotifyPlaylistDto =
    assertNotNull((result as? Outcome.Ok)?.value)

class SpotifyDirectApiTest {
    private fun api(
        endpoints: ApiEndpoints = ApiEndpoints(),
        requests: MutableList<Req> = mutableListOf(),
        handler: (Req) -> Reply,
    ) = SpotifyDirectApi(fakeSpotifyHttp(requests, handler), FIXED_CLOCK, endpoints)

    @Test
    fun importsPlaylistViaOfficialApiWithEmbedToken() =
        runTest {
            val requests = mutableListOf<Req>()
            val spotify =
                api(requests = requests) { req ->
                    when {
                        req.url == "https://open.spotify.com/embed/playlist/$PL" -> Reply(embedWithToken("tokA"))
                        req.url.contains("/v1/playlists/$PL/tracks") ->
                            Reply(apiPage(apiTrackJson("t1", "One"), apiTrackJson("t2", "Two")))
                        req.url.contains("/v1/playlists/$PL?fields") ->
                            Reply(INFO_BODY)
                        else -> NOT_FOUND
                    }
                }

            val playlist = ok(spotify.importPlaylist(PL))

            assertEquals("Mix", playlist.title)
            assertEquals("Me", playlist.author)
            assertEquals("https://cv", playlist.cover)
            assertEquals(listOf("One", "Two"), playlist.tracks.map { it.title })
            assertEquals("https://open.spotify.com/track/t1", playlist.tracks[0].url)
            assertTrue(requests.any { it.auth == "Bearer tokA" && it.url.contains("/v1/playlists/$PL/tracks") })
        }

    @Test
    fun followsNextPageUrlFromServer() =
        runTest {
            val spotify =
                api { req ->
                    when {
                        req.url.startsWith(EMBED_PL) -> Reply(embedWithToken("tokA"))
                        req.url.contains("/v1/playlists/$PL/tracks?offset=0") ->
                            Reply(apiPage(apiTrackJson("t1", "One"), next = "https://api.spotify.com/page2"))
                        req.url == "https://api.spotify.com/page2" ->
                            Reply(apiPage(apiTrackJson("t2", "Two")))
                        req.url.contains("/v1/playlists/$PL?fields") -> Reply("{\"name\":\"Mix\"}")
                        else -> NOT_FOUND
                    }
                }

            assertEquals(listOf("One", "Two"), ok(spotify.importPlaylist(PL)).tracks.map { it.title })
        }

    @Test
    fun completePartnerResultSkipsOfficialApiAndUsesPartnerInfo() =
        runTest {
            val requests = mutableListOf<Req>()
            val item = { id: String, n: String ->
                "{\"itemV2\":{\"__typename\":\"TrackResponseWrapper\",\"data\":{\"__typename\":\"Track\"," +
                    "\"id\":\"$id\",\"name\":\"$n\"}}}"
            }
            val spotify =
                api(ApiEndpoints(spotifyFetchPlaylistHash = HASH), requests) { req ->
                    when {
                        req.url.startsWith(EMBED_PL) -> Reply(embedWithToken("tokA"))
                        req.url == "https://api-partner.spotify.com/pathfinder/v1/query" ->
                            Reply(
                                "{\"data\":{\"playlistV2\":{\"name\":\"PL\",\"content\":{\"totalCount\":2," +
                                    "\"items\":[${item("a", "A")},${item("b", "B")}]}}}}",
                            )
                        else -> NOT_FOUND
                    }
                }

            val playlist = ok(spotify.importPlaylist(PL))

            assertEquals("PL", playlist.title)
            assertEquals(2, playlist.tracks.size)
            val post = requests.first { it.method == "POST" }
            assertTrue(post.body!!.contains("\"operationName\":\"fetchPlaylist\""))
            assertTrue(post.body!!.contains(HASH))
            assertEquals("Bearer tokA", post.auth)
            assertTrue(requests.none { it.url.contains("/v1/playlists/") })
        }

    @Test
    fun noTokenAnywhereIsRetryableFailure() =
        runTest {
            // Token gagal bukan galat HTTP, jadi tidak "pasti sama bila diulang" (legacy: sama).
            assertEquals(
                Outcome.Err(MvError.BadResponse(SpotifyDirectError.FAILED)),
                api { NOT_FOUND }.importPlaylist(PL),
            )
        }

    @Test
    fun missingPlaylistIsNotFoundWhenEveryPathAnswers404() =
        runTest {
            val spotify =
                api { req ->
                    when {
                        req.url == EMBED_PL -> NOT_FOUND
                        req.url.startsWith("https://open.spotify.com/embed/playlist/") -> Reply(embedWithToken("tokA"))
                        else -> NOT_FOUND
                    }
                }

            assertEquals(
                Outcome.Err(MvError.BadResponse(SpotifyDirectError.NOT_FOUND)),
                spotify.importPlaylist(PL),
            )
        }

    @Test
    fun embedEntityIsFallbackWhenTokenUnavailable() =
        runTest {
            val entity =
                "{\"name\":\"EmbedPl\",\"subtitle\":\"Auth\",\"trackList\":[{\"title\":\"T1\",\"id\":\"e1\"," +
                    "\"subtitle\":\"X, Y\"}]}"
            val spotify =
                api { req ->
                    if (req.url == EMBED_PL) Reply(embedEntityOnly(entity)) else NOT_FOUND
                }

            val playlist = ok(spotify.importPlaylist(PL))

            assertEquals("EmbedPl", playlist.title)
            assertEquals("Auth", playlist.author)
            assertEquals("X, Y", playlist.tracks.single().artists)
        }

    @Test
    fun defaultTitleWhenNoSourceGivesOne() =
        runTest {
            val entity = "{\"trackList\":[{\"title\":\"T1\",\"id\":\"e1\"}]}"
            val spotify =
                api { req ->
                    if (req.url == EMBED_PL) Reply(embedEntityOnly(entity)) else NOT_FOUND
                }
            assertEquals("Spotify playlist", ok(spotify.importPlaylist(PL)).title)
        }

    @Test
    fun tokenIsCachedAndDroppedAfter401() =
        runTest {
            val requests = mutableListOf<Req>()
            var status = HttpStatusCode.OK
            val spotify =
                api(requests = requests) { req ->
                    when {
                        req.url.startsWith("https://open.spotify.com/embed/") -> Reply(embedWithToken("tokA"))
                        req.url.startsWith("https://api.spotify.com/v1/tracks/") ->
                            Reply(apiTrackJson("t1", "One"), status)
                        else -> NOT_FOUND
                    }
                }

            assertTrue(spotify.importTrack("t1") is Outcome.Ok)
            val afterFirst = requests.size
            assertTrue(spotify.importTrack("t1") is Outcome.Ok)
            assertEquals(afterFirst + 1, requests.size)

            status = HttpStatusCode.Unauthorized
            spotify.importTrack("t1")
            val afterReject = requests.size
            status = HttpStatusCode.OK
            assertTrue(spotify.importTrack("t1") is Outcome.Ok)
            assertTrue(requests.size - afterReject > 1)
        }

    @Test
    fun importTrackFallsBackToEmbedEntity() =
        runTest {
            val entity = "{\"name\":\"Solo\",\"subtitle\":\"Z\",\"duration\":90000}"
            val spotify =
                api { req ->
                    val target = req.url == "https://open.spotify.com/embed/track/t9"
                    if (target) Reply(embedEntityOnly(entity)) else NOT_FOUND
                }

            val meta = (spotify.importTrack("t9") as Outcome.Ok<SpotifyTrackMetaDto>).value

            assertEquals("Solo", meta.title)
            assertEquals("1:30", meta.duration)
            assertEquals("https://open.spotify.com/track/t9", meta.spotifyUrl)
        }

    @Test
    fun searchTrackReturnsTopHitAndClassifiesEmpty() =
        runTest {
            var body = searchPage(apiTrackJson("s1", "Hit"), apiTrackJson("s2", "Other"))
            val requests = mutableListOf<Req>()
            val spotify =
                api(requests = requests) { req ->
                    when {
                        req.url.startsWith("https://open.spotify.com/") -> Reply(embedWithToken("tokA"))
                        req.url.startsWith("https://api.spotify.com/v1/search") -> Reply(body)
                        else -> NOT_FOUND
                    }
                }

            assertEquals("Hit", (spotify.searchTrack("  my song ") as Outcome.Ok).value.title)
            assertTrue(requests.any { it.url.endsWith("/v1/search?q=my%20song&type=track&limit=5") })

            body = "{\"tracks\":{\"items\":[]}}"
            assertEquals(
                Outcome.Err(MvError.BadResponse(SpotifyDirectError.NO_RESULTS)),
                spotify.searchTrack("x"),
            )
            body = "{\"unexpected\":1}"
            assertEquals(
                Outcome.Err(MvError.BadResponse(SpotifyDirectError.FAILED)),
                spotify.searchTrack("x"),
            )
        }

    @Test
    fun emptyQueryMakesNoRequest() =
        runTest {
            val requests = mutableListOf<Req>()
            val spotify = api(requests = requests) { NOT_FOUND }
            assertEquals(
                Outcome.Err(MvError.BadResponse(SpotifyDirectError.EMPTY_QUERY)),
                spotify.searchTrack(" \n"),
            )
            assertEquals(Outcome.Ok(emptyList<SpotifyTrackMetaDto>()), spotify.searchTracks(""))
            assertTrue(requests.isEmpty())
        }

    @Test
    fun searchTracksClampsLimit() =
        runTest {
            val requests = mutableListOf<Req>()
            val spotify =
                api(requests = requests) { req ->
                    when {
                        req.url.startsWith("https://open.spotify.com/") -> Reply(embedWithToken("tokA"))
                        else -> Reply(searchPage(apiTrackJson("s1", "Hit")))
                    }
                }
            assertEquals(1, (spotify.searchTracks("q", 99) as Outcome.Ok).value.size)
            assertTrue(requests.any { it.url.endsWith("&limit=10") })
            spotify.searchTracks("q", 0)
            assertTrue(requests.any { it.url.endsWith("&limit=1") })
        }

    @Test
    fun retryabilityFollowsLegacyFlags() {
        assertTrue(!isSpotifyRetryable(MvError.BadResponse(SpotifyDirectError.NOT_FOUND)))
        assertTrue(!isSpotifyRetryable(MvError.BadResponse(SpotifyDirectError.NO_RESULTS)))
        assertTrue(!isSpotifyRetryable(MvError.BadResponse(SpotifyDirectError.EMPTY_QUERY)))
        assertTrue(isSpotifyRetryable(MvError.BadResponse(SpotifyDirectError.FAILED)))
        assertTrue(isSpotifyRetryable(MvError.Network(timedOut = true)))
    }
}
