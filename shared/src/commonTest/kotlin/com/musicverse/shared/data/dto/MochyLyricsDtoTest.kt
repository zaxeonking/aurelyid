package com.musicverse.shared.data.dto

import com.musicverse.shared.domain.lyrics.LyricWord
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalEncodingApi::class)
class MochyLyricsDtoTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun inflateFixedHuffmanHello() {
        val z = bytes(0x78, 0x9c, 0xcb, 0x48, 0xcd, 0xc9, 0xc9, 0x07, 0x00, 0x06, 0x2c, 0x02, 0x15)
        assertEquals("hello", zlibInflateOrNull(z)?.decodeToString())
    }

    @Test
    fun inflateStoredBlockHello() {
        val z = bytes(0x78, 0x01, 0x01, 0x05, 0x00, 0xfa, 0xff, 0x68, 0x65, 0x6c, 0x6c, 0x6f, 0x06, 0x2c, 0x02, 0x15)
        assertEquals("hello", zlibInflateOrNull(z)?.decodeToString())
    }

    @Test
    fun inflateRejectsGarbage() {
        assertNull(zlibInflateOrNull(bytes(0x78, 0x9c, 0xff, 0xff, 0xff)))
        assertNull(zlibInflateOrNull(ByteArray(0)))
    }

    private val key = intArrayOf(0x40, 0x47, 0x61, 0x77, 0x5e, 0x32, 0x74, 0x47, 0x51, 0x36, 0x31, 0x2d, 0xce, 0xd2, 0x6e, 0x69)

    /** Membuat `content` Kugou: zlib (blok stored) -> XOR kunci KRC -> awalan `krc1` -> base64. */
    private fun krcContent(text: String): String {
        val data = text.encodeToByteArray()
        val len = data.size
        val header = bytes(0x78, 0x01, 0x01, len and 0xFF, (len shr 8) and 0xFF, len.inv() and 0xFF, (len.inv() shr 8) and 0xFF)
        val zlib = header + data + ByteArray(4)
        val xored = ByteArray(zlib.size) { (zlib[it].toInt() xor key[it % key.size]).toByte() }
        return Base64.encode("krc1".encodeToByteArray() + xored)
    }

    private val sampleKrc =
        "[id:\$00000000]\n[ar:Test]\n[ti:Song]\n[language:e30=]\n" +
            "[0,2000]<0,500,0>Hel<500,500,0>lo <1000,1000,0>world\n" +
            "[2000,1500]<0,700,0>Second<700,800,0> line\n"

    @Test
    fun decodeKrcRoundTrip() {
        assertEquals(sampleKrc, decodeKrcContent(krcContent(sampleKrc)))
        assertNull(decodeKrcContent("bukan base64!!"))
        assertNull(decodeKrcContent(Base64.encode("krc1".encodeToByteArray())))
    }

    @Test
    fun parseKrcReadsWordTimes() {
        val lines = assertNotNull(parseKrc(sampleKrc))
        assertEquals(2, lines.size)
        assertEquals("Hello world", lines[0].text)
        assertEquals(0.0, lines[0].time)
        assertEquals(2.0, lines[0].end)
        assertEquals(
            listOf(LyricWord(0.0, 0.5, "Hel"), LyricWord(0.5, 1.0, "lo "), LyricWord(1.0, 2.0, "world")),
            lines[0].words,
        )
        assertEquals(2.0, lines[1].time)
        assertEquals(listOf(LyricWord(2.0, 2.7, "Second"), LyricWord(2.7, 3.5, " line")), lines[1].words)
    }

    @Test
    fun parseKrcSkipsCreditLinesAndEmptyInput() {
        val withCredit = "[0,1000]<0,1000,0>作词 : 某人\n[1000,1000]<0,1000,0>Hi\n"
        assertEquals(listOf("Hi"), parseKrc(withCredit)?.map { it.text })
        assertNull(parseKrc("[ar:x]\n[ti:y]\n"))
    }

    @Test
    fun richSyncMergesSpacesAndFillsEnds() {
        val json =
            """[{"ts":1.0,"te":3.0,"l":[{"c":"Hello","o":0.0},{"c":" ","o":0.5},{"c":"world","o":1.0}],"x":"Hello world"}]"""
        val lines = assertNotNull(parseSimpMusicRichSync(json))
        assertEquals(1, lines.size)
        assertEquals("Hello world", lines[0].text)
        assertEquals(listOf(LyricWord(1.0, 2.0, "Hello "), LyricWord(2.0, 3.0, "world")), lines[0].words)
        assertNull(parseSimpMusicRichSync("""{"a":1}"""))
        assertNull(parseSimpMusicRichSync("bukan json"))
    }

    @Test
    fun simpMusicHitsReadArrayOrDataWrapper() {
        val body =
            """{"type":"success","data":[{"songTitle":"A","artistName":"B","durationSeconds":200,"syncedLyrics":"[00:01.00]hi","richSyncLyrics":null},{"songTitle":"X","artistName":"Y"}]}"""
        val hits = parseSimpMusicHits((parseJsonText(body) as com.musicverse.shared.core.result.Outcome.Ok).value)
        assertEquals(1, hits.size)
        assertEquals("A", hits[0].title)
        assertEquals(200.0, hits[0].durationSeconds)
        assertEquals(listOf("hi"), hits[0].toLines()?.map { it.text })
    }

    @Test
    fun kugouCandidatesAndContent() {
        val search =
            """{"status":200,"candidates":[{"id":"42","accesskey":"KEY","song":"S","singer":"Z","duration":180000},{"id":7}]}"""
        val cands = parseKugouCandidates((parseJsonText(search) as com.musicverse.shared.core.result.Outcome.Ok).value)
        assertEquals(1, cands.size)
        assertEquals("42", cands[0].id)
        assertEquals("KEY", cands[0].accessKey)
        assertEquals(180000.0, cands[0].durationMs)
        val download = (parseJsonText("""{"status":200,"content":"QUJD"}""") as com.musicverse.shared.core.result.Outcome.Ok).value
        assertEquals("QUJD", parseKugouContent(download))
    }
}
