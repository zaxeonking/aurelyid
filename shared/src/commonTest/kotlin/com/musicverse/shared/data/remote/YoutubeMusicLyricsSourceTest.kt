package com.musicverse.shared.data.remote

import com.musicverse.shared.domain.source.ManualPick
import com.musicverse.shared.domain.source.ManualPinLookup
import com.musicverse.shared.domain.source.SourceHit
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val YT_SONG_ROW =
    """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"vid1"},"flexColumns":[""" +
        """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Title"}]}}},""" +
        """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":""" +
        """[{"text":"Song • Art • Alb • 3:45"}]}}}]}}"""

private const val YT_NEXT = """{"tabs":[{"browseEndpoint":{"browseId":"MPLYt_abc"}}]}"""
private const val YT_TIMED =
    """{"a":{"timedLyricsData":[""" +
        """{"lyricLine":"a","cueRange":{"startTimeMilliseconds":"0"}},""" +
        """{"lyricLine":"b","cueRange":{"startTimeMilliseconds":"1000"}}]}}"""
private const val YT_PLAIN =
    """{"musicDescriptionShelfRenderer":{"description":{"runs":[{"text":"plain text"}]}}}"""

class YoutubeMusicLyricsSourceTest {
    private val track = Track(TrackId("t1"), "Title", "Art", "Alb", 225, null, null, null)

    private object NoPins : ManualPinLookup {
        override suspend fun pinFor(wanted: com.musicverse.shared.domain.source.WantedTrack): ManualPick? = null
    }

    private fun source(
        requests: MutableList<YtReq>,
        pins: ManualPinLookup = NoPins,
        handler: (YtReq) -> Reply,
    ) = YoutubeMusicLyricsSource(YoutubeApi(fakeYoutubeHttp(requests, handler), TEST_YT_ENDPOINTS), pins)

    private fun router(req: YtReq): Reply =
        when {
            "/youtubei/v1/search" in req.url -> Reply("""{"x":[$YT_SONG_ROW]}""")
            "/youtubei/v1/next" in req.url -> Reply(YT_NEXT)
            req.headers["X-YouTube-Client-Name"] == "21" -> Reply(YT_TIMED)
            else -> Reply(YT_PLAIN)
        }

    @Test
    fun searchesPicksVideoAndReturnsSyncedAndPlainLyrics() =
        runTest {
            val requests = mutableListOf<YtReq>()
            val hit = source(requests, handler = ::router).find(track, "Title Art") { it.firstOrNull() }

            assertEquals("Title", hit?.title)
            assertEquals("Art", hit?.artist)
            assertEquals(225.0, hit?.durationSeconds)
            assertEquals("[00:00.00]a\n[00:01.00]b", hit?.synced)
            assertEquals("plain text", hit?.plain)
            val search = requests.first { "/search" in it.url }
            assertEquals("Title Art", Json.parseToJsonElement(search.body!!).jsonObject["query"]!!.jsonPrimitive.content)
            val next = requests.first { "/next" in it.url }
            assertEquals("vid1", Json.parseToJsonElement(next.body!!).jsonObject["videoId"]!!.jsonPrimitive.content)
        }

    @Test
    fun pinnedVideoSkipsSearch() =
        runTest {
            val pins =
                object : ManualPinLookup {
                    override suspend fun pinFor(wanted: com.musicverse.shared.domain.source.WantedTrack) =
                        ManualPick("ytmusic", "YouTube Music", SourceHit("pin9", "Pinned", "Someone", "", 200.0, ""))
                }
            val requests = mutableListOf<YtReq>()
            val hit = source(requests, pins, ::router).find(track, "Title Art") { error("pencarian tidak boleh dipakai") }

            assertEquals("Pinned", hit?.title)
            assertTrue(requests.none { "/search" in it.url })
            val next = requests.first { "/next" in it.url }
            assertEquals("pin9", Json.parseToJsonElement(next.body!!).jsonObject["videoId"]!!.jsonPrimitive.content)
        }

    @Test
    fun pinFromOtherPluginIsIgnored() =
        runTest {
            val pins =
                object : ManualPinLookup {
                    override suspend fun pinFor(wanted: com.musicverse.shared.domain.source.WantedTrack) =
                        ManualPick("kyzz", "Kyzz", SourceHit("pin9", "Pinned", "Someone", "", 200.0, ""))
                }
            val requests = mutableListOf<YtReq>()
            val hit = source(requests, pins, ::router).find(track, "Title Art") { it.firstOrNull() }

            assertEquals("Title", hit?.title)
            assertTrue(requests.any { "/search" in it.url })
        }

    @Test
    fun noMatchingVideoOrNoLyricsTabOrNetworkErrorAllMeanNull() =
        runTest {
            assertNull(source(mutableListOf(), handler = ::router).find(track, "q") { null })
            assertNull(
                source(mutableListOf(), handler = { if ("/next" in it.url) Reply("{}") else router(it) })
                    .find(track, "q") { it.firstOrNull() },
            )
            assertNull(
                source(mutableListOf(), handler = { Reply("", HttpStatusCode.InternalServerError) })
                    .find(track, "q") { it.firstOrNull() },
            )
            assertNull(source(mutableListOf(), handler = ::router).find(track, "  ") { it.firstOrNull() })
        }
}
