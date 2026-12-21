package com.musicverse.shared.data.stored

import com.musicverse.shared.core.error.StorageHealth
import com.musicverse.shared.domain.download.findDownload
import com.musicverse.shared.domain.download.totalBytes
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Fixture SINTETIS meniru `musicverse:downloads:v1` dan `download/meta/<kunci>.json` (G3). Ekspektasi dari `parseItem`
 * dan `loadIndex` legacy yang dijalankan di Node [V]. Bagian `readJson` legacy (kunci kosong/rusak) = Fase 10.
 */
class StoredDownloadsTest {
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    private fun parse(text: String) = parseDownload(json(text))

    private val full =
        """{"key":"sp-abc","title":"T","artists":"A, B","album":"Al","duration":"3:05",""" +
            """"url":"https://open.spotify.com/track/abc","cover":"https://img/x.jpg","fileName":"sp-abc.m4a",""" +
            """"coverFileName":"sp-abc.jpg","bytes":5242880,"savedAt":1700000000000,"tagged":true}"""

    @Test
    fun fullEntryMapsEveryField() {
        val d = parse(full)
        assertNotNull(d)
        assertEquals("sp-abc", d.key)
        assertEquals(TrackId("sp-abc"), d.track.id)
        assertEquals("T", d.track.title)
        assertEquals("A, B", d.track.artistText)
        assertEquals("Al", d.track.album)
        assertEquals(185, d.track.durationSeconds)
        assertEquals("https://img/x.jpg", d.track.coverUrl)
        assertEquals("https://open.spotify.com/track/abc", d.track.externalUrl)
        assertNull(d.track.isrc)
        assertEquals("sp-abc.m4a", d.fileName)
        assertEquals("sp-abc.jpg", d.coverFileName)
        assertEquals(5_242_880L, d.bytes)
        assertEquals(1_700_000_000_000L, d.savedAt)
        assertTrue(d.tagged)
    }

    @Test
    fun minimalEntryDefaultsEverythingElse() {
        val d = parse("""{"key":"k1","fileName":"k1.mp3"}""")
        assertNotNull(d)
        assertEquals("", d.track.title)
        assertEquals("", d.track.artistText)
        assertNull(d.track.durationSeconds)
        assertNull(d.track.coverUrl)
        assertNull(d.track.externalUrl)
        assertNull(d.coverFileName)
        assertEquals(0L, d.bytes)
        assertEquals(0L, d.savedAt)
        assertFalse(d.tagged)
    }

    @Test
    fun taggedOnlyForRealJsonTrue() {
        assertFalse(parse("""{"key":"k1","fileName":"k1.mp3","tagged":"true"}""")!!.tagged)
        assertFalse(parse("""{"key":"k1","fileName":"k1.mp3","tagged":false}""")!!.tagged)
        assertFalse(parse("""{"key":"k1","fileName":"k1.mp3","tagged":1}""")!!.tagged)
    }

    @Test
    fun unsafeKeysAndFileNamesAreRejected() {
        val rejected =
            listOf(
                """{"key":"","fileName":".mp3"}""",
                """{"key":"a b","fileName":"a b.mp3"}""",
                """{"key":"a.b","fileName":"a.mp3"}""",
                """{"key":"../x","fileName":"x.mp3"}""",
                """{"key":"k","fileName":"../k.mp3"}""",
                """{"key":"k","fileName":"a/k.mp3"}""",
                """{"key":"k","fileName":"k.exe"}""",
                """{"key":"k","fileName":"k.MP3"}""",
                """{"key":"k","fileName":"k.mp3.mp3"}""",
                """{"key":"k","fileName":"k.mp3\n"}""",
                """{"key":"k\n","fileName":"k.mp3"}""",
                "\"x\"",
                "null",
                "[1]",
            )
        for (text in rejected) assertNull(parse(text), text)
    }

    @Test
    fun fileNameNeedNotStartWithKeyAndOtherExtensionsAreKnown() {
        assertEquals("other.mp3", parse("""{"key":"k","fileName":"other.mp3"}""")?.fileName)
        assertEquals("k.webm", parse("""{"key":"k","fileName":"k.webm"}""")?.fileName)
        assertEquals("k.wav", parse("""{"key":"k","fileName":"k.wav"}""")?.fileName)
    }

    @Test
    fun invalidCoverFileNameBecomesNull() {
        assertNull(parse("""{"key":"k","fileName":"k.mp3","coverFileName":"k.png"}""")?.coverFileName)
        assertNull(parse("""{"key":"k","fileName":"k.mp3","coverFileName":"../k.jpg"}""")?.coverFileName)
        val ok = parse("""{"key":"k","fileName":"k.mp3","coverFileName":"k_1-x.jpg"}""")
        assertEquals("k_1-x.jpg", ok?.coverFileName)
    }

    @Test
    fun numbersKeepNegativesAndWrongTypesBecomeZero() {
        val negative = parse("""{"key":"k","fileName":"k.mp3","bytes":-5,"savedAt":-7}""")
        assertEquals(-5L, negative?.bytes)
        assertEquals(-7L, negative?.savedAt)
        val fraction = parse("""{"key":"k","fileName":"k.mp3","bytes":1.9,"savedAt":2.9}""")
        assertEquals(1L, fraction?.bytes)
        assertEquals(2L, fraction?.savedAt)
        val text = parse("""{"key":"k","fileName":"k.mp3","bytes":"5","savedAt":"7"}""")
        assertEquals(0L, text?.bytes)
        assertEquals(0L, text?.savedAt)
        assertEquals(0L, parse("""{"key":"k","fileName":"k.mp3","bytes":null}""")?.bytes)
        assertEquals(Long.MAX_VALUE, parse("""{"key":"k","fileName":"k.mp3","bytes":1e30}""")?.bytes)
    }

    @Test
    fun wrongTypedTextFieldsBecomeEmpty() {
        val d =
            parse(
                """{"key":"k","fileName":"k.mp3","title":5,"artists":[],"album":{},""" +
                    """"duration":3,"url":true,"cover":null}""",
            )
        assertNotNull(d)
        assertEquals("", d.track.title)
        assertEquals("", d.track.artistText)
        assertEquals("", d.track.album)
        assertNull(d.track.durationSeconds)
        assertNull(d.track.externalUrl)
        assertNull(d.track.coverUrl)
    }

    @Test
    fun indexKeepsOrderIgnoresVersionAndKeepsDuplicateKeys() {
        val normal =
            readDownloads(
                json("""{"version":1,"items":[{"key":"a","fileName":"a.mp3"},{"key":"b","fileName":"b.m4a"}]}"""),
            )
        assertEquals(listOf("a", "b"), normal.items.map { it.key })
        assertEquals(StorageHealth.Ok, normal.health)

        val v2 = readDownloads(json("""{"version":2,"items":[{"key":"a","fileName":"a.mp3"}]}"""))
        assertEquals(1, v2.items.size)
        assertEquals(StorageHealth.Ok, v2.health)
        assertEquals(1, readDownloads(json("""{"items":[{"key":"a","fileName":"a.mp3"}]}""")).items.size)

        val dup =
            readDownloads(
                json(
                    """{"version":1,"items":[{"key":"a","fileName":"a.mp3","title":"1"},""" +
                        """{"key":"a","fileName":"a.m4a","title":"2"}]}""",
                ),
            )
        assertEquals(listOf("1", "2"), dup.items.map { it.track.title })
        assertEquals(StorageHealth.Ok, dup.health)
    }

    @Test
    fun brokenEntriesAreDroppedAndMarkRecovered() {
        val r =
            readDownloads(
                json(
                    """{"version":1,"items":[{"key":"a","fileName":"a.mp3"},""" +
                        """{"key":"../x","fileName":"x.mp3"},5,null]}""",
                ),
            )
        assertEquals(listOf("a"), r.items.map { it.key })
        assertEquals(StorageHealth.Recovered, r.health)
    }

    @Test
    fun invalidWrappersGiveEmptyRecovered() {
        for (text in listOf("""{"version":1,"items":{}}""", """{"version":1}""", "5", "null", "[]")) {
            val r = readDownloads(json(text))
            assertTrue(r.items.isEmpty(), text)
            assertEquals(StorageHealth.Recovered, r.health, text)
        }
    }

    @Test
    fun metaIsUsedOnlyWhenKeyMatches() {
        val element = json(full)
        assertEquals("sp-abc", parseDownloadMeta(element, "sp-abc")?.key)
        assertNull(parseDownloadMeta(element, "sp-other"))
        assertNull(parseDownloadMeta(json("""{"key":"../x","fileName":"x.mp3"}"""), "../x"))
    }

    @Test
    fun findDownloadMatchesByDerivedKeyAndTakesTheFirst() {
        val items =
            readDownloads(
                json(
                    """{"version":1,"items":[""" +
                        """{"key":"sp-abc","fileName":"sp-abc.mp3","title":"pertama"},""" +
                        """{"key":"sp-abc","fileName":"sp-abc.m4a","title":"kedua"},""" +
                        """{"key":"tt-708phk","fileName":"tt-708phk.mp3","title":"Judul","bytes":10}]}""",
                ),
            ).items
        fun track(
            title: String,
            url: String?,
        ) = Track(TrackId("x"), title, "Artis", "", null, null, url, null)

        assertEquals("pertama", items.findDownload(track("Lain", "https://open.spotify.com/track/abc"))?.track?.title)
        assertEquals("Judul", items.findDownload(track("Judul", null))?.track?.title)
        assertNull(items.findDownload(track("Tak ada", null)))
        assertEquals(10L, items.totalBytes())
    }
}
