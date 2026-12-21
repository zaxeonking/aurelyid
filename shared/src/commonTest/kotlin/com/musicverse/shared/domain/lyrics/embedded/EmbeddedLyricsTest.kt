package com.musicverse.shared.domain.lyrics.embedded

import com.musicverse.shared.domain.lyrics.LyricOrigin
import com.musicverse.shared.domain.lyrics.LyricsResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Tes pembaca lirik tag berkas. Berkas dibangun byte demi byte di sini (bukan berkas nyata), mengikuti spesifikasi
 * ID3v2.3/2.4, FLAC, Ogg (RFC 3533 / Opus) dan ISO-BMFF. Kotlin belum dikompilasi/dijalankan.
 */
class EmbeddedLyricsTest {
    // ---- pembangun byte ------------------------------------------------------------------------

    private fun ascii(text: String) = ByteArray(text.length) { text[it].code.toByte() }

    private fun be32(n: Int) = byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte())

    private fun le32(n: Int) = byteArrayOf(n.toByte(), (n ushr 8).toByte(), (n ushr 16).toByte(), (n ushr 24).toByte())

    private fun syncsafe(n: Int) =
        byteArrayOf((n shr 21 and 0x7F).toByte(), (n shr 14 and 0x7F).toByte(), (n shr 7 and 0x7F).toByte(), (n and 0x7F).toByte())

    private fun utf16le(text: String): ByteArray {
        val out = ArrayList<Byte>()
        out += 0xFF.toByte()
        out += 0xFE.toByte()
        for (c in text) {
            out += c.code.toByte()
            out += (c.code ushr 8).toByte()
        }
        return out.toByteArray()
    }

    private fun id3Frame(
        major: Int,
        id: String,
        body: ByteArray,
        flags: Int = 0,
    ): ByteArray {
        val size = if (major == 4) syncsafe(body.size) else be32(body.size)
        return ascii(id) + size + byteArrayOf((flags shr 8).toByte(), flags.toByte()) + body
    }

    private fun id3Tag(
        major: Int,
        frames: List<ByteArray>,
        padding: Int = 0,
        flags: Int = 0,
        unsync: Boolean = false,
    ): ByteArray {
        var payload = frames.fold(ByteArray(0)) { a, b -> a + b } + ByteArray(padding)
        if (unsync) {
            val out = ArrayList<Byte>()
            for (b in payload) {
                out += b
                if (b.toInt() and 0xFF == 0xFF) out += 0
            }
            payload = out.toByteArray()
        }
        return ascii("ID3") + byteArrayOf(major.toByte(), 0, (flags or if (unsync) 0x80 else 0).toByte()) + syncsafe(payload.size) + payload
    }

    /** USLT: pengkodean, bahasa "eng", deskripsi kosong, teks. */
    private fun uslt(
        encoding: Int,
        text: ByteArray,
    ): ByteArray {
        val terminator = if (encoding == 1 || encoding == 2) byteArrayOf(0, 0) else byteArrayOf(0)
        return byteArrayOf(encoding.toByte()) + ascii("eng") + terminator + text
    }

    /** SYLT berwaktu milidetik, UTF-8; tiap entri = teks, null, 4 byte waktu. */
    private fun sylt(entries: List<Pair<Int, String>>): ByteArray {
        var body = byteArrayOf(3) + ascii("eng") + byteArrayOf(2, 1) + byteArrayOf(0) // format ms, jenis lirik, deskripsi kosong
        for ((ms, text) in entries) body += text.encodeToByteArray() + byteArrayOf(0) + be32(ms)
        return body
    }

    private fun vorbisBlock(vararg comments: String): ByteArray {
        var out = le32(1) + ascii("x") + le32(comments.size)
        for (c in comments) {
            val bytes = c.encodeToByteArray()
            out += le32(bytes.size) + bytes
        }
        return out
    }

    private fun flacBlock(
        type: Int,
        body: ByteArray,
        last: Boolean,
    ): ByteArray {
        val header = (type or if (last) 0x80 else 0).toByte()
        return byteArrayOf(header, (body.size shr 16).toByte(), (body.size shr 8).toByte(), body.size.toByte()) + body
    }

    private fun flacFile(vararg comments: String) =
        ascii("fLaC") + flacBlock(0, ByteArray(34), last = false) + flacBlock(4, vorbisBlock(*comments), last = true)

    private fun lacing(length: Int): List<Int> = List(length / 255) { 255 } + (length % 255)

    private fun oggPage(
        segments: List<Int>,
        body: ByteArray,
        continued: Boolean = false,
    ): ByteArray =
        ascii("OggS") + byteArrayOf(0, if (continued) 1 else 0) + ByteArray(8) + ByteArray(4) + ByteArray(4) + ByteArray(4) +
            byteArrayOf(segments.size.toByte()) + ByteArray(segments.size) { segments[it].toByte() } + body

    /** Ogg Opus: halaman 1 = OpusHead, paket komentar dipecah ke dua halaman (seperti tag bersampul besar). */
    private fun opusFile(vararg comments: String): ByteArray {
        val head = ascii("OpusHead") + ByteArray(11)
        val tags = ascii("OpusTags") + vorbisBlock(*comments)
        val segs = lacing(tags.size)
        val firstSegs = segs.take(2)
        val firstBytes = firstSegs.sum()
        return oggPage(lacing(head.size), head) +
            oggPage(firstSegs, tags.copyOfRange(0, firstBytes)) +
            oggPage(segs.drop(2), tags.copyOfRange(firstBytes, tags.size), continued = true)
    }

    private fun box(
        type: String,
        payload: ByteArray,
    ) = be32(8 + payload.size) + ascii(type) + payload

    private fun m4a(text: String?): ByteArray {
        val ftyp = box("ftyp", ascii("M4A ") + ByteArray(4))
        val data = box("data", be32(1) + ByteArray(4) + text.orEmpty().encodeToByteArray())
        val lyr = box("\u00A9lyr", data)
        val ilst = box("ilst", if (text == null) ByteArray(0) else lyr)
        val meta = box("meta", ByteArray(4) + ilst) // kotak penuh: versi + flag
        return ftyp + box("moov", box("udta", meta))
    }

    private fun find(bytes: ByteArray) = EmbeddedLyrics.find(EmbeddedLyrics.sourceOf(bytes))

    // ---- ID3 -----------------------------------------------------------------------------------

    @Test
    fun id3v24Utf8PlainLyrics() {
        val tag = id3Tag(4, listOf(id3Frame(4, "USLT", uslt(3, "Baris satu\nBaris dua".encodeToByteArray()))))
        assertEquals("Baris satu\nBaris dua", find(tag + ByteArray(64)))
    }

    @Test
    fun id3v23Utf16WithBomDecodesNonAscii() {
        val tag = id3Tag(3, listOf(id3Frame(3, "USLT", uslt(1, utf16le("Halo dunia \u00E9\u4E16")))))
        assertEquals("Halo dunia \u00E9\u4E16", find(tag))
    }

    @Test
    fun syltInMillisecondsBecomesLrc() {
        val tag = id3Tag(4, listOf(id3Frame(4, "SYLT", sylt(listOf(1500 to "Hello", 63_250 to "World")))))
        assertEquals("[00:01.50]Hello\n[01:03.25]World", find(tag))
    }

    @Test
    fun syltEntriesWithLineBreaksAreJoinedIntoLines() {
        // gaya per kata: baris baru ditandai awalan \n pada entri pertama baris
        val tag = id3Tag(4, listOf(id3Frame(4, "SYLT", sylt(listOf(1000 to "Hel", 1200 to "lo", 2000 to "\nBye")))))
        assertEquals("[00:01.00]Hello\n[00:02.00]Bye", find(tag))
    }

    @Test
    fun syncedLyricsBeatPlainOnesWhateverTheFrameOrder() {
        val tag =
            id3Tag(
                4,
                listOf(
                    id3Frame(4, "USLT", uslt(3, "teks biasa".encodeToByteArray())),
                    id3Frame(4, "SYLT", sylt(listOf(1000 to "berwaktu"))),
                ),
            )
        assertEquals("[00:01.00]berwaktu", find(tag))
    }

    @Test
    fun txxxLyricsDescriptionIsRead() {
        val body = byteArrayOf(3) + "LYRICS".encodeToByteArray() + byteArrayOf(0) + "[00:02.00]dari TXXX".encodeToByteArray()
        val other = byteArrayOf(3) + "MOOD".encodeToByteArray() + byteArrayOf(0) + "sedih".encodeToByteArray()
        val tag = id3Tag(4, listOf(id3Frame(4, "TXXX", other), id3Frame(4, "TXXX", body)))
        assertEquals("[00:02.00]dari TXXX", find(tag))
    }

    @Test
    fun coverFrameIsSkippedAndLyricsAfterItAreFound() {
        val cover = id3Frame(4, "APIC", ByteArray(300_000) { 7 })
        val tag = id3Tag(4, listOf(cover, id3Frame(4, "USLT", uslt(3, "setelah sampul".encodeToByteArray()))))
        assertEquals("setelah sampul", find(tag))
    }

    @Test
    fun unsynchronisedV23TagIsRestoredBeforeItsFramesAreRead() {
        // Latin-1 "aÿb": byte 0xFF ditulis 0xFF 0x00 oleh unsinkronisasi
        val tag = id3Tag(3, listOf(id3Frame(3, "USLT", uslt(0, byteArrayOf(0x61, 0xFF.toByte(), 0x62)))), unsync = true)
        assertEquals("a\u00FFb", find(tag))
    }

    @Test
    fun compressedFramesAreIgnoredNotMisread() {
        val tag = id3Tag(3, listOf(id3Frame(3, "USLT", uslt(3, "zip".encodeToByteArray()), flags = 0x0080)))
        assertNull(find(tag))
    }

    @Test
    fun id3WithoutLyricFramesIsNull() {
        val tag = id3Tag(4, listOf(id3Frame(4, "TIT2", byteArrayOf(3) + "Judul".encodeToByteArray())))
        assertNull(find(tag))
    }

    // ---- FLAC ----------------------------------------------------------------------------------

    @Test
    fun flacVorbisLyricsComment() {
        assertEquals("satu\ndua", find(flacFile("TITLE=Lagu", "lyrics=satu\ndua")))
    }

    @Test
    fun flacSyncedKeyBeatsPlainKey() {
        assertEquals("[00:01.00]hai", find(flacFile("LYRICS=biasa", "SYNCEDLYRICS=[00:01.00]hai")))
    }

    @Test
    fun flacBehindAnId3TagIsStillRead() {
        val id3 = id3Tag(4, emptyList(), padding = 20)
        assertEquals("dalam flac", find(id3 + flacFile("LYRICS=dalam flac")))
    }

    @Test
    fun flacWithoutLyricsIsNull() {
        assertNull(find(flacFile("TITLE=Lagu", "ARTIST=Aku")))
    }

    // ---- Ogg -----------------------------------------------------------------------------------

    @Test
    fun opusCommentPacketSpanningPagesIsAssembled() {
        val long = "baris panjang ".repeat(60).trim()
        assertEquals(long, find(opusFile("TITLE=Lagu", "LYRICS=$long")))
    }

    @Test
    fun oggVorbisCommentHeaderIsRead() {
        val head = byteArrayOf(1) + ascii("vorbis") + ByteArray(23)
        val comments = byteArrayOf(3) + ascii("vorbis") + vorbisBlock("LYRICS=nyanyian") + byteArrayOf(1)
        val file = oggPage(lacing(head.size), head) + oggPage(lacing(comments.size), comments)
        assertEquals("nyanyian", find(file))
    }

    // ---- MP4 -----------------------------------------------------------------------------------

    @Test
    fun m4aLyricAtom() {
        assertEquals("[00:03.00]dari m4a", find(m4a("[00:03.00]dari m4a")))
    }

    @Test
    fun m4aWithoutLyricAtomIsNull() {
        assertNull(find(m4a(null)))
    }

    // ---- berkas rusak / bukan audio --------------------------------------------------------------

    @Test
    fun unknownOrEmptyFilesAreNull() {
        assertNull(find(ByteArray(0)))
        assertNull(find(ascii("RIFF....WAVEfmt ")))
        assertNull(find(ByteArray(2000) { (it * 31).toByte() }))
    }

    @Test
    fun truncatedTagsNeverThrow() {
        val whole = id3Tag(4, listOf(id3Frame(4, "USLT", uslt(3, "terpotong".encodeToByteArray()))))
        for (cut in 0 until whole.size) find(whole.copyOfRange(0, cut)) // tidak boleh melempar
        val flac = flacFile("LYRICS=terpotong")
        for (cut in 0 until flac.size) find(flac.copyOfRange(0, cut))
        val opus = opusFile("LYRICS=terpotong")
        for (cut in 0 until opus.size) find(opus.copyOfRange(0, cut))
        val mp4 = m4a("terpotong")
        for (cut in 0 until mp4.size) find(mp4.copyOfRange(0, cut))
    }

    @Test
    fun hostileVorbisLengthsAreRejected() {
        val bad = ascii("fLaC") + flacBlock(4, le32(Int.MAX_VALUE) + ByteArray(8), last = true)
        assertNull(find(bad))
        val negative = ascii("fLaC") + flacBlock(4, le32(-5) + ByteArray(8), last = true)
        assertNull(find(negative))
    }

    // ---- teks -> LyricsResult ------------------------------------------------------------------

    @Test
    fun lrcTextBecomesSyncedWithEmbeddedOrigin() {
        val result = assertIs<LyricsResult.Synced>(embeddedLyricsResult("[00:01.50]Satu\n[00:03.00]Dua"))
        assertEquals(LyricOrigin.Embedded, result.source)
        assertEquals(listOf(1.5, 3.0), result.lines.map { it.time })
        assertEquals(listOf("Satu", "Dua"), result.lines.map { it.text })
        assertNull(result.duration)
        assertTrue(!result.wordSynced)
    }

    @Test
    fun elrcWordTagsMarkTheResultWordSynced() {
        val result = assertIs<LyricsResult.Synced>(embeddedLyricsResult("[00:01.00]<00:01.00>Hel<00:01.30>lo<00:01.60>"))
        assertTrue(result.wordSynced)
    }

    @Test
    fun untimedTextBecomesPlainLines() {
        val result = assertIs<LyricsResult.Plain>(embeddedLyricsResult("satu\ndua"))
        assertEquals(listOf("satu", "dua"), result.lines)
        assertEquals(LyricOrigin.Embedded, result.source)
    }

    @Test
    fun blankTextIsNoResult() {
        assertNull(embeddedLyricsResult("  \n "))
    }
}
