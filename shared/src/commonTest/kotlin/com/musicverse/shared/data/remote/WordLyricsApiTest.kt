package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val BIN = "https://lyrics-api.binimum.org"
private const val LP1 = "https://lyricsplus.prjktla.my.id"
private const val LP2 = "https://lyricsplus.binimum.org"
private const val LP3 = "https://lyricsplus.atomix.one"
private const val BETTER = "https://lyrics-api.boidu.dev"
private const val CDN = "https://cdn.test/a.ttml"
private const val PARAMS = "title=Yuzutsu&artist=RADWIMPS&album=Alb&duration=216"
private const val BIN_METADATA = "$BIN/?track=Yuzutsu&artist=RADWIMPS&album=Alb&duration=216"
private const val BIN_ISRC = "$BIN/?isrc=USRC17607839"
private const val TTML = "<tt><body/></tt>"

private const val LYRICSPLUS_BODY =
    """{"type":"Word","lyrics":[{"time":1000,"duration":900,"text":"hi",""" +
        """"syllabus":[{"time":1000,"duration":900,"text":"hi"}]}]}"""
private const val BIN_RESULTS_CDN = """{"results":[{"lyricsUrl":"$CDN"}]}"""
private const val NO_RESULTS = """{"results":[]}"""

private val NOT_FOUND = Reply("{}", HttpStatusCode.NotFound)
private val SERVER_ERROR = Reply("oops", HttpStatusCode.InternalServerError)

private fun query(
    title: String = "Yuzutsu",
    album: String? = "Alb",
    isrc: String? = "usrc17607839",
    duration: Double? = 215.5,
) = WordLyricsQuery(title = title, artist = "RADWIMPS", album = album, isrc = isrc, durationSeconds = duration)

class WordLyricsApiTest {
    private fun <T> value(result: AppResult<T>): T = assertIs<Outcome.Ok<T>>(result).value

    private fun error(result: AppResult<*>): MvError = assertIs<Outcome.Err<MvError>>(result).error

    // ---- LyricsPlus ----

    @Test
    fun lyricsPlusUsesFirstMirrorAndReadsLines() =
        runTest {
            val requests = mutableListOf<String>()
            val api = WordLyricsApi(fakeApiHttp(requests) { Reply(LYRICSPLUS_BODY) })

            val lines = assertNotNull(value(api.lyricsPlusLines(query())))

            assertEquals(listOf("$LP1/v2/lyrics/get?$PARAMS"), requests)
            assertEquals(1, lines.size)
            assertEquals(1000.0, lines[0].timeMs)
            assertEquals("hi", lines[0].syllabus.single().text)
        }

    @Test
    fun lyricsPlusFallsBackToNextMirrorOnHttpError() =
        runTest {
            val requests = mutableListOf<String>()
            val api =
                WordLyricsApi(
                    fakeApiHttp(requests) { url -> if (url.startsWith(LP1)) SERVER_ERROR else Reply(LYRICSPLUS_BODY) },
                )

            assertNotNull(value(api.lyricsPlusLines(query())))

            assertEquals(listOf("$LP1/v2/lyrics/get?$PARAMS", "$LP2/v2/lyrics/get?$PARAMS"), requests)
        }

    @Test
    fun lyricsPlusFallsBackToNextMirrorOnNonJsonBody() =
        runTest {
            val requests = mutableListOf<String>()
            val api =
                WordLyricsApi(
                    fakeApiHttp(requests) { url ->
                        if (url.startsWith(LP1)) Reply("<html>") else Reply(LYRICSPLUS_BODY)
                    },
                )

            assertNotNull(value(api.lyricsPlusLines(query())))

            assertEquals(2, requests.size)
        }

    @Test
    fun lyricsPlusNotFoundStopsWithoutTryingOtherMirrors() =
        runTest {
            val requests = mutableListOf<String>()
            val api = WordLyricsApi(fakeApiHttp(requests) { NOT_FOUND })

            assertNull(value(api.lyricsPlusLines(query())))

            assertEquals(1, requests.size)
        }

    @Test
    fun lyricsPlusJsonNullBodyCountsAsNotFound() =
        runTest {
            val requests = mutableListOf<String>()
            val api = WordLyricsApi(fakeApiHttp(requests) { Reply("null") })

            assertNull(value(api.lyricsPlusLines(query())))

            assertEquals(1, requests.size)
        }

    @Test
    fun lyricsPlusFirstSuccessfulMirrorWinsEvenWithoutLyrics() =
        runTest {
            val requests = mutableListOf<String>()
            val api = WordLyricsApi(fakeApiHttp(requests) { Reply("""{"nothing":1}""") })

            assertNull(value(api.lyricsPlusLines(query())))

            assertEquals(1, requests.size)
        }

    @Test
    fun lyricsPlusAllMirrorsFailingReturnsFirstError() =
        runTest {
            val requests = mutableListOf<String>()
            val api =
                WordLyricsApi(
                    fakeApiHttp(requests) { url ->
                        if (url.startsWith(LP1)) Reply("bad", HttpStatusCode.BadGateway) else SERVER_ERROR
                    },
                )

            val result = api.lyricsPlusLines(query())

            assertEquals(MvError.BadResponse("http_502"), error(result))
            assertEquals(3, requests.size)
            assertEquals(listOf(LP1, LP2, LP3), requests.map { it.substringBefore("/v2") })
        }

    @Test
    fun lyricsPlusCustomMirrorsAreTrimmedAndBlankOnesDropped() =
        runTest {
            val requests = mutableListOf<String>()
            val api =
                WordLyricsApi(
                    fakeApiHttp(requests) { NOT_FOUND },
                    lyricsPlusMirrors = listOf("  https://m.test/ ", "", "   "),
                )

            value(api.lyricsPlusLines(query()))

            assertEquals(listOf("https://m.test/v2/lyrics/get?$PARAMS"), requests)
        }

    @Test
    fun lyricsPlusWithoutMirrorsIsUnsupportedAndSendsNothing() =
        runTest {
            val requests = mutableListOf<String>()
            val api = WordLyricsApi(fakeApiHttp(requests) { NOT_FOUND }, lyricsPlusMirrors = emptyList())

            assertEquals(MvError.Unsupported, error(api.lyricsPlusLines(query())))

            assertEquals(emptyList(), requests)
        }

    // ---- BetterLyrics ----

    @Test
    fun betterLyricsReturnsTtmlFromField() =
        runTest {
            val requests = mutableListOf<String>()
            val api = WordLyricsApi(fakeApiHttp(requests) { Reply("""{"ttml":"$TTML"}""") })

            assertEquals(TTML, value(api.betterLyricsTtml(query())))

            assertEquals(listOf("$BETTER/getLyrics?s=Yuzutsu&a=RADWIMPS&al=Alb&d=216"), requests)
        }

    @Test
    fun betterLyricsNotFoundOrUnusableBodyIsNull() =
        runTest {
            assertNull(value(WordLyricsApi(fakeApiHttp { NOT_FOUND }).betterLyricsTtml(query())))
            assertNull(value(WordLyricsApi(fakeApiHttp { Reply("""{"x":1}""") }).betterLyricsTtml(query())))
            assertNull(value(WordLyricsApi(fakeApiHttp { Reply("""{"ttml":"no tag"}""") }).betterLyricsTtml(query())))
        }

    @Test
    fun betterLyricsServerErrorAndNonJsonAreErrors() =
        runTest {
            assertEquals(
                MvError.BadResponse("http_500"),
                error(WordLyricsApi(fakeApiHttp { SERVER_ERROR }).betterLyricsTtml(query())),
            )
            assertEquals(
                MvError.BadResponse("not_json"),
                error(WordLyricsApi(fakeApiHttp { Reply("<html>") }).betterLyricsTtml(query())),
            )
        }

    @Test
    fun betterLyricsBlankBaseIsUnsupported() =
        runTest {
            val requests = mutableListOf<String>()
            val api = WordLyricsApi(fakeApiHttp(requests) { NOT_FOUND }, betterLyricsBaseUrl = "  ")

            assertEquals(MvError.Unsupported, error(api.betterLyricsTtml(query())))

            assertEquals(emptyList(), requests)
        }

    // ---- Binimum ----

    @Test
    fun binimumSearchesByIsrcThenDownloadsTtmlAsText() =
        runTest {
            val requests = mutableListOf<String>()
            val api =
                WordLyricsApi(
                    fakeApiHttp(requests) { url ->
                        when {
                            url == BIN_ISRC -> Reply(BIN_RESULTS_CDN)
                            url == CDN -> Reply(TTML)
                            else -> SERVER_ERROR
                        }
                    },
                )

            assertEquals(TTML, value(api.binimumTtml(query())))

            assertEquals(listOf(BIN_ISRC, CDN), requests)
        }

    @Test
    fun binimumSkipsIsrcSearchWhenIsrcIsInvalid() =
        runTest {
            val requests = mutableListOf<String>()
            val api =
                WordLyricsApi(
                    fakeApiHttp(requests) { url -> if (url == CDN) Reply(TTML) else Reply(BIN_RESULTS_CDN) },
                )

            assertEquals(TTML, value(api.binimumTtml(query(isrc = "not-an-isrc"))))

            assertEquals(listOf(BIN_METADATA, CDN), requests)
        }

    @Test
    fun binimumFallsThroughToMetadataSearchWhenIsrcHasNoResults() =
        runTest {
            val requests = mutableListOf<String>()
            val api =
                WordLyricsApi(
                    fakeApiHttp(requests) { url ->
                        when (url) {
                            BIN_ISRC -> Reply(NO_RESULTS)
                            BIN_METADATA -> Reply(BIN_RESULTS_CDN)
                            else -> Reply(TTML)
                        }
                    },
                )

            assertEquals(TTML, value(api.binimumTtml(query())))

            assertEquals(listOf(BIN_ISRC, BIN_METADATA, CDN), requests)
        }

    @Test
    fun binimumFallsThroughWhenIsrcSearchFails() =
        runTest {
            val requests = mutableListOf<String>()
            val api =
                WordLyricsApi(
                    fakeApiHttp(requests) { url ->
                        when (url) {
                            BIN_ISRC -> SERVER_ERROR
                            BIN_METADATA -> Reply(BIN_RESULTS_CDN)
                            else -> Reply(TTML)
                        }
                    },
                )

            assertEquals(TTML, value(api.binimumTtml(query())))

            assertEquals(listOf(BIN_ISRC, BIN_METADATA, CDN), requests)
        }

    @Test
    fun binimumIgnoresHttpUrlsAndUsesNextHttpsResult() =
        runTest {
            val requests = mutableListOf<String>()
            val results = """{"results":[{"lyricsUrl":"http://x.test/a"},{"lyricsUrl":"$CDN"}]}"""
            val api =
                WordLyricsApi(
                    fakeApiHttp(requests) { url -> if (url == CDN) Reply(TTML) else Reply(results) },
                )

            assertEquals(TTML, value(api.binimumTtml(query(isrc = null))))

            assertEquals(listOf(BIN_METADATA, CDN), requests)
        }

    @Test
    fun binimumFailedDownloadReturnsErrorAndStopsSearching() =
        runTest {
            val requests = mutableListOf<String>()
            val api =
                WordLyricsApi(
                    fakeApiHttp(requests) { url -> if (url == CDN) SERVER_ERROR else Reply(BIN_RESULTS_CDN) },
                )

            assertEquals(MvError.BadResponse("http_500"), error(api.binimumTtml(query())))

            // Legacy: unduhan dari hasil pertama yang lolos adalah kata akhir; pencarian metadata tidak dicoba.
            assertEquals(listOf(BIN_ISRC, CDN), requests)
        }

    @Test
    fun binimumEmptyDownloadIsNull() =
        runTest {
            val api =
                WordLyricsApi(fakeApiHttp { url -> if (url == CDN) Reply("") else Reply(BIN_RESULTS_CDN) })

            assertNull(value(api.binimumTtml(query())))
        }

    @Test
    fun binimumNothingFoundIsNullWhenNoRequestFailed() =
        runTest {
            val requests = mutableListOf<String>()
            val api = WordLyricsApi(fakeApiHttp(requests) { if (it == BIN_ISRC) NOT_FOUND else Reply(NO_RESULTS) })

            assertNull(value(api.binimumTtml(query())))

            assertEquals(listOf(BIN_ISRC, BIN_METADATA), requests)
        }

    @Test
    fun binimumAllSearchesFailingReturnsFirstError() =
        runTest {
            val api =
                WordLyricsApi(
                    fakeApiHttp { url ->
                        if (url == BIN_ISRC) Reply("x", HttpStatusCode.BadGateway) else SERVER_ERROR
                    },
                )

            assertEquals(MvError.BadResponse("http_502"), error(api.binimumTtml(query())))
        }

    @Test
    fun binimumBlankBaseIsUnsupported() =
        runTest {
            val api = WordLyricsApi(fakeApiHttp { NOT_FOUND }, binimumBaseUrl = "")

            assertEquals(MvError.Unsupported, error(api.binimumTtml(query())))
        }

    // ---- Parameter bersama ----

    @Test
    fun emptyTitleSendsNothingToAnyProvider() =
        runTest {
            val requests = mutableListOf<String>()
            val api = WordLyricsApi(fakeApiHttp(requests) { Reply(LYRICSPLUS_BODY) })

            assertNull(value(api.lyricsPlusLines(query(title = ""))))
            assertNull(value(api.betterLyricsTtml(query(title = ""))))
            assertNull(value(api.binimumTtml(query(title = ""))))

            assertEquals(emptyList(), requests)
        }

    @Test
    fun emptyAlbumAndZeroDurationAreOmitted() =
        runTest {
            val requests = mutableListOf<String>()
            val api = WordLyricsApi(fakeApiHttp(requests) { NOT_FOUND })
            val q = query(album = "", isrc = null, duration = 0.0)

            api.lyricsPlusLines(q)
            api.betterLyricsTtml(q)
            api.binimumTtml(q)

            assertEquals(
                listOf(
                    "$LP1/v2/lyrics/get?title=Yuzutsu&artist=RADWIMPS",
                    "$BETTER/getLyrics?s=Yuzutsu&a=RADWIMPS",
                    "$BIN/?track=Yuzutsu&artist=RADWIMPS",
                ),
                requests,
            )
        }

    @Test
    fun nullNanAndInfiniteDurationAreOmitted() =
        runTest {
            val requests = mutableListOf<String>()
            val api = WordLyricsApi(fakeApiHttp(requests) { NOT_FOUND })

            for (duration in listOf(null, Double.NaN, Double.POSITIVE_INFINITY)) {
                api.betterLyricsTtml(query(album = null, duration = duration))
            }

            assertEquals(List(3) { "$BETTER/getLyrics?s=Yuzutsu&a=RADWIMPS" }, requests)
        }

    @Test
    fun durationIsRoundedHalfUp() =
        runTest {
            val requests = mutableListOf<String>()
            val api = WordLyricsApi(fakeApiHttp(requests) { NOT_FOUND })

            api.betterLyricsTtml(query(album = null, duration = 215.4))
            api.betterLyricsTtml(query(album = null, duration = 215.5))

            assertEquals(listOf("215", "216"), requests.map { it.substringAfter("&d=") })
        }

    @Test
    fun queryValuesArePercentEncodedAsUtf8() =
        runTest {
            val requests = mutableListOf<String>()
            val api = WordLyricsApi(fakeApiHttp(requests) { NOT_FOUND })

            api.lyricsPlusLines(WordLyricsQuery(title = "Ado & Co", artist = "あ", durationSeconds = null))

            assertEquals(listOf("$LP1/v2/lyrics/get?title=Ado%20%26%20Co&artist=%E3%81%82"), requests)
        }

    @Test
    fun budgetMatchesLegacyConstants() {
        assertEquals(4_000L, WORD_LYRICS_TIMEOUTS.perRequestMs)
        assertEquals(7_000L, WORD_LYRICS_TIMEOUTS.totalMs)
    }
}
