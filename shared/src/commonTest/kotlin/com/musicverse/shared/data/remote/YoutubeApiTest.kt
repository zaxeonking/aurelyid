package com.musicverse.shared.data.remote

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SONG_ROW =
    """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"vid1"},"flexColumns":[""" +
        """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Title"}]}}},""" +
        """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":""" +
        """[{"text":"Song • Art • Alb • 3:45"}]}}}]}}"""

private const val VIDEO_ROW =
    """{"videoRenderer":{"videoId":"yv1","title":{"simpleText":"Vid"},"lengthText":{"simpleText":"4:05"},""" +
        """"ownerText":{"runs":[{"text":"Chan - Topic"}]}}}"""

private const val PLAYER_OK =
    """{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[""" +
        """{"mimeType":"audio/mp4","bitrate":128000,"url":"https://rr.test/v?expire=1700000000"}]}}"""

private fun bodyOf(req: YtReq): JsonObject = Json.parseToJsonElement(req.body!!).jsonObject

private fun clientNameOf(body: JsonObject): String =
    body["context"]!!.jsonObject["client"]!!.jsonObject["clientName"]!!.jsonPrimitive.content

class YoutubeApiTest {
    private fun api(
        requests: MutableList<YtReq>,
        endpoints: ApiEndpoints = TEST_YT_ENDPOINTS,
        handler: (YtReq) -> Reply,
    ) = YoutubeApi(fakeYoutubeHttp(requests, handler), endpoints)

    @Test
    fun searchSongsPostsWebRemixSongsFilterWithKeyAndParsesHits() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val result = api(requests) { Reply(SONG_ROW.wrapAsSearch()) }.searchSongs("hello world")
            val hit = assertIs<Outcome.Ok<List<com.musicverse.shared.data.dto.YoutubeHitDto>>>(result).value.single()
            assertEquals("vid1", hit.id)
            assertEquals(225L, hit.durationSec)
            val req = requests.single()
            assertEquals("POST", req.method)
            assertEquals(
                "https://music.youtube.com/youtubei/v1/search?key=$TEST_YTM_KEY&prettyPrint=false",
                req.url,
            )
            assertEquals("https://music.youtube.com", req.headers["Origin"])
            assertTrue(req.headers.getValue("User-Agent").contains("Chrome/129"))
            val body = bodyOf(req)
            assertEquals("hello world", body["query"]!!.jsonPrimitive.content)
            assertEquals("EgWKAQIIAWoMEA4QChADEAQQCRAF", body["params"]!!.jsonPrimitive.content)
            val client = body["context"]!!.jsonObject["client"]!!.jsonObject
            assertEquals("WEB_REMIX", client["clientName"]!!.jsonPrimitive.content)
        }

    @Test
    fun searchVideosPostsWebClientVideosFilter() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val result = api(requests) { Reply("""{"x":[$VIDEO_ROW]}""") }.searchVideos("q")
            val hit = assertIs<Outcome.Ok<List<com.musicverse.shared.data.dto.YoutubeHitDto>>>(result).value.single()
            assertEquals("Chan", hit.artist)
            val req = requests.single()
            assertEquals("https://www.youtube.com/youtubei/v1/search?alt=json&key=$TEST_YTM_KEY", req.url)
            assertEquals("https://www.youtube.com/", req.headers["Referer"])
            val body = bodyOf(req)
            assertEquals("EgIQAQ%3D%3D", body["params"]!!.jsonPrimitive.content)
            assertEquals("WEB", clientNameOf(body))
        }

    @Test
    fun missingKeyIsUnsupportedWithoutAnyRequest() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val api = api(requests, endpoints = ApiEndpoints(youtubeMusicApiKey = "  ")) { Reply("{}") }
            assertEquals(Outcome.Err(MvError.Unsupported), api.searchSongs("q"))
            assertEquals(Outcome.Err(MvError.Unsupported), api.searchVideos("q"))
            assertEquals(Outcome.Err(MvError.Unsupported), api.lyricsBrowseId("v"))
            assertEquals(Outcome.Err(MvError.Unsupported), api.lyricsText("MPLYt_x"))
            assertTrue(requests.isEmpty())
        }

    @Test
    fun errorsAreStableCodesAndNeverContainTheKey() =
        runTest {
            val http500 = api(mutableListOf()) { Reply("oops", HttpStatusCode.InternalServerError) }.searchSongs("q")
            assertEquals(Outcome.Err(MvError.BadResponse("http_500")), http500)
            val notJson = api(mutableListOf()) { Reply("<html>") }.searchSongs("q")
            assertEquals(Outcome.Err(MvError.BadResponse("not_json")), notJson)
            assertFalse(TEST_YTM_KEY in http500.toString() + notJson.toString())
        }

    @Test
    fun playerStreamsSendsClientIdentityAndVisitorAndParsesStreams() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val result = api(requests) { Reply(PLAYER_OK) }.playerStreams(YOUTUBE_ANDROID_VR, "vid1", "VISITOR")
            val streams = assertIs<Outcome.Ok<List<com.musicverse.shared.data.dto.YoutubeStreamDto>>>(result).value
            assertEquals(1_700_000_000_000L, streams.single().expiresAtMs)
            assertEquals(YOUTUBE_ANDROID_VR.userAgent, streams.single().userAgent)
            val req = requests.single()
            assertEquals("https://www.youtube.com/youtubei/v1/player?prettyPrint=false", req.url)
            assertFalse("key=" in req.url)
            assertEquals(YOUTUBE_ANDROID_VR.userAgent, req.headers["User-Agent"])
            assertEquals("28", req.headers["X-YouTube-Client-Name"])
            assertEquals("1.65.10", req.headers["X-YouTube-Client-Version"])
            assertEquals("VISITOR", req.headers["X-Goog-Visitor-Id"])
            val body = bodyOf(req)
            assertEquals("vid1", body["videoId"]!!.jsonPrimitive.content)
            val client = body["context"]!!.jsonObject["client"]!!.jsonObject
            assertEquals("ANDROID_VR", client["clientName"]!!.jsonPrimitive.content)
            assertEquals("32", client["androidSdkVersion"]!!.jsonPrimitive.content)
            assertEquals("VISITOR", client["visitorData"]!!.jsonPrimitive.content)
            assertEquals("0", client["utcOffsetMinutes"]!!.jsonPrimitive.content)
        }

    @Test
    fun playerStreamsOmitsVisitorWhenBlankAndPlayerErrorIsBadResponse() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val denied = """{"playabilityStatus":{"status":"UNPLAYABLE","reason":"private detail"}}"""
            val result = api(requests) { Reply(denied) }.playerStreams(YOUTUBE_IOS, "v", visitorData = "")
            assertEquals(Outcome.Err(MvError.BadResponse("player_UNPLAYABLE")), result)
            assertFalse("X-Goog-Visitor-Id" in requests.single().headers)
            val client = bodyOf(requests.single())["context"]!!.jsonObject["client"]!!.jsonObject
            assertFalse("visitorData" in client)
        }

    @Test
    fun visitorDataParsesAndSwallowsUnreadableBody() =
        runTest {
            val payload = """[[0,1,[[[0,0,0,0,0,0,0,0,0,0,0,0,0,"VIS"]]]]]"""
            val requests = mutableListOf<YtReq>()
            val ok = api(requests) { Reply(")]}'\n$payload") }.visitorData()
            assertEquals(Outcome.Ok("VIS"), ok)
            assertEquals("https://www.youtube.com/sw.js_data", requests.single().url)
            assertEquals(Outcome.Ok(null), api(mutableListOf()) { Reply("garbage") }.visitorData())
            assertEquals(
                Outcome.Err(MvError.BadResponse("http_403")),
                api(mutableListOf()) { Reply("", HttpStatusCode.Forbidden) }.visitorData(),
            )
        }

    @Test
    fun lyricsBrowseIdPostsNextWithAudioOnly() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val next = """{"tabs":[{"browseEndpoint":{"browseId":"MPLYt_abc"}}]}"""
            assertEquals(Outcome.Ok("MPLYt_abc"), api(requests) { Reply(next) }.lyricsBrowseId("vid1"))
            val req = requests.single()
            assertEquals("https://music.youtube.com/youtubei/v1/next?key=$TEST_YTM_KEY&prettyPrint=false", req.url)
            val body = bodyOf(req)
            assertEquals("vid1", body["videoId"]!!.jsonPrimitive.content)
            assertEquals("true", body["isAudioOnly"]!!.jsonPrimitive.content)
            assertEquals(Outcome.Ok(null), api(mutableListOf()) { Reply("{}") }.lyricsBrowseId("v"))
        }

    private val timedBrowse =
        """{"a":{"timedLyricsData":[""" +
            """{"lyricLine":"a","cueRange":{"startTimeMilliseconds":"0"}},""" +
            """{"lyricLine":"b","cueRange":{"startTimeMilliseconds":"1000"}},""" +
            """{"lyricLine":"c","cueRange":{"startTimeMilliseconds":"2000"}}]}}"""

    private val plainBrowse =
        """{"musicDescriptionShelfRenderer":{"description":{"runs":[{"text":"plain text"}]}}}"""

    @Test
    fun lyricsTextRequestsTimedAndPlainWithSeparateClients() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val result =
                api(requests) { req ->
                    if (req.headers["X-YouTube-Client-Name"] == "21") Reply(timedBrowse) else Reply(plainBrowse)
                }.lyricsText("MPLYt_abc")
            val lyrics = assertIs<Outcome.Ok<com.musicverse.shared.data.dto.YoutubeLyricsTextDto>>(result).value
            assertEquals("[00:00.00]a\n[00:01.00]b\n[00:02.00]c", lyrics.synced)
            assertEquals("plain text", lyrics.plain)
            assertEquals(2, requests.size)
            val timed = requests.single { it.headers["X-YouTube-Client-Name"] == "21" }
            assertEquals("https://music.youtube.com/youtubei/v1/browse?key=$TEST_YTM_KEY&prettyPrint=false", timed.url)
            assertEquals("7.21.50", timed.headers["X-YouTube-Client-Version"])
            val timedClient = bodyOf(timed)["context"]!!.jsonObject["client"]!!.jsonObject
            assertEquals("ANDROID_MUSIC", timedClient["clientName"]!!.jsonPrimitive.content)
            assertEquals("MPLYt_abc", bodyOf(timed)["browseId"]!!.jsonPrimitive.content)
            val plain = requests.single { it.headers["X-YouTube-Client-Name"] == null }
            assertEquals("WEB_REMIX", clientNameOf(bodyOf(plain)))
        }

    @Test
    fun lyricsTextKeepsTheSurvivingHalfWhenOneRequestFails() =
        runTest {
            val timedFails =
                api(mutableListOf()) { req ->
                    when (req.headers["X-YouTube-Client-Name"]) {
                        "21" -> Reply("", HttpStatusCode.BadGateway)
                        else -> Reply(plainBrowse)
                    }
                }.lyricsText("MPLYt_abc")
            val half = assertIs<Outcome.Ok<com.musicverse.shared.data.dto.YoutubeLyricsTextDto>>(timedFails).value
            assertNull(half.synced)
            assertEquals("plain text", half.plain)
        }

    @Test
    fun lyricsTextFailsOnlyWhenBothRequestsFail() =
        runTest {
            val both = api(mutableListOf()) { Reply("", HttpStatusCode.BadGateway) }.lyricsText("MPLYt_abc")
            assertEquals(Outcome.Err(MvError.BadResponse("http_502")), both)
            val empty = api(mutableListOf()) { Reply("{}") }.lyricsText("MPLYt_abc")
            val none = assertIs<Outcome.Ok<com.musicverse.shared.data.dto.YoutubeLyricsTextDto>>(empty).value
            assertNull(none.synced)
            assertNull(none.plain)
        }

    @Test
    fun orderedClientsPutPausedOnesLastKeepingOrder() {
        val all = YOUTUBE_PLAYER_CLIENTS.map { it.name }
        assertEquals(listOf("VISIONOS", "ANDROID_VR", "ANDROID", "IOS"), all)
        val paused = mapOf(YOUTUBE_VISIONOS.userAgent to 2_000L, YOUTUBE_ANDROID_SDKLESS.userAgent to 500L)
        assertEquals(
            listOf("ANDROID_VR", "ANDROID", "IOS", "VISIONOS"),
            orderedYoutubeClients(paused, nowMs = 1_000L).map { it.name },
        )
        assertEquals(all, orderedYoutubeClients(paused, nowMs = 2_000L).map { it.name })
        assertEquals(all, orderedYoutubeClients(emptyMap(), nowMs = 0L).map { it.name })
        assertEquals(10 * 60_000L, YOUTUBE_REJECT_PAUSE_MS)
    }

    @Test
    fun playerClientIdsAndUserAgentsAreDistinct() {
        assertEquals(4, YOUTUBE_PLAYER_CLIENTS.map { it.userAgent }.toSet().size)
        assertEquals(listOf("101", "28", "3", "5"), YOUTUBE_PLAYER_CLIENTS.map { it.id })
    }

    @Test
    fun apiEndpointsKeyAccessorsTrimAndTreatBlankAsAbsent() {
        assertNull(ApiEndpoints().youtubeMusicKey())
        assertNull(ApiEndpoints(youtubeMusicApiKey = "  ").youtubeMusicKey())
        assertEquals("k", ApiEndpoints(youtubeMusicApiKey = " k ").youtubeMusicKey())
        assertEquals("s", ApiEndpoints(youtubeMusicSuggestApiKey = "s").youtubeSuggestKey())
    }
}

private fun String.wrapAsSearch(): String = """{"contents":{"tab":[{"shelf":{"contents":[$this]}}]}}"""
