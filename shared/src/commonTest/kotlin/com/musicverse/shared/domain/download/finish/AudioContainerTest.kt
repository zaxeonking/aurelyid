package com.musicverse.shared.domain.download.finish

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AudioContainerTest {
    private fun head(
        vararg bytes: Int,
        at: Int = 0,
    ): ByteArray {
        val h = ByteArray(16)
        bytes.forEachIndexed { i, b -> h[at + i] = b.toByte() }
        return h
    }

    private fun ascii(
        text: String,
        at: Int = 0,
    ): ByteArray = head(*text.map { it.code }.toIntArray(), at = at)

    @Test
    fun recognisesEachContainer() {
        assertEquals(AudioContainer("m4a", "audio/mp4"), sniffAudioContainer(ascii("ftyp", at = 4)))
        assertEquals(AudioContainer("mp3", "audio/mpeg"), sniffAudioContainer(ascii("ID3")))
        assertEquals(AudioContainer("ogg", "audio/ogg"), sniffAudioContainer(ascii("OggS")))
        assertEquals(AudioContainer("flac", "audio/flac"), sniffAudioContainer(ascii("fLaC")))
        assertEquals(AudioContainer("webm", "audio/webm"), sniffAudioContainer(head(0x1A, 0x45, 0xDF, 0xA3)))
        val wav = ascii("RIFF")
        "WAVE".forEachIndexed { i, c -> wav[8 + i] = c.code.toByte() }
        assertEquals(AudioContainer("wav", "audio/wav"), sniffAudioContainer(wav))
    }

    @Test
    fun mpegSyncSeparatesAdtsFromMp3() {
        // 0xFF 0xF1 = ADTS (lapisan 0); 0xFF 0xFB = MPEG-1 lapisan III.
        assertEquals("aac", sniffAudioContainer(head(0xFF, 0xF1))?.ext)
        assertEquals("mp3", sniffAudioContainer(head(0xFF, 0xFB))?.ext)
        assertEquals("mp3", sniffAudioContainer(head(0xFF, 0xE3))?.ext)
    }

    @Test
    fun htmlAndJsonAreNotAudio() {
        assertNull(sniffAudioContainer("<!DOCTYPE html><html>".encodeToByteArray()))
        assertNull(sniffAudioContainer("{\"error\":\"expired url\"}".encodeToByteArray()))
        assertNull(sniffAudioContainer(ByteArray(16)))
    }

    @Test
    fun shortHeaderIsNotAudio() {
        assertNull(sniffAudioContainer(ascii("ID3"), count = 11))
        assertEquals("mp3", sniffAudioContainer(ascii("ID3"), count = 12)?.ext)
    }

    @Test
    fun recognisesImages() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0, 0, 0, 0, 0)
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0, 0, 0, 0)
        assertEquals("image/jpeg", sniffImageMime(jpeg))
        assertEquals("image/png", sniffImageMime(png))
        assertNull(sniffImageMime("RIFF....WEBP".encodeToByteArray()))
        assertNull(sniffImageMime(byteArrayOf(0xFF.toByte(), 0xD8.toByte())))
        assertNull(sniffImageMime(null))
    }

    @Test
    fun emptyTags() {
        assertTrue(AudioTags().isEmpty)
        assertEquals(false, AudioTags(album = "x").isEmpty)
        assertEquals(false, AudioTags(cover = ByteArray(1)).isEmpty)
    }
}
