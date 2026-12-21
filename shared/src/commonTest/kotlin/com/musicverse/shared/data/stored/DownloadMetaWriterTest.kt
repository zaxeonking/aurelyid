package com.musicverse.shared.data.stored

import com.musicverse.shared.data.storage.download
import com.musicverse.shared.domain.download.Download
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.long

class DownloadMetaWriterTest {
    private fun parse(d: Download): JsonObject = Json.parseToJsonElement(buildDownloadMetaJson(d)).jsonObject

    @Test
    fun writesLegacyFieldsInLegacyOrder() {
        val obj = parse(download("sp-a", bytes = 123, savedAt = 456))
        assertEquals(
            listOf(
                "key", "title", "artists", "album", "duration", "url", "cover",
                "fileName", "coverFileName", "bytes", "savedAt", "tagged",
            ),
            obj.keys.toList(),
        )
        assertEquals("3:20", (obj["duration"] as JsonPrimitive).content)
        assertEquals(123L, obj["bytes"]!!.let { (it as JsonPrimitive).long })
        assertTrue((obj["tagged"] as JsonPrimitive).boolean)
    }

    @Test
    fun omitsCoverFileNameAndTaggedWhenAbsent() {
        val obj = parse(download("sp-a", coverFileName = null, tagged = false))
        assertFalse("coverFileName" in obj)
        assertFalse("tagged" in obj)
    }

    @Test
    fun roundTripsThroughLegacyReader() {
        val title = "Judul \"kutip\" \\ garis"
        val original = download("sp-a", title = title, bytes = 987_654, savedAt = 1_700_000_000_123)
        val back = parseDownloadMeta(Json.parseToJsonElement(buildDownloadMetaJson(original)), "sp-a")
        assertEquals(original, back)
    }

    @Test
    fun missingDurationAndUrlsWriteLegacyDefaults() {
        val base = download("sp-a", coverFileName = null)
        val bare = base.copy(track = base.track.copy(durationSeconds = null, coverUrl = null, externalUrl = null))
        val obj = parse(bare)
        assertEquals("0:00", (obj["duration"] as JsonPrimitive).content)
        assertEquals("", (obj["url"] as JsonPrimitive).content)
        assertEquals("", (obj["cover"] as JsonPrimitive).content)
        val back = parseDownloadMeta(obj, "sp-a")
        assertNotNull(back)
        assertNull(back.track.durationSeconds) // "0:00" dibaca kembali sebagai tak ada durasi
        assertNull(back.track.coverUrl)
        assertNull(back.track.externalUrl)
    }
}
