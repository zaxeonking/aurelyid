package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun ytmReply(vararg texts: String): Reply {
    val items = texts.joinToString(",") { """{"searchSuggestionRenderer":{"suggestion":{"runs":[{"text":"$it"}]}}}""" }
    return Reply("""{"contents":[{"searchSuggestionsSectionRenderer":{"contents":[$items]}}]}""")
}

private fun itunesReply(vararg titles: String) =
    Reply("""{"results":[${titles.joinToString(",") { """{"trackName":"$it","artistName":"Art"}""" }}]}""")

private fun mbReply(vararg titles: String) =
    Reply("""{"recordings":[${titles.joinToString(",") { """{"title":"$it","score":100}""" }}]}""")

class SearchSuggestionsApiTest {
    private fun api(
        requests: MutableList<YtReq> = mutableListOf(),
        endpoints: ApiEndpoints = TEST_YT_ENDPOINTS,
        handler: (YtReq) -> Reply,
    ) = SearchSuggestionsApi(fakeYoutubeHttp(requests, handler), endpoints, musicBrainzUserAgent = "TestUA/1")

    private fun route(req: YtReq): Reply =
        when {
            "music.youtube.com" in req.url -> ytmReply("alpha", "beta")
            "itunes.apple.com" in req.url -> itunesReply("gamma")
            else -> mbReply("delta")
        }

    @Test
    fun ytmSuggestionsPostsInputWithKeyHeaderAndQuery() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val result = api(requests) { ytmReply("one", "two") }.ytmSuggestions("hel", limit = 8)
            assertEquals(Outcome.Ok(listOf("one", "two")), result)
            val req = requests.single()
            assertEquals(
                "https://music.youtube.com/youtubei/v1/music/get_search_suggestions?key=$TEST_SUGGEST_KEY",
                req.url,
            )
            assertEquals(TEST_SUGGEST_KEY, req.headers["X-Goog-Api-Key"])
            assertEquals("https://music.youtube.com", req.headers["Origin"])
            val body = Json.parseToJsonElement(req.body!!).jsonObject
            assertEquals("hel", body["input"]!!.jsonPrimitive.content)
        }

    @Test
    fun ytmSuggestionsWithoutKeyIsUnsupported() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val result = api(requests, ApiEndpoints()) { ytmReply("x") }.ytmSuggestions("hel")
            assertEquals(Outcome.Err(MvError.Unsupported), result)
            assertTrue(requests.isEmpty())
        }

    @Test
    fun itunesAndMusicBrainzBuildEncodedUrlsWithRowCap() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val api = api(requests) { req -> if ("itunes" in req.url) itunesReply("T") else mbReply("M") }
            assertEquals(Outcome.Ok(listOf("T Art")), api.itunesSuggestions("a b&c", limit = 8))
            assertEquals(Outcome.Ok(listOf("M")), api.musicBrainzSuggestions("Hello: (Live)", limit = 10))
            assertEquals(
                "https://itunes.apple.com/search?term=a%20b%26c&media=music&entity=song&limit=24",
                requests[0].url,
            )
            assertEquals(
                "https://musicbrainz.org/ws/2/recording?query=Hello%5C%3A%20%5C(Live%5C)&fmt=json&limit=25",
                requests[1].url,
            )
            assertEquals("TestUA/1", requests[1].headers["User-Agent"])
        }

    @Test
    fun suggestPrimaryUsesOnlyYoutubeMusicAndRejectsShortQueries() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val api = api(requests, handler = ::route)
            assertEquals(listOf("alpha", "beta"), api.suggestPrimary(" al ", limit = 6))
            assertEquals(1, requests.size)
            assertTrue(requests.single().url.contains("music.youtube.com"))
            val before = requests.size
            assertTrue(api.suggestPrimary("a").isEmpty())
            assertEquals(before, requests.size)
        }

    @Test
    fun suggestPrimaryWithoutKeyDoesNotCallFallbackProviders() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val api = api(requests, ApiEndpoints(), ::route)
            assertTrue(api.suggestPrimary("al").isEmpty())
            assertTrue(requests.isEmpty())
        }

    @Test
    fun suggestMergesPrimaryThenFallbacksWithoutDuplicates() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val list = api(requests, handler = ::route).suggest("  al  ", limit = 8)
            assertEquals(listOf("alpha", "beta", "gamma Art", "delta"), list)
            assertEquals(3, requests.size)
        }

    @Test
    fun suggestSkipsFallbacksWhenPrimaryFillsTheLimit() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val list = api(requests, handler = ::route).suggest("al", limit = 2)
            assertEquals(listOf("alpha", "beta"), list)
            assertEquals(1, requests.size)
        }

    @Test
    fun suggestIgnoresFailuresAndShortQueries() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val failing = api(requests) { Reply("", HttpStatusCode.InternalServerError) }
            assertTrue(failing.suggest("al").isEmpty())
            val before = requests.size
            assertTrue(failing.suggest(" a ").isEmpty())
            assertTrue(failing.suggest("").isEmpty())
            assertEquals(before, requests.size)
        }

    @Test
    fun suggestFallsBackToTheRestWhenPrimaryHasNoKey() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val list = api(requests, ApiEndpoints(), ::route).suggest("al")
            assertEquals(listOf("gamma Art", "delta"), list)
            assertTrue(requests.none { "music.youtube.com" in it.url })
        }
}
