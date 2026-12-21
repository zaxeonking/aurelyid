package com.musicverse.shared.data.source

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.remote.Reply
import com.musicverse.shared.data.remote.TEST_YT_ENDPOINTS
import com.musicverse.shared.data.remote.YOUTUBE_ANDROID_VR
import com.musicverse.shared.data.remote.YOUTUBE_REJECT_PAUSE_MS
import com.musicverse.shared.data.remote.YOUTUBE_VISIONOS
import com.musicverse.shared.data.remote.YoutubeApi
import com.musicverse.shared.data.remote.YtReq
import com.musicverse.shared.data.remote.fakeYoutubeHttp
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val SONG_ROW =
    """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"vid1"},"flexColumns":[""" +
        """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Title"}]}}},""" +
        """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":""" +
        """[{"text":"Song • Art • Alb • 3:45"}]}}}]}}"""

private const val SEARCH_BODY = """{"contents":{"tab":[{"shelf":{"contents":[$SONG_ROW]}}]}}"""

private const val PLAYER_OK =
    """{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[""" +
        """{"mimeType":"audio/webm; codecs=opus","bitrate":128000,"url":"https://rr.test/v?expire=1700000000"}]}}"""

private const val PLAYER_AAC_ONLY =
    """{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[""" +
        """{"mimeType":"audio/mp4","bitrate":128000,"url":"https://rr.test/aac?expire=1700000000"}]}}"""

private const val PLAYER_VIDEO =
    """{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[""" +
        """{"mimeType":"video/mp4","width":640,"height":360,"url":"https://rr.test/vid?expire=1700000000"}]}}"""

private const val PLAYER_DENIED = """{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"x"}}"""

private const val PLAYER_NO_AUDIO = """{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[]}}"""

private const val VISITOR_BODY = ")]}'\n[[0,1,[[[0,0,0,0,0,0,0,0,0,0,0,0,0,\"VIS\"]]]]]"

class YoutubeSourcePluginTest {
    private class FakeClock(
        var now: Long = 1_000_000L,
    ) : Clock {
        override fun nowMs(): Long = now
    }

    private class Setup(
        val requests: MutableList<YtReq>,
        val store: InMemoryKeyValueStore,
        val clock: FakeClock,
        val sources: YoutubeSources,
    )

    private fun setup(
        store: InMemoryKeyValueStore = InMemoryKeyValueStore(),
        handler: (YtReq) -> Reply,
    ): Setup {
        val requests = mutableListOf<YtReq>()
        val clock = FakeClock()
        val api = YoutubeApi(fakeYoutubeHttp(requests, handler), TEST_YT_ENDPOINTS)
        return Setup(requests, store, clock, youtubeSources(api, store, clock))
    }

    private fun YtReq.clientName(): String? =
        body?.let {
            Json
                .parseToJsonElement(it)
                .jsonObject["context"]
                ?.jsonObject
                ?.get("client")
                ?.jsonObject
                ?.get("clientName")
                ?.jsonPrimitive
                ?.content
        }

    private fun Setup.playerRequests(): List<YtReq> = requests.filter { it.url.contains("/player") }

    @Test
    fun pluginsAreYtMusicThenYtVideoLikeLegacy() {
        val plugins = setup { Reply("{}") }.sources.plugins
        assertEquals(listOf("ytmusic", "ytvideo"), plugins.map { it.id })
        assertEquals(listOf("YouTube Music", "YouTube"), plugins.map { it.displayName })
        assertTrue(plugins.all { it.isYoutube })
    }

    @Test
    fun searchMapsHitsToSourceHits() =
        runTest {
            val s = setup { Reply(SEARCH_BODY) }
            val hit = s.sources.plugins[0].search("hello").single()
            assertEquals("vid1", hit.id)
            assertEquals("Title", hit.title)
            assertEquals("Art", hit.artist)
            assertEquals("Alb", hit.album)
            assertEquals(225.0, hit.durationSeconds)
        }

    @Test
    fun searchFailureThrowsKindOnlyException() =
        runTest {
            val s = setup { Reply("", HttpStatusCode.Forbidden) }
            val error = assertFailsWith<SourceRequestException> { s.sources.plugins[0].search("x") }
            assertEquals("http_403", error.kind)
            assertEquals("http_403", error.message)
            assertFalse(error.message.orEmpty().contains("://"), "pesan tidak boleh memuat URL")
        }

    @Test
    fun streamsUseFirstClientAndMapFields() =
        runTest {
            val s =
                setup { req ->
                    if (req.url.contains("sw.js_data")) Reply(VISITOR_BODY) else Reply(PLAYER_OK)
                }
            val streams = s.sources.plugins[0].streams("vid1")
            val stream = streams.single()
            assertEquals(128_000, stream.bitrate)
            assertEquals("audio/webm; codecs=opus", stream.mime)
            assertEquals(1_700_000_000_000L, stream.expiresAtMs)
            assertEquals(YOUTUBE_VISIONOS.userAgent, stream.userAgent)
            assertEquals(listOf("VISIONOS"), s.playerRequests().map { it.clientName() })
            // visitorData diambil sekali dan disimpan.
            assertEquals("VIS", s.store.get(YOUTUBE_VISITOR_KEY))
            assertEquals(1, s.requests.count { it.url.contains("sw.js_data") })
        }

    @Test
    fun cachedVisitorIsReusedWithoutNetwork() =
        runTest {
            val store = InMemoryKeyValueStore()
            store.set(YOUTUBE_VISITOR_KEY, "CACHED")
            val s = setup(store) { Reply(PLAYER_OK) }
            s.sources.plugins[0].streams("vid1")
            assertTrue(s.requests.none { it.url.contains("sw.js_data") })
            assertEquals("CACHED", s.playerRequests().single().headers["X-Goog-Visitor-Id"])
        }

    @Test
    fun deniedFirstClientRefreshesVisitorOnceAndFallsToNextClient() =
        runTest {
            var players = 0
            val s =
                setup { req ->
                    when {
                        req.url.contains("sw.js_data") -> Reply(VISITOR_BODY)
                        else -> if (players++ == 0) Reply(PLAYER_DENIED) else Reply(PLAYER_OK)
                    }
                }
            s.store.set(YOUTUBE_VISITOR_KEY, "OLD")
            val streams = s.sources.plugins[0].streams("vid1")
            assertEquals(1, streams.size)
            assertEquals(listOf("VISIONOS", "ANDROID_VR"), s.playerRequests().map { it.clientName() })
            // Klien kedua memakai visitorData yang baru diambil.
            assertEquals("OLD", s.playerRequests()[0].headers["X-Goog-Visitor-Id"])
            assertEquals("VIS", s.playerRequests()[1].headers["X-Goog-Visitor-Id"])
            assertEquals(1, s.requests.count { it.url.contains("sw.js_data") })
        }

    @Test
    fun emptyStreamsMoveToNextClientWithoutRefreshingVisitor() =
        runTest {
            var players = 0
            val s =
                setup { req ->
                    if (req.url.contains("sw.js_data")) {
                        Reply(VISITOR_BODY)
                    } else if (players++ == 0) {
                        Reply(PLAYER_NO_AUDIO)
                    } else {
                        Reply(PLAYER_OK)
                    }
                }
            s.store.set(YOUTUBE_VISITOR_KEY, "OLD")
            s.sources.plugins[0].streams("vid1")
            assertEquals(2, s.playerRequests().size)
            assertTrue(s.requests.none { it.url.contains("sw.js_data") })
        }

    @Test
    fun aacOnlyFirstClientFallsThroughToOpusClient() =
        runTest {
            var players = 0
            val s =
                setup { req ->
                    if (req.url.contains("sw.js_data")) {
                        Reply(VISITOR_BODY)
                    } else if (players++ == 0) {
                        Reply(PLAYER_AAC_ONLY)
                    } else {
                        Reply(PLAYER_OK)
                    }
                }
            s.store.set(YOUTUBE_VISITOR_KEY, "V")
            val streams = s.sources.plugins[0].streams("vid1")
            assertTrue(streams.single().mime.contains("opus"), "Opus dari klien kedua harus menang atas AAC klien pertama")
            assertEquals(listOf("VISIONOS", "ANDROID_VR"), s.playerRequests().map { it.clientName() })
        }

    @Test
    fun aacOnlyEverywhereStillReturnsAac() =
        runTest {
            val s = setup { req -> if (req.url.contains("sw.js_data")) Reply(VISITOR_BODY) else Reply(PLAYER_AAC_ONLY) }
            s.store.set(YOUTUBE_VISITOR_KEY, "V")
            val streams = s.sources.plugins[0].streams("vid1")
            assertTrue(streams.single().mime.contains("mp4"))
            assertEquals(4, s.playerRequests().size)
        }

    @Test
    fun videoStreamSkipsClientWhoseUrlIsForbidden() =
        runTest {
            var probes = 0
            val s =
                setup { req ->
                    when {
                        req.url.contains("sw.js_data") -> Reply(VISITOR_BODY)
                        req.url.contains("rr.test/vid") -> if (probes++ == 0) Reply("", HttpStatusCode.Forbidden) else Reply("xx")
                        else -> Reply(PLAYER_VIDEO)
                    }
                }
            s.store.set(YOUTUBE_VISITOR_KEY, "V")
            val stream = s.sources.session.videoStream("vid1")
            assertEquals(YOUTUBE_ANDROID_VR.userAgent, stream?.userAgent, "klien pertama (403) dilewati, klien kedua dipakai")
            assertEquals(listOf("VISIONOS", "ANDROID_VR"), s.playerRequests().map { it.clientName() })
            assertEquals("bytes=0-1", s.requests.first { it.url.contains("rr.test/vid") }.headers["Range"])
        }

    @Test
    fun videoStreamReturnsNullWhenEveryClientIsForbidden() =
        runTest {
            val s =
                setup { req ->
                    when {
                        req.url.contains("sw.js_data") -> Reply(VISITOR_BODY)
                        req.url.contains("rr.test/vid") -> Reply("", HttpStatusCode.Forbidden)
                        else -> Reply(PLAYER_VIDEO)
                    }
                }
            s.store.set(YOUTUBE_VISITOR_KEY, "V")
            assertEquals(null, s.sources.session.videoStream("vid1"))
            assertEquals(4, s.playerRequests().size)
        }

    @Test
    fun allClientsFailingThrowsLastErrorKind() =
        runTest {
            val s = setup { req -> if (req.url.contains("sw.js_data")) Reply(VISITOR_BODY) else Reply(PLAYER_DENIED) }
            val error = assertFailsWith<SourceRequestException> { s.sources.plugins[0].streams("vid1") }
            assertEquals("player_LOGIN_REQUIRED", error.kind)
            assertEquals(4, s.playerRequests().size)
        }

    @Test
    fun allClientsEmptyThrowsNoAudioStream() =
        runTest {
            val s = setup { req -> if (req.url.contains("sw.js_data")) Reply(VISITOR_BODY) else Reply(PLAYER_NO_AUDIO) }
            val error = assertFailsWith<SourceRequestException> { s.sources.plugins[0].streams("vid1") }
            assertEquals("no_audio_stream", error.kind)
        }

    @Test
    fun rejectedClientIsSkippedForTenMinutesThenReturns() =
        runTest {
            val s = setup { Reply(PLAYER_OK) }
            s.store.set(YOUTUBE_VISITOR_KEY, "V")
            s.sources.session.markClientRejected(YOUTUBE_VISIONOS.userAgent)
            s.sources.plugins[0].streams("vid1")
            assertEquals("ANDROID_VR", s.playerRequests().last().clientName())

            s.clock.now += YOUTUBE_REJECT_PAUSE_MS
            s.sources.plugins[0].streams("vid1")
            assertEquals("VISIONOS", s.playerRequests().last().clientName())
        }

    @Test
    fun unknownUserAgentDoesNotPauseAnyClient() =
        runTest {
            val s = setup { Reply(PLAYER_OK) }
            s.store.set(YOUTUBE_VISITOR_KEY, "V")
            s.sources.session.markClientRejected("bukan-klien-kami")
            s.sources.session.markClientRejected(null)
            s.sources.plugins[0].streams("vid1")
            assertEquals("VISIONOS", s.playerRequests().single().clientName())
        }

    @Test
    fun pausedClientsStillTriedLastWhenOthersFail() =
        runTest {
            val s = setup { Reply(PLAYER_DENIED) }
            s.store.set(YOUTUBE_VISITOR_KEY, "V")
            s.sources.session.markClientRejected(YOUTUBE_VISIONOS.userAgent)
            assertFailsWith<SourceRequestException> { s.sources.plugins[0].streams("vid1") }
            val order = s.playerRequests().map { it.clientName() }
            assertEquals(4, order.size)
            assertEquals("VISIONOS", order.last())
            assertEquals(YOUTUBE_ANDROID_VR.name, order.first())
        }
}
