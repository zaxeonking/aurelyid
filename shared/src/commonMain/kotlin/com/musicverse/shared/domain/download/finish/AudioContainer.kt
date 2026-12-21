package com.musicverse.shared.domain.download.finish

/** Wadah audio yang dikenali dari BYTE berkas (`AudioFinalizer.Container`). [ext] termasuk `AUDIO_FILE_EXTENSIONS`. */
data class AudioContainer(
    val ext: String,
    val mime: String,
)

/** Metadata yang disematkan (`AudioFinalizer.Tags`); kolom kosong dilewati. [cover] = gambar mentah JPEG/PNG. */
class AudioTags(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val cover: ByteArray? = null,
) {
    val isEmpty: Boolean get() = title.isEmpty() && artist.isEmpty() && album.isEmpty() && cover == null
}

/** Byte header yang dibutuhkan [sniffAudioContainer]. */
const val SNIFF_HEADER_BYTES: Int = 16

private fun ByteArray.u(i: Int): Int = this[i].toInt() and 0xFF

private fun ByteArray.isAscii(
    at: Int,
    text: String,
): Boolean = text.indices.all { this[at + it].toInt() == text[it].code }

/**
 * Padanan `AudioFinalizer.sniff`: mengenali wadah dari [count] byte pertama [header] (butuh >= 12, selain itu null).
 * null = bukan audio yang dikenal (mis. halaman galat HTML/JSON yang tersimpan sebagai lagu). Urutan pemeriksaan
 * sama dengan legacy: `ftyp` (m4a), `ID3`, `OggS`, `fLaC`, EBML (webm), RIFF/WAVE, lalu sinkron MPEG (`0xFF 0xEx`:
 * lapisan 0 = ADTS/aac, selain itu mp3).
 */
fun sniffAudioContainer(
    header: ByteArray,
    count: Int = header.size,
): AudioContainer? {
    val n = minOf(count, header.size)
    if (n < 12) return null
    return when {
        header.isAscii(4, "ftyp") -> AudioContainer("m4a", "audio/mp4")
        header.isAscii(0, "ID3") -> AudioContainer("mp3", "audio/mpeg")
        header.isAscii(0, "OggS") -> AudioContainer("ogg", "audio/ogg")
        header.isAscii(0, "fLaC") -> AudioContainer("flac", "audio/flac")
        header.u(0) == 0x1A && header.u(1) == 0x45 && header.u(2) == 0xDF && header.u(3) == 0xA3 ->
            AudioContainer("webm", "audio/webm")
        header.isAscii(0, "RIFF") && header.isAscii(8, "WAVE") -> AudioContainer("wav", "audio/wav")
        header.u(0) == 0xFF && (header.u(1) and 0xE0) == 0xE0 -> {
            // Bit 1-2 byte kedua = lapisan MPEG; 0 = ADTS (aac), selain itu mp3 tanpa ID3.
            val layer = (header.u(1) shr 1) and 3
            if (layer == 0) AudioContainer("aac", "audio/aac") else AudioContainer("mp3", "audio/mpeg")
        }
        else -> null
    }
}

/** Padanan `sniffImage`: `image/jpeg`, `image/png`, atau null (webp dan lainnya tidak disematkan). */
fun sniffImageMime(data: ByteArray?): String? {
    if (data == null || data.size < 8) return null
    if (data.u(0) == 0xFF && data.u(1) == 0xD8) return "image/jpeg"
    if (data.u(0) == 0x89 && data.isAscii(1, "PNG")) return "image/png"
    return null
}
