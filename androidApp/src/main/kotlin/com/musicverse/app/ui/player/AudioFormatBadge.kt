package com.musicverse.app.ui.player

/** Label codec dari MIME stream asli. Tidak menyimpulkan lossless dari bitrate. */
internal fun audioFormatBadge(mime: String?, bitrate: Int): String? {
    val value = mime?.lowercase()?.trim()?.takeIf { it.startsWith("audio/") } ?: return null
    val codec = when {
        value.contains("flac") -> "FLAC"
        value.contains("alac") -> "ALAC"
        value.contains("wav") || value.contains("wave") -> "WAV"
        value.contains("pcm") -> "PCM"
        value.contains("opus") -> "OPUS"
        value.contains("mp4a") || value.contains("aac") || value.contains("mp4") -> "AAC"
        value.contains("mpeg") || value.contains("mp3") -> "MP3"
        value.contains("vorbis") -> "VORBIS"
        value.contains("ac3") -> "AC3"
        else -> return null
    }
    val lossless = codec in setOf("FLAC", "ALAC", "WAV", "PCM")
    val rate = if (bitrate > 0) " · ${bitrate / 1000} kbps" else ""
    return codec + if (lossless) " · LOSSLESS" else rate
}
