package com.musicverse.shared.animatedcover

import com.musicverse.shared.data.remote.Reply
import com.musicverse.shared.data.remote.fakeApiHttp
import com.musicverse.shared.sync.remote.parseCanvasAnswer
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val ID = "4uLU6hMCjMI75M1A2tKUQC"
private const val LINK = "https://open.spotify.com/track/$ID"
private const val CDN = "https://canvaz.scdn.co/upload/a.mp4"

private fun data(canvas: String) = Json.parseToJsonElement("""{"trackUnion":{"canvas":$canvas}}""") as JsonObject

class DirectCanvasTest {
    // ---- parser jawaban `canvas` ----

    @Test
    fun parsesPlainMp4FromSpotifyCdn() {
        assertEquals(CDN, parseCanvasAnswer(data("""{"type":"VIDEO","url":"$CDN"}""")))
        assertEquals("$CDN?x=1", parseCanvasAnswer(data("""{"type":"VIDEO","url":"$CDN?x=1"}""")))
    }

    @Test
    fun rejectsNullMissingNonMp4AndForeignHosts() {
        assertNull(parseCanvasAnswer(data("null")))
        assertNull(parseCanvasAnswer(data("""{"type":"IMAGE","url":"https://canvaz.scdn.co/upload/a.jpg"}""")))
        assertNull(parseCanvasAnswer(data("""{"type":"VIDEO","url":"https://evil.example.com/a.mp4"}""")))
        assertNull(parseCanvasAnswer(data("""{"type":"VIDEO","url":"http://canvaz.scdn.co/a.mp4"}""")))
        assertNull(parseCanvasAnswer(Json.parseToJsonElement("""{"other":1}""") as JsonObject))
    }

    // ---- urutan: langsung dulu, pihak ketiga sebagai cadangan ----

    private val thirdParty = """{"canvasesList":[{"trackUri":"spotify:track:$ID","canvasUrl":"https://canvaz.scdn.co/upload/third.mp4"}]}"""

    @Test
    fun directHitSkipsThirdPartyEndpoint() =
        runTest {
            val requests = mutableListOf<String>()
            val http = fakeApiHttp(requests) { Reply(thirdParty) }
            val source = SpotifyCanvasSource(http, search = { null }, direct = { DirectCanvas.Found(CDN) })
            val cover = source.find("Lagu", "Penyanyi", "Album", 200, LINK)
            assertNotNull(cover)
            assertEquals(CDN, cover.videoUrl)
            assertEquals(0, requests.size)
        }

    @Test
    fun directMissingIsFinalAndSkipsThirdParty() =
        runTest {
            val requests = mutableListOf<String>()
            val http = fakeApiHttp(requests) { Reply(thirdParty) }
            val source = SpotifyCanvasSource(http, search = { null }, direct = { DirectCanvas.Missing })
            assertNull(source.find("Lagu", "Penyanyi", "Album", 200, LINK))
            assertEquals(0, requests.size)
        }

    @Test
    fun directUnavailableFallsBackToThirdParty() =
        runTest {
            val requests = mutableListOf<String>()
            val http = fakeApiHttp(requests) { Reply(thirdParty) }
            val source = SpotifyCanvasSource(http, search = { null }, direct = { DirectCanvas.Unavailable })
            val cover = source.find("Lagu", "Penyanyi", "Album", 200, LINK)
            assertNotNull(cover)
            assertEquals("https://canvaz.scdn.co/upload/third.mp4", cover.videoUrl)
            assertEquals(1, requests.size)
        }

    @Test
    fun untrustedDirectUrlFallsBack() =
        runTest {
            val http = fakeApiHttp { Reply(thirdParty) }
            val source = SpotifyCanvasSource(http, search = { null }, direct = { DirectCanvas.Found("https://evil.example.com/a.mp4") })
            assertEquals("https://canvaz.scdn.co/upload/third.mp4", source.find("Lagu", "Penyanyi", "Album", 200, LINK)?.videoUrl)
        }
}
