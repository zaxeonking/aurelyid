package com.musicverse.shared.domain.download.finish

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Menulis MP3/M4A sintetis ke berkas sementara, menyematkan tag, lalu membaca balik. Logikanya dicocokkan dengan
 * cermin Python (`16-5-tag-mirror.py`); Kotlin sendiri BELUM dikompilasi/dijalankan.
 */
class AudioTagWriterTest {
    private val temps = mutableListOf<File>()

    @AfterTest
    fun cleanUp() {
        temps.forEach { it.delete() }
    }

    private fun tempFile(bytes: ByteArray): File =
        File.createTempFile("mv-tag", ".bin").also {
            temps += it
            it.writeBytes(bytes)
        }

    private fun box(
        type: String,
        vararg parts: ByteArray,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(ByteBuffer.allocate(4).putInt(8 + parts.sumOf { it.size }).array())
        out.write(type.toByteArray(Charsets.ISO_8859_1))
        parts.forEach { out.write(it) }
        return out.toByteArray()
    }

    private fun int32(v: Int) = ByteBuffer.allocate(4).putInt(v).array()

    /** ftyp + moov(trak/mdia/minf/stbl/stco -> mdat) + mdat. Offset stco menunjuk awal isi mdat. */
    private fun syntheticMp4(
        audio: ByteArray,
        withUdta: Boolean = false,
    ): ByteArray {
        val ftyp = box("ftyp", "M4A ".toByteArray(), int32(0), "M4A mp42isom".toByteArray())

        fun moov(offset: Int): ByteArray {
            val stco = box("stco", int32(0), int32(1), int32(offset))
            val tree = box("trak", box("mdia", box("minf", box("stbl", stco))))
            val udta = if (withUdta) box("udta", box("free", ByteArray(40))) else ByteArray(0)
            return box("moov", box("mvhd", ByteArray(100)), tree, udta)
        }
        val moovSize = moov(0).size
        val mdatStart = ftyp.size + moovSize
        return ftyp + moov(mdatStart + 8) + box("mdat", audio)
    }

    /** Offset chunk pertama di `stco` berkas [mp4]; -1 bila tak ada. */
    private fun firstChunkOffset(mp4: ByteArray): Int {
        for (i in 0 until mp4.size - 16) {
            if (String(mp4, i, 4, Charsets.ISO_8859_1) == "stco") return ByteBuffer.wrap(mp4, i + 12, 4).int
        }
        return -1
    }

    private val audio = ByteArray(2000) { (it % 251).toByte() }
    private val tags = AudioTags(title = "Judul", artist = "Artis", album = "Album")

    @Test
    fun emptyTagsOrUnsupportedContainerLeaveFileAlone() {
        val f = tempFile(syntheticMp4(audio))
        val before = f.readBytes()
        assertFalse(AudioTagWriter.tag(f, AudioContainer("m4a", "audio/mp4"), AudioTags()))
        assertFalse(AudioTagWriter.tag(f, AudioContainer("ogg", "audio/ogg"), tags))
        assertContentEquals(before, f.readBytes())
        assertFalse(File(f.path + ".tagging").exists())
    }

    @Test
    fun mp4TagKeepsChunkOffsetsPointingAtAudio() {
        val f = tempFile(syntheticMp4(audio))
        assertTrue(AudioTagWriter.tag(f, AudioContainer("m4a", "audio/mp4"), tags))
        val out = f.readBytes()
        val text = String(out, Charsets.ISO_8859_1)
        for (name in listOf("udta", "meta", "ilst", "hdlr", "mdir", "Judul", "Artis", "Album")) {
            assertTrue(name in text, name)
        }
        val offset = firstChunkOffset(out)
        assertContentEquals(audio, out.copyOfRange(offset, offset + audio.size))
        assertFalse(File(f.path + ".tagging").exists())
    }

    @Test
    fun mp4OldUdtaIsReplacedNotDuplicated() {
        val f = tempFile(syntheticMp4(audio, withUdta = true))
        assertTrue(AudioTagWriter.tag(f, AudioContainer("m4a", "audio/mp4"), tags))
        val out = f.readBytes()
        val text = String(out, Charsets.ISO_8859_1)
        assertEquals(1, Regex("udta").findAll(text).count())
        assertFalse("free" in text.substringAfter("moov").substringBefore("mdat"))
        val offset = firstChunkOffset(out)
        assertContentEquals(audio, out.copyOfRange(offset, offset + audio.size))
    }

    @Test
    fun mp4WithoutMoovIsNotTagged() {
        val f = tempFile(box("ftyp", "M4A ".toByteArray(), int32(0)) + box("mdat", audio))
        assertFalse(AudioTagWriter.tag(f, AudioContainer("m4a", "audio/mp4"), tags))
    }

    @Test
    fun brokenBoxThrowsAndFileStaysIntact() {
        val good = syntheticMp4(audio)
        val broken = good.copyOf(good.size - 10)
        val f = tempFile(broken)
        val failed = runCatching { AudioTagWriter.tag(f, AudioContainer("m4a", "audio/mp4"), tags) }.isFailure
        assertTrue(failed)
        assertContentEquals(broken, f.readBytes())
        assertFalse(File(f.path + ".tagging").exists())
    }

    @Test
    fun mp3GetsId3v24HeaderAndKeepsAudio() {
        val mp3 = byteArrayOf(0xFF.toByte(), 0xFB.toByte()) + ByteArray(998) { 7 }
        val f = tempFile(mp3)
        assertTrue(AudioTagWriter.tag(f, AudioContainer("mp3", "audio/mpeg"), tags))
        val out = f.readBytes()
        assertEquals("ID3", String(out, 0, 3, Charsets.ISO_8859_1))
        assertEquals(4, out[3].toInt())
        val size = (out[6].toInt() shl 21) or (out[7].toInt() shl 14) or (out[8].toInt() shl 7) or out[9].toInt()
        assertContentEquals(mp3, out.copyOfRange(10 + size, out.size))
        val frames = String(out, 10, size, Charsets.ISO_8859_1)
        for (id in listOf("TIT2", "TPE1", "TALB")) assertTrue(id in frames, id)
    }

    @Test
    fun mp3OldId3IsReplaced() {
        val oldHead = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, 0, 20)
        val old = oldHead + ByteArray(20) { 1 }
        val frames = byteArrayOf(0xFF.toByte(), 0xFB.toByte()) + ByteArray(498) { 5 }
        val f = tempFile(old + frames)
        assertTrue(AudioTagWriter.tag(f, AudioContainer("mp3", "audio/mpeg"), AudioTags(title = "Baru")))
        val out = f.readBytes()
        val size = (out[6].toInt() shl 21) or (out[7].toInt() shl 14) or (out[8].toInt() shl 7) or out[9].toInt()
        assertContentEquals(frames, out.copyOfRange(10 + size, out.size))
        assertEquals(1, Regex("ID3").findAll(String(out, 0, 10 + size, Charsets.ISO_8859_1)).count())
    }

    @Test
    fun id3FramesEmbedCoverWithMimeAndFrontCoverType() {
        val png = byteArrayOf(0x89.toByte(), 80, 78, 71, 0, 0, 0, 0, 1, 2, 3)
        val frames = AudioTagWriter.id3Frames(AudioTags(cover = png))!!
        val text = String(frames, Charsets.ISO_8859_1)
        assertTrue(text.startsWith("APIC"))
        assertTrue("image/png" in text)
        assertEquals(null, AudioTagWriter.id3Frames(AudioTags(cover = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9))))
    }
}
