package com.musicverse.shared.data.stored

import com.musicverse.shared.domain.download.DEFAULT_FAILURE_TEXT
import com.musicverse.shared.domain.download.DownloadQuality
import com.musicverse.shared.domain.download.DownloadSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fixture SINTETIS meniru `download-settings:v1` dan `download-queue:v1` (`initDownloads`, `asTrack`). */
class StoredDownloadQueueTest {
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    @Test
    fun settingsDefaultsWhenMissingOrNotAnObject() {
        assertEquals(DownloadSettings(), readDownloadSettings(null))
        assertEquals(DownloadSettings(), readDownloadSettings(json("[]")))
        assertEquals(DownloadSettings(), readDownloadSettings(json("\"x\"")))
        assertEquals(DownloadSettings(), readDownloadSettings(json("{}")))
        assertEquals(DownloadQuality.High, DownloadSettings().quality)
    }

    @Test
    fun settingsReadEveryField() {
        val s =
            readDownloadSettings(
                json(
                    """{"wifiOnly":true,"chargingOnly":true,"exportMusic":true,""" +
                        """"downloadQuality":"low","thirdPartyFallback":true}""",
                ),
            )
        assertEquals(DownloadSettings(true, true, true, DownloadQuality.Low, true), s)
    }

    @Test
    fun settingsOnlyTrueJsonTurnsASwitchOn() {
        val s = readDownloadSettings(json("""{"wifiOnly":"true","chargingOnly":1,"exportMusic":null}"""))
        assertFalse(s.wifiOnly)
        assertFalse(s.chargingOnly)
        assertFalse(s.exportMusic)
    }

    @Test
    fun settingsUnknownQualityFallsBackToHigh() {
        assertEquals(DownloadQuality.High, readDownloadSettings(json("""{"downloadQuality":"ultra"}""")).quality)
        assertEquals(DownloadQuality.High, readDownloadSettings(json("""{"downloadQuality":3}""")).quality)
        assertEquals(DownloadQuality.Normal, readDownloadSettings(json("""{"downloadQuality":"normal"}""")).quality)
    }

    @Test
    fun queueEmptyWhenMissingOrWrongShape() {
        for (v in listOf(null, json("[]"), json("5"), json("{}"), json("""{"queue":{},"failed":"x"}"""))) {
            val q = readDownloadQueue(v)
            assertTrue(q.queue.isEmpty())
            assertTrue(q.failed.isEmpty())
        }
    }

    @Test
    fun queueMapsAFullTrack() {
        val q =
            readDownloadQueue(
                json(
                    """{"version":9,"queue":[{"id":"i1","title":"T","artists":"A, B","album":"Al",""" +
                        """"duration":"3:05","url":"https://open.spotify.com/track/abc",""" +
                        """"cover":"https://img/x.jpg"}]}""",
                ),
            )
        val t = q.queue.single()
        assertEquals("i1", t.id.value)
        assertEquals("T", t.title)
        assertEquals("A, B", t.artistText)
        assertEquals("Al", t.album)
        assertEquals(185, t.durationSeconds)
        assertEquals("https://img/x.jpg", t.coverUrl)
        assertEquals("https://open.spotify.com/track/abc", t.externalUrl)
        assertNull(t.isrc)
    }

    @Test
    fun queueDropsEntriesWithoutATitleAndKeepsOrder() {
        val q =
            readDownloadQueue(
                json("""{"queue":[{"title":"A"},{"title":"   "},{"id":"z"},5,null,{"title":"B"}]}"""),
            )
        assertEquals(listOf("A", "B"), q.queue.map { it.title })
    }

    @Test
    fun queueMinimalTrackDefaultsTheRestAndGetsAStableId() {
        val minimal = """{"queue":[{"title":"T","url":"https://open.spotify.com/track/abc"}]}"""
        val t = readDownloadQueue(json(minimal)).queue.single()
        assertEquals("restored-sp-abc", t.id.value)
        assertEquals("", t.artistText)
        assertNull(t.durationSeconds)
        assertNull(t.coverUrl)
        val again = readDownloadQueue(json(minimal))
        assertEquals(t.id, again.queue.single().id)
    }

    @Test
    fun queueWrongTypedFieldsBecomeEmpty() {
        val raw = """{"queue":[{"id":7,"title":"T","artists":3,"url":null,"cover":""}]}"""
        val t = readDownloadQueue(json(raw)).queue.single()
        assertTrue(t.id.value.startsWith("restored-"))
        assertEquals("", t.artistText)
        assertNull(t.externalUrl)
        assertNull(t.coverUrl)
    }

    @Test
    fun failedEntriesKeepMessageOrUseTheDefault() {
        val q =
            readDownloadQueue(
                json(
                    """{"failed":[{"track":{"title":"A"},"message":"Gagal total"},{"track":{"title":"B"}},""" +
                        """{"track":{"title":"C"},"message":5},{"track":{"title":""}},{"message":"x"},null,7]}""",
                ),
            )
        assertEquals(listOf("A", "B", "C"), q.failed.map { it.track.title })
        assertEquals(listOf("Gagal total", DEFAULT_FAILURE_TEXT, DEFAULT_FAILURE_TEXT), q.failed.map { it.message })
        assertEquals("Download failed.", DEFAULT_FAILURE_TEXT)
    }
}
