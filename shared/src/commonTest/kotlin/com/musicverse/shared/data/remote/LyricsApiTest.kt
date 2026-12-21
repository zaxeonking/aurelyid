package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.LyricsRecordDto
import com.musicverse.shared.data.dto.LyricsSource
import com.musicverse.shared.data.dto.NeteaseSongDto
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val LRCLIB = "https://lrclib.net/api"
private const val NETEASE = "https://music.163.com"

private val NOT_FOUND = Reply("{\"code\":404}", HttpStatusCode.NotFound)
private val SERVER_ERROR = Reply("oops", HttpStatusCode.InternalServerError)

private fun query(
    title: String = "Yuzutsu",
    artists: String = "RADWIMPS",
    primary: String = artists,
    album: String? = "Alb",
    duration: Double? = 215.5,
) = LyricsQuery(title, title, artists, primary, album, duration)

private fun lrclibJson(
    name: String,
    synced: String? = "[00:01.00]x",
): String =
    "{\"trackName\":\"$name\",\"artistName\":\"A\",\"duration\":200," +
        "\"instrumental\":false,\"plainLyrics\":null,\"syncedLyrics\":" +
        (if (synced == null) "null" else "\"$synced\"") + "}"

class LyricsApiTest {
    private fun <T> value(result: AppResult<T>): T = assertIs<Outcome.Ok<T>>(result).value

    private fun error(result: AppResult<*>): MvError = assertIs<Outcome.Err<MvError>>(result).error

    // ---- LRCLIB ----

    @Test
    fun lrclibSendsThreeRequestsAndCollectsExactFirst() =
        runTest {
            val requests = mutableListOf<String>()
            val api =
                LyricsApi(
                    fakeApiHttp(requests) { url ->
                        when {
                            url.startsWith("$LRCLIB/get") -> Reply(lrclibJson("Exact"))
                            url.endsWith("artist_name=RADWIMPS") && "/search?track_name" in url ->
                                Reply("[${lrclibJson("S1")},${lrclibJson("S2")}]")
                            else -> Reply("[]")
                        }
                    },
                )

            val records = value(api.lrclibRecords(query()))

            assertEquals(
                listOf(
                    "$LRCLIB/get?track_name=Yuzutsu&artist_name=RADWIMPS&album_name=Alb&duration=216",
                    "$LRCLIB/search?q=Yuzutsu%20RADWIMPS",
                    "$LRCLIB/search?track_name=Yuzutsu&artist_name=RADWIMPS",
                ),
                requests.sorted(),
            )
            assertEquals(listOf("Exact", "S1", "S2"), records.map { it.trackName })
            assertEquals(LyricsSource.Lrclib, records.first().source)
        }

    @Test
    fun lrclibOmitsEmptyAlbumDurationAndArtist() =
        runTest {
            val requests = mutableListOf<String>()
            val api = LyricsApi(fakeApiHttp(requests) { Reply("[]") })

            value(api.lrclibRecords(query(title = "T", artists = "A", primary = "", album = "", duration = 0.0)))

            assertEquals(
                listOf(
                    "$LRCLIB/get?track_name=T&artist_name=A",
                    "$LRCLIB/search?q=T",
                    "$LRCLIB/search?track_name=T",
                ),
                requests.sorted(),
            )
        }

    @Test
    fun lrclibRoundsDurationHalfUp() =
        runTest {
            val seen = mutableListOf<String>()
            val api = LyricsApi(fakeApiHttp(seen) { Reply("[]") })
            for ((seconds, expected) in listOf(200.5 to "201", 200.4 to "200", 0.4 to "0", 0.5 to "1")) {
                seen.clear()
                value(api.lrclibRecords(query(duration = seconds)))
                val exact = seen.single { it.startsWith("$LRCLIB/get") }
                assertEquals("&duration=$expected", exact.substring(exact.indexOf("&duration=")), "$seconds")
            }
        }

    @Test
    fun lrclibNotFoundIsEmptyNotError() =
        runTest {
            val api = LyricsApi(fakeApiHttp { NOT_FOUND })
            assertEquals(emptyList(), value(api.lrclibRecords(query())))
        }

    @Test
    fun lrclibIgnoresFailedRequestsWhenSomeRecordExists() =
        runTest {
            val api =
                LyricsApi(
                    fakeApiHttp { url ->
                        if (url.startsWith("$LRCLIB/get")) SERVER_ERROR else Reply("[${lrclibJson("S1")}]")
                    },
                )
            assertEquals(listOf("S1", "S1"), value(api.lrclibRecords(query())).map { it.trackName })
        }

    @Test
    fun lrclibReturnsFirstErrorInRequestOrderWhenNoRecords() =
        runTest {
            val api =
                LyricsApi(
                    fakeApiHttp { url ->
                        when {
                            url.startsWith("$LRCLIB/get") -> Reply("", HttpStatusCode.BadGateway)
                            "q=" in url -> Reply("", HttpStatusCode.ServiceUnavailable)
                            else -> SERVER_ERROR
                        }
                    },
                )
            assertEquals(MvError.BadResponse("http_502"), error(api.lrclibRecords(query())))
        }

    @Test
    fun lrclibArrayFromGetCountsAsAnEmptyRecordLikeLegacy() =
        runTest {
            val api =
                LyricsApi(fakeApiHttp { url -> if (url.startsWith("$LRCLIB/get")) Reply("[]") else SERVER_ERROR })
            val records = value(api.lrclibRecords(query()))
            assertEquals(listOf(LyricsRecordDto("", "", null, false, null, null, LyricsSource.Lrclib)), records)
        }

    @Test
    fun lrclibNotJsonAndNetworkFailures() =
        runTest {
            val notJson = LyricsApi(fakeApiHttp { Reply("<html>") })
            assertEquals(MvError.BadResponse("not_json"), error(notJson.lrclibRecords(query())))
            val offline = LyricsApi(fakeApiHttp { throw IllegalStateException("down") })
            assertEquals(MvError.Network(timedOut = false), error(offline.lrclibRecords(query())))
        }

    // ---- NetEase ----

    private fun song(
        id: Int,
        name: String = "Yuzutsu",
    ) = "{\"id\":$id,\"name\":\"$name\",\"artists\":[{\"name\":\"RADWIMPS\"}],\"duration\":215000}"

    private val searchBody =
        "{\"result\":{\"songs\":[${song(1)},${song(2)},${song(3)},${song(4)},${song(9, "Other")}]}}"

    @Test
    fun neteaseSearchUsesJoinedTermAndParsesSongs() =
        runTest {
            val requests = mutableListOf<String>()
            val api = LyricsApi(fakeApiHttp(requests) { Reply(searchBody) })

            val songs = value(api.searchNetease("Yuzutsu", "RADWIMPS"))

            assertEquals(
                listOf("$NETEASE/api/search/get?s=Yuzutsu%20RADWIMPS&type=1&limit=8&offset=0"),
                requests,
            )
            assertEquals(NeteaseSongDto("1", "Yuzutsu", "RADWIMPS", 215.0), songs.first())
            assertEquals(5, songs.size)
        }

    @Test
    fun neteaseSearchWithoutArtistTrimsTermAndNotFoundIsEmpty() =
        runTest {
            val requests = mutableListOf<String>()
            val api = LyricsApi(fakeApiHttp(requests) { NOT_FOUND })

            assertEquals(emptyList(), value(api.searchNetease("Solo", "")))
            assertEquals(listOf("$NETEASE/api/search/get?s=Solo&type=1&limit=8&offset=0"), requests)
        }

    @Test
    fun neteaseRecordsFilterLimitToThreeStripCreditsAndSkipLyricsWithoutTime() =
        runTest {
            val requests = mutableListOf<String>()
            val lrc1 = "[00:00.00]作词 : 某人\\n[00:01.00]Halo\\n[00:02.00]Dunia"
            val api =
                LyricsApi(
                    fakeApiHttp(requests) { url ->
                        when {
                            "/api/search/get" in url -> Reply(searchBody)
                            "id=1&" in url -> Reply("{\"lrc\":{\"lyric\":\"$lrc1\"}}")
                            "id=2&" in url -> Reply("{\"lrc\":{\"lyric\":\"tanpa waktu\"}}")
                            else -> SERVER_ERROR
                        }
                    },
                )

            val records = value(api.neteaseRecords("Yuzutsu", "RADWIMPS") { it.name == "Yuzutsu" })

            assertEquals(
                listOf(
                    "$NETEASE/api/search/get?s=Yuzutsu%20RADWIMPS&type=1&limit=8&offset=0",
                    "$NETEASE/api/song/lyric?id=1&lv=-1&kv=-1&tv=-1",
                    "$NETEASE/api/song/lyric?id=2&lv=-1&kv=-1&tv=-1",
                    "$NETEASE/api/song/lyric?id=3&lv=-1&kv=-1&tv=-1",
                ),
                requests.sorted(),
            )
            assertEquals(
                listOf(
                    LyricsRecordDto(
                        trackName = "Yuzutsu",
                        artistName = "RADWIMPS",
                        durationSeconds = 215.0,
                        instrumental = false,
                        plainLyrics = null,
                        syncedLyrics = "[00:01.00]Halo\n[00:02.00]Dunia",
                        source = LyricsSource.Netease,
                    ),
                ),
                records,
            )
        }

    @Test
    fun neteaseRecordsErrorOnlyWhenNoRecordAndSongsWereRequested() =
        runTest {
            val failing =
                LyricsApi(
                    fakeApiHttp { url ->
                        if ("/api/search/get" in url) Reply(searchBody) else Reply("", HttpStatusCode.BadGateway)
                    },
                )
            assertEquals(MvError.BadResponse("http_502"), error(failing.neteaseRecords("Y", "R") { true }))

            val noneMatch = LyricsApi(fakeApiHttp { Reply(searchBody) })
            assertEquals(emptyList(), value(noneMatch.neteaseRecords("Y", "R") { false }))
        }

    @Test
    fun neteaseSearchFailureIsReturnedDirectly() =
        runTest {
            val api = LyricsApi(fakeApiHttp { SERVER_ERROR })
            assertEquals(MvError.BadResponse("http_500"), error(api.neteaseRecords("Y", "R") { true }))
        }

    @Test
    fun neteaseBaseUrlCanBeReplacedAndTrailingSlashesAreDropped() =
        runTest {
            val requests = mutableListOf<String>()
            val api = LyricsApi(fakeApiHttp(requests) { Reply("{}") }, " https://proxy.test/netease// ")

            value(api.searchNetease("A", "B"))

            assertEquals(listOf("https://proxy.test/netease/api/search/get?s=A%20B&type=1&limit=8&offset=0"), requests)
        }

    // ---- lyrics.ovh ----

    @Test
    fun ovhBuildsPathWithoutQueryAndTrimsLyrics() =
        runTest {
            val requests = mutableListOf<String>()
            val api = LyricsApi(fakeApiHttp(requests) { Reply("{\"lyrics\":\"\\n la la \\n\"}") })

            val records = value(api.ovhRecords("Ti tle", "Art & ist"))

            assertEquals(listOf("https://api.lyrics.ovh/v1/Art%20%26%20ist/Ti%20tle"), requests)
            assertEquals(
                listOf(LyricsRecordDto("Ti tle", "Art & ist", null, false, "la la", null, LyricsSource.Ovh)),
                records,
            )
        }

    @Test
    fun ovhEmptyCases() =
        runTest {
            val requests = mutableListOf<String>()
            val noArtist = LyricsApi(fakeApiHttp(requests) { Reply("{\"lyrics\":\"x\"}") })
            assertEquals(emptyList(), value(noArtist.ovhRecords("T", "")))
            assertEquals(emptyList(), requests)

            val missing = LyricsApi(fakeApiHttp { Reply("{\"error\":\"No lyrics found\"}", HttpStatusCode.NotFound) })
            assertEquals(emptyList(), value(missing.ovhRecords("T", "A")))
            val blank = LyricsApi(fakeApiHttp { Reply("{\"lyrics\":\"  \"}") })
            assertEquals(emptyList(), value(blank.ovhRecords("T", "A")))
        }

    @Test
    fun ovhServerErrorIsReported() =
        runTest {
            val api = LyricsApi(fakeApiHttp { Reply("", HttpStatusCode.TooManyRequests) })
            assertEquals(MvError.BadResponse("http_429"), error(api.ovhRecords("T", "A")))
        }
}
