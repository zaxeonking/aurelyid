package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.catalog.NewAlbumHit
import com.musicverse.shared.domain.catalog.PlaylistHit
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val DZ = "https://api.deezer.com"

private fun tracksJson(
    from: Int,
    count: Int,
): Array<String> = (from until from + count).map { deezerTrackJson(it, "Lagu $it") }.toTypedArray()

private fun playlistsBody(vararg ids: Int): String =
    dataBody(*ids.map { """{"id":$it,"title":"P$it"}""" }.toTypedArray())

class DeezerApiExtrasTest {
    private fun api(
        requests: MutableList<String> = mutableListOf(),
        handler: (String) -> Reply,
    ) = DeezerApi(fakeApiHttp(requests, handler))

    private fun <T> value(result: AppResult<T>): T = assertIs<Outcome.Ok<T>>(result).value

    /* ---------- playlist, rilis baru ---------- */

    @Test
    fun chartPlaylistsBuildsUrlAndMapsRows() =
        runTest {
            val body =
                dataBody(
                    """{"id":1,"title":"Hits","picture_big":"https://img.test/b.jpg",
                    "picture_medium":"https://img.test/m.jpg","picture_xl":"https://img.test/x.jpg",
                    "nb_tracks":42,"user":{"name":"Deezer"}}""",
                    """{"id":2,"title":"NoPics","creator":{"name":"Kreator"},"description":"  Santai  "}""",
                    """{"id":0,"title":"IdNol"}""",
                    """{"id":3}""",
                    """{"title":"TanpaId"}""",
                )
            val requests = mutableListOf<String>()
            val hits: List<PlaylistHit> = value(api(requests) { Reply(body) }.chartPlaylists())

            assertEquals(listOf("$DZ/chart/0/playlists?limit=12"), requests)
            assertEquals(
                PlaylistHit("1", "Hits", "https://img.test/b.jpg", "https://img.test/x.jpg", 42, "Deezer", null),
                hits[0],
            )
            assertEquals(PlaylistHit("2", "NoPics", null, null, 0, "Kreator", "Santai"), hits[1])
            assertEquals(2, hits.size)
        }

    @Test
    fun searchPlaylistsEncodesQueryAndBlankMakesNoRequest() =
        runTest {
            val requests = mutableListOf<String>()
            val client = api(requests) { Reply(playlistsBody(4)) }
            assertEquals(listOf("4"), value(client.searchPlaylists("  lo fi & chill ")).map { it.id })
            assertEquals(listOf("$DZ/search/playlist?q=lo%20fi%20%26%20chill&limit=2"), requests)
            assertEquals(Outcome.Ok(emptyList<PlaylistHit>()), client.searchPlaylists(" \u00A0 "))
            client.searchPlaylists("a", limit = 5)
            assertEquals("$DZ/search/playlist?q=a&limit=5", requests.last())
            assertEquals(2, requests.size)
        }

    @Test
    fun playlistDetailMapsPlaylistAndTracks() =
        runTest {
            val rows = listOf(deezerTrackJson(1, "A"), """{"id":2}""", deezerTrackJson(3, "C"))
            val body =
                """{"id":5,"title":"Daftar","description":" Desk ","nb_tracks":3,"picture_xl":"https://img.test/x.jpg",
                "user":{"name":"U"},"tracks":{"data":[${rows.joinToString(",")}]}}"""
            val requests = mutableListOf<String>()
            val detail = assertNotNull(value(api(requests) { Reply(body) }.playlistDetail("5")))

            assertEquals(listOf("$DZ/playlist/5"), requests)
            assertEquals("Desk", detail.playlist.description)
            assertEquals("U", detail.playlist.createdBy)
            assertEquals(3, detail.playlist.trackCount)
            assertEquals(listOf("A", "C"), detail.tracks.map { it.title })
            assertEquals(listOf("dz-1", "dz-3"), detail.tracks.map { it.id.value })
        }

    @Test
    fun playlistDetailKeepsOnlyFirst100Tracks() =
        runTest {
            val body = """{"id":5,"title":"Besar","tracks":{"data":[${tracksJson(1, 120).joinToString(",")}]}}"""
            val detail = assertNotNull(value(api { Reply(body) }.playlistDetail("5")))
            assertEquals(100, detail.tracks.size)
            assertEquals("Lagu 100", detail.tracks.last().title)
        }

    @Test
    fun playlistDetailNullForNonPlaylistBodiesAndEncodesId() =
        runTest {
            val requests = mutableListOf<String>()
            assertNull(value(api(requests) { Reply("[]") }.playlistDetail("a/b")))
            assertEquals(listOf("$DZ/playlist/a%2Fb"), requests)
            assertNull(value(api { Reply("""{"id":5}""") }.playlistDetail("5")))
            assertNull(value(api { Reply("\"teks\"") }.playlistDetail("5")))
        }

    @Test
    fun playlistDetailErrorsAreMapped() =
        runTest {
            assertEquals(
                Outcome.Err(MvError.BadResponse("provider_error")),
                api { Reply("""{"error":{"code":800}}""") }.playlistDetail("5"),
            )
            assertEquals(Outcome.Err(MvError.BadResponse("null_body")), api { Reply("null") }.playlistDetail("5"))
            assertEquals(Outcome.Err(MvError.BadResponse("not_json")), api { Reply("<html>") }.playlistDetail("5"))
            assertEquals(
                Outcome.Err(MvError.BadResponse("http_503")),
                api { Reply("{}", HttpStatusCode.ServiceUnavailable) }.playlistDetail("5"),
            )
        }

    @Test
    fun newReleasesBuildsUrlAndMapsRows() =
        runTest {
            val body =
                dataBody(
                    """{"id":9,"title":"Baru","cover_big":"https://img.test/b.jpg",
                    "cover_medium":"https://img.test/m.jpg","artist":{"name":"Ar"}}""",
                    """{"id":10,"title":"Kecil","cover_medium":"https://img.test/m2.jpg"}""",
                    """{"id":0,"title":"Nol"}""",
                    """{"id":11}""",
                )
            val requests = mutableListOf<String>()
            val out: List<NewAlbumHit> = value(api(requests) { Reply(body) }.newReleases())

            assertEquals(listOf("$DZ/editorial/0/releases?limit=16"), requests)
            assertEquals(
                listOf(
                    NewAlbumHit("9", "Baru", "Ar", "https://img.test/b.jpg"),
                    NewAlbumHit("10", "Kecil", "", "https://img.test/m2.jpg"),
                ),
                out,
            )
        }

    /* ---------- mood (bertahap) ---------- */

    private class MoodRoutes(
        val playlists: Reply,
        val tracksById: Map<Int, Reply> = emptyMap(),
        val search: Reply = Reply(dataBody()),
    ) {
        fun reply(url: String): Reply =
            when {
                "$DZ/search/playlist?" in url -> playlists
                "$DZ/playlist/" in url -> {
                    val id = url.substringAfter("/playlist/").substringBefore("/").toInt()
                    tracksById.getValue(id)
                }
                "$DZ/search?" in url -> search
                else -> Reply("{}", HttpStatusCode.NotFound)
            }
    }

    private fun moodApi(
        routes: MoodRoutes,
        requests: MutableList<String>,
    ) = api(requests) { routes.reply(it) }

    @Test
    fun moodUsesFirstPlaylistWithAtLeastTenTracks() =
        runTest {
            val routes = MoodRoutes(Reply(playlistsBody(11, 12)), mapOf(11 to Reply(dataBody(*tracksJson(1, 12)))))
            val requests = mutableListOf<String>()
            val tracks = value(moodApi(routes, requests).moodTracks("sedih banget"))

            assertEquals(12, tracks.size)
            assertEquals(
                listOf(
                    "$DZ/search/playlist?q=sedih%20banget&limit=3",
                    "$DZ/playlist/11/tracks?limit=50",
                ),
                requests,
            )
        }

    @Test
    fun moodCountsOnlyTracksWithTitlesAndSkipsToNextPlaylist() =
        runTest {
            val ninePlusUntitled = dataBody(*tracksJson(1, 9), """{"id":90}""", """{"id":91}""", """{"id":92}""")
            val routes =
                MoodRoutes(
                    Reply(playlistsBody(1, 2, 3)),
                    mapOf(1 to Reply(ninePlusUntitled), 2 to Reply(dataBody(*tracksJson(100, 10)))),
                )
            val requests = mutableListOf<String>()
            val tracks = value(moodApi(routes, requests).moodTracks("santai", limit = 20))

            assertEquals(10, tracks.size)
            assertEquals("Lagu 100", tracks.first().title)
            assertEquals(
                listOf(
                    "$DZ/search/playlist?q=santai&limit=3",
                    "$DZ/playlist/1/tracks?limit=20",
                    "$DZ/playlist/2/tracks?limit=20",
                ),
                requests,
            )
        }

    @Test
    fun moodFallsBackToTrackSearchWhenNoPlaylistIsBigEnough() =
        runTest {
            val small = Reply(dataBody(*tracksJson(1, 2)))
            val routes =
                MoodRoutes(
                    Reply(playlistsBody(1, 2, 3)),
                    mapOf(1 to small, 2 to small, 3 to small),
                    Reply(dataBody(deezerTrackJson(50, "Hasil Cari"))),
                )
            val requests = mutableListOf<String>()
            val tracks = value(moodApi(routes, requests).moodTracks(" a b "))

            assertEquals(listOf("Hasil Cari"), tracks.map { it.title })
            assertEquals(5, requests.size)
            // kata kunci tidak dipangkas (legacy)
            assertEquals("$DZ/search/playlist?q=%20a%20b%20&limit=3", requests.first())
            assertEquals("$DZ/search?q=%20a%20b%20&limit=50", requests.last())
        }

    @Test
    fun moodWithoutPlaylistsOrIdsGoesStraightToSearch() =
        runTest {
            val requests = mutableListOf<String>()
            val routes =
                MoodRoutes(
                    Reply("""{"data":[{"id":0,"title":"Nol"},{"title":"TanpaId"}]}"""),
                    search = Reply(dataBody(deezerTrackJson(7, "Cari"))),
                )
            val tracks = value(moodApi(routes, requests).moodTracks("x"))
            assertEquals(listOf("Cari"), tracks.map { it.title })
            assertEquals(2, requests.size)
        }

    @Test
    fun moodFailureOfAnyRequestFailsWholeCallWithoutFallback() =
        runTest {
            val routes =
                MoodRoutes(
                    Reply(playlistsBody(1, 2)),
                    mapOf(
                        1 to Reply(dataBody(*tracksJson(1, 2))),
                        2 to Reply("{}", HttpStatusCode.InternalServerError),
                    ),
                )
            val requests = mutableListOf<String>()
            val result = moodApi(routes, requests).moodTracks("x")
            assertEquals(Outcome.Err(MvError.BadResponse("http_500")), result)
            assertEquals(3, requests.size)
        }

    @Test
    fun moodFirstRequestErrorIsReturned() =
        runTest {
            val result = api { Reply("""{"error":{"code":4}}""") }.moodTracks("x")
            assertEquals(Outcome.Err(MvError.BadResponse("provider_error")), result)
        }

    /* ---------- radio dengan id, seed, ISRC, BPM, genre album ---------- */

    @Test
    fun artistRadioCandidatesCarryDeezerIds() =
        runTest {
            val body =
                dataBody(
                    """{"id":7,"title":"A","artist":{"id":70,"name":"P"},"album":{"id":700,"title":"AL"}}""",
                    """{"title":"TanpaId"}""",
                    """{"id":0,"title":"Nol"}""",
                    """{"id":8}""",
                    "\"teks\"",
                )
            val requests = mutableListOf<String>()
            val out = value(api(requests) { Reply(body) }.artistRadioCandidates("70"))

            assertEquals(listOf("$DZ/artist/70/radio?limit=60"), requests)
            assertEquals(listOf("dz-7", "dz-0", "dz-0"), out.map { it.track.id.value })
            assertEquals(listOf("7", null, null), out.map { it.deezerTrackId })
            assertEquals(listOf("700", null, null), out.map { it.albumId })
            assertEquals("P", out[0].track.artistText)
        }

    @Test
    fun seedLookupBuildsQuotedQueryAndStripsDoubleQuotes() =
        runTest {
            val body =
                dataBody(
                    """{"id":5,"title":"T","duration":200,"artist":{"id":50,"name":"Ar"},"album":{"id":500}}""",
                    """{"id":0,"title":"Z"}""",
                )
            val requests = mutableListOf<String>()
            val rows = value(api(requests) { Reply(body) }.seedLookup("He said \"hi\"", "A\"B"))

            assertEquals(
                listOf("$DZ/search?q=artist%3A%22AB%22%20track%3A%22He%20said%20hi%22&limit=5"),
                requests,
            )
            assertEquals(2, rows.size)
            assertEquals("5", rows[0].deezerTrackId)
            assertEquals("50", rows[0].artistId)
            assertEquals("500", rows[0].albumId)
            assertEquals("Ar", rows[0].artistName)
            assertEquals(200.0, rows[0].durationSeconds)
            assertNull(rows[1].deezerTrackId)
            assertNull(rows[1].durationSeconds)
        }

    @Test
    fun trackIdLookupUsesLimitEightAndSameQueryShape() =
        runTest {
            val requests = mutableListOf<String>()
            val rows = value(api(requests) { Reply(dataBody()) }.trackIdLookup("Judul", "Artis"))
            assertEquals(emptyList(), rows)
            assertEquals(listOf("$DZ/search?q=artist%3A%22Artis%22%20track%3A%22Judul%22&limit=8"), requests)
        }

    @Test
    fun albumGenreIdsKeepsOnlyPositiveNumbers() =
        runTest {
            val body = """{"id":700,"genres":{"data":[{"id":113,"name":"Dance"},{"id":0},{"id":"5"},{"id":116.0}]}}"""
            val requests = mutableListOf<String>()
            assertEquals(listOf(113L, 116L), value(api(requests) { Reply(body) }.albumGenreIds("700")))
            assertEquals(listOf("$DZ/album/700"), requests)
            assertEquals(emptyList(), value(api { Reply("""{"id":1}""") }.albumGenreIds("1")))
            assertEquals(emptyList(), value(api { Reply("[]") }.albumGenreIds("1")))
        }

    @Test
    fun albumGenreIdsProviderErrorIsBadResponse() =
        runTest {
            val result = api { Reply("""{"error":{"code":800}}""") }.albumGenreIds("1")
            assertEquals(Outcome.Err(MvError.BadResponse("provider_error")), result)
        }

    @Test
    fun trackTempoReturnsBpmOrNull() =
        runTest {
            val requests = mutableListOf<String>()
            assertEquals(123.4, value(api(requests) { Reply("""{"id":55,"bpm":123.4}""") }.trackTempo("55")))
            assertEquals(listOf("$DZ/track/55"), requests)
            assertNull(value(api { Reply("""{"bpm":0}""") }.trackTempo("55")))
            assertNull(value(api { Reply("""{"bpm":"120"}""") }.trackTempo("55")))
            assertNull(value(api { Reply("{}") }.trackTempo("55")))
            assertNull(value(api { Reply("[]") }.trackTempo("55")))
        }

    @Test
    fun trackIsrcIsTrimmedUppercasedOrNull() =
        runTest {
            assertEquals("USABC1234567", value(api { Reply("""{"isrc":" usabc1234567 "}""") }.trackIsrc("55")))
            assertNull(value(api { Reply("""{"isrc":"  "}""") }.trackIsrc("55")))
            assertNull(value(api { Reply("""{"isrc":12345}""") }.trackIsrc("55")))
            assertNull(value(api { Reply("{}") }.trackIsrc("55")))
        }

    @Test
    fun trackDetailErrorsAreMapped() =
        runTest {
            assertEquals(Outcome.Err(MvError.BadResponse("null_body")), api { Reply("null") }.trackTempo("1"))
            assertEquals(Outcome.Err(MvError.BadResponse("not_json")), api { Reply("<html>") }.trackIsrc("1"))
            assertEquals(
                Outcome.Err(MvError.BadResponse("provider_error")),
                api { Reply("""{"error":"quota"}""") }.trackIsrc("1"),
            )
            assertEquals(
                Outcome.Err(MvError.BadResponse("http_404")),
                api { Reply("{}", HttpStatusCode.NotFound) }.trackTempo("1"),
            )
        }
}
