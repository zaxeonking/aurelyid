package id.my.aurely.shared.domain.source

import kotlin.math.abs
import kotlin.math.ln

data class SourceHit(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSeconds: Double?,
    val coverUrl: String,
    val videoType: String? = null,
) {
    val isSongRecording: Boolean get() = videoType == VIDEO_TYPE_SONG

    val isOtherVersion: Boolean get() = videoType != null && videoType != VIDEO_TYPE_SONG

    companion object {
        const val VIDEO_TYPE_SONG = "MUSIC_VIDEO_TYPE_ATV"
    }
}

data class StreamSource(
    val url: String,
    val bitrate: Int,
    val mime: String,
    val userAgent: String?,
    val expiresAtMs: Long?,
    val loudnessDb: Double?,
    val sourceCodec: String? = null,
    val sourceSampleRateHz: Int? = null,
    val sourceChannels: Int? = null,
    val sourceBitDepth: Int? = null,
    val sourceQuality: String? = null,
) {
    override fun toString(): String = "StreamSource(mime=$mime, bitrate=$bitrate, expiresAtMs=$expiresAtMs)"
}

data class ManualPick(
    val pluginId: String,
    val pluginName: String,
    val hit: SourceHit,
)

enum class DownloadQuality { High, Normal, Low }

private const val TARGET_NORMAL_BPS = 128_000.0
private const val TARGET_LOW_BPS = 64_000.0

private const val MP4_BONUS = 0.3

fun orderStreamsForQuality(
    streams: List<StreamSource>,
    quality: DownloadQuality,
): List<StreamSource> {
    val monochromeRenditions = streams.filter { it.sourceQuality != null }
    if (monochromeRenditions.isNotEmpty()) {
        val order = when (quality) {
            DownloadQuality.High -> listOf("LOSSLESS", "HIGH", "LOW")
            DownloadQuality.Normal -> listOf("HIGH", "LOW", "LOSSLESS")
            DownloadQuality.Low -> listOf("LOW", "HIGH", "LOSSLESS")
        }
        return monochromeRenditions.sortedBy { stream ->
            stream.sourceQuality?.let(order::indexOf)?.takeIf { it >= 0 } ?: Int.MAX_VALUE
        }
    }
    if (quality == DownloadQuality.High) {
        val opus = streams.filter { it.mime.contains("opus") }.maxByOrNull { it.bitrate } ?: return streams.toList()
        val aac = streams.filter { it.mime.contains("mp4") }.maxOfOrNull { it.bitrate } ?: 0
        if (opus.bitrate < aac * 0.75) return streams.toList()
        return listOf(opus) + streams.filter { it !== opus }
    }
    val target = if (quality == DownloadQuality.Normal) TARGET_NORMAL_BPS else TARGET_LOW_BPS
    fun cost(s: StreamSource): Double =
        if (s.bitrate > 0) {
            abs(ln(s.bitrate / target)) - (if (s.mime.contains("mp4")) MP4_BONUS else 0.0)
        } else {
            Double.POSITIVE_INFINITY
        }
    return streams
        .mapIndexed { index, stream -> Triple(stream, index, cost(stream)) }
        .sortedWith { a, b ->
            if (a.third == b.third) a.second.compareTo(b.second) else if (a.third < b.third) -1 else 1
        }
        .map { it.first }
}
