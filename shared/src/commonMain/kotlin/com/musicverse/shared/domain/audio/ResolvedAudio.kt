package com.musicverse.shared.domain.audio

import kotlin.jvm.JvmInline

/**
 * Penyedia audio, mis. `plugin:ytmusic` (kontrak: `05` §3.6; legacy `ApiSourceName`). Berbeda dari `PlaylistKind`,
 * yaitu asal DAFTAR lagu.
 */
@JvmInline
value class AudioSourceId(
    val value: String,
) {
    /** Legacy `avoidKeyOf` hanya mengenali kunci berawalan `plugin:`. */
    val isPlugin: Boolean get() = value.startsWith(PLUGIN_PREFIX)

    companion object {
        const val PLUGIN_PREFIX = "plugin:"

        fun plugin(pluginId: String): AudioSourceId = AudioSourceId("$PLUGIN_PREFIX$pluginId")
    }
}

/**
 * Bekal unduhan langsung (legacy `directUrl`/`directUserAgent`/`ytVideoId`): URL stream ASLI dari sumber (bukan URL
 * proxy lokal), User-Agent yang diminta sumbernya, dan id video YouTube di baliknya.
 *
 * [directUrl] sementara dan bisa kedaluwarsa; tidak pernah disimpan. [toString] sengaja tidak memuatnya.
 */
data class DirectDownloadHandoff(
    val directUrl: String,
    val userAgent: String?,
    val videoId: String?,
) {
    override fun toString(): String = "DirectDownloadHandoff(userAgent=$userAgent, videoId=$videoId)"
}

/**
 * Hasil resolve audio untuk satu lagu (kontrak: `05` §3.6; padanan field audio pada `PlaybackInfo` legacy).
 *
 * Metadata lagu (judul, artis, sampul) TIDAK ada di sini: itu milik `Track`. Legacy mengisinya ulang dari hit
 * sumber audio, tetapi UI memakai `Track` dari playlist.
 *
 * [toString] sengaja tidak memuat [streamUrl] atau URL pada [handoff], supaya tidak bocor lewat log atau pesan tes.
 */
data class ResolvedAudio(
    /** Sementara; TIDAK PERNAH disimpan (legacy `library.ts`). */
    val streamUrl: String,
    val source: AudioSourceId?,
    /** dB relatif acuan YouTube (positif = lebih keras); null = tidak diketahui. Dipakai normalisasi volume. */
    val loudnessDb: Double?,
    /** Durasi (detik) hasil baca metadata audio, untuk mencocokkan ulang dengan berkas unduhan. */
    val probedDurationSeconds: Double?,
    /** Dipilih pengguna sendiri (Cari manual): bebas pemeriksaan judul/artis/durasi. */
    val manualPick: Boolean,
    val handoff: DirectDownloadHandoff?,
    /** MIME format stream yang dipilih penyedia; null bila sumber tidak memberi metadata. */
    val formatMime: String? = null,
    /** Bitrate stream asli dalam bit/detik; 0 bila tidak diketahui. */
    val bitrate: Int = 0,
    /** Informasi sumber dari pemeriksaan byte (mis. FLAC STREAMINFO); bukan output DAC. */
    val sourceCodec: String? = null,
    val sourceSampleRateHz: Int? = null,
    val sourceChannels: Int? = null,
    val sourceBitDepth: Int? = null,
    val sourceQuality: String? = null,
) {
    override fun toString(): String =
        "ResolvedAudio(source=$source, loudnessDb=$loudnessDb, probedDurationSeconds=$probedDurationSeconds, " +
            "manualPick=$manualPick, hasHandoff=${handoff != null})"
}

/**
 * Padanan `avoidKeyOf` legacy: kunci sumber untuk daftar `avoid` saat mencoba ulang, atau null bila tidak diketahui
 * (mis. lagu offline) atau bukan plugin.
 */
fun ResolvedAudio.avoidKey(): AudioSourceId? = source?.takeIf { it.isPlugin }
