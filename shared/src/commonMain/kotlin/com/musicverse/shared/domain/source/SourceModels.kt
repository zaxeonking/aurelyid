package com.musicverse.shared.domain.source

import kotlin.math.abs
import kotlin.math.ln

/**
 * Model sumber audio (Fase 18): hasil pencarian satu penyedia ([SourceHit]), satu URL stream ([StreamSource]),
 * pilihan kualitas unduhan ([DownloadQuality]), dan pilihan manual pengguna ([ManualPick]).
 * Padanan `plugins/types.ts` dan `plugins/quality.ts` legacy.
 */

/** Satu hasil pencarian penyedia (legacy `PluginTrackHit`). Id = id video YouTube untuk penyedia YouTube. */
data class SourceHit(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    /** Detik; null = tidak diketahui (siaran langsung tanpa durasi sudah disaring penyedia). */
    val durationSeconds: Double?,
    val coverUrl: String,
    /** Jenis versi YouTube Music (`MUSIC_VIDEO_TYPE_ATV`/`OMV`/`UGC`); null = tidak diketahui. */
    val videoType: String? = null,
) {
    /** Rekaman lagu resmi (audio album), yang durasinya sama dengan lirik dan metadata lagu. */
    val isSongRecording: Boolean get() = videoType == VIDEO_TYPE_SONG

    /** Video klip atau unggahan pengguna: boleh beda intro/outro dari rekaman lagunya. */
    val isOtherVersion: Boolean get() = videoType != null && videoType != VIDEO_TYPE_SONG

    companion object {
        const val VIDEO_TYPE_SONG = "MUSIC_VIDEO_TYPE_ATV"
    }
}

/**
 * Satu URL audio dari penyedia (legacy `StreamSource`). [url] sementara dan bisa kedaluwarsa; [toString] sengaja tidak
 * memuatnya (juga tidak [headers]) supaya tidak bocor lewat log atau pesan tes.
 */
data class StreamSource(
    val url: String,
    /** Bit/detik; 0 = tidak diketahui. */
    val bitrate: Int,
    val mime: String,
    /** Header yang diminta sumber (mis. User-Agent). */
    val userAgent: String?,
    /** Epoch ms URL kedaluwarsa; null = tidak diketahui. */
    val expiresAtMs: Long?,
    /** dB relatif acuan YouTube (positif = lebih keras). */
    val loudnessDb: Double?,
    /** Format dibaca dari byte stream, bukan sekadar label provider; null bila belum diprobe. */
    val sourceCodec: String? = null,
    val sourceSampleRateHz: Int? = null,
    val sourceChannels: Int? = null,
    val sourceBitDepth: Int? = null,
    /** Provider rendition selected by its actual endpoint parameter (LOW/HIGH/LOSSLESS). */
    val sourceQuality: String? = null,
) {
    override fun toString(): String = "StreamSource(mime=$mime, bitrate=$bitrate, expiresAtMs=$expiresAtMs)"
}

/** Hasil pencarian untuk dipilih manual: hasil penyedia + penyedia asalnya (legacy `ManualCandidate`/`ManualPick`). */
data class ManualPick(
    val pluginId: String,
    val pluginName: String,
    val hit: SourceHit,
)

/** Kualitas unduhan (legacy `DownloadQuality`): high = bitrate tertinggi, normal ~128 kbps, low ~64 kbps. */
enum class DownloadQuality { High, Normal, Low }

private const val TARGET_NORMAL_BPS = 128_000.0
private const val TARGET_LOW_BPS = 64_000.0

/**
 * Keunggulan M4A/AAC atas WebM/Opus pada selisih bitrate yang sebanding (skala log; 0,3 ~ 35%): hanya M4A yang bisa
 * diberi tag + sampul, dan M4A paling andal di semua pemutar.
 */
private const val MP4_BONUS = 0.3

/**
 * Mengurutkan stream menurut pilihan kualitas; yang paling sesuai di depan, sisanya tetap tersedia sebagai cadangan.
 * Rendition Monochrome diurutkan menurut endpoint LOW/HIGH/LOSSLESS; provider lain tetap memakai bitrate seperti biasa.
 */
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
        // Pilih yang kualitasnya paling bagus. Opus lebih efisien dari AAC, jadi bitrate AAC dihitung 0,75-nya; AAC yang
        // jauh lebih tinggi tetap menang. Urutan sisanya tidak berubah, jadi tetap ada cadangan.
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
