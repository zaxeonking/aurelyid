package com.musicverse.shared.domain.download

import com.musicverse.shared.domain.track.Track

/**
 * Model antrean unduhan (`Transfer`/`OfflineState` di `native/offline.ts`, `Job` di `native/downloads.ts`). Hanya
 * data; aturannya ada di `DownloadRules.kt` dan mesin antrean di Fase 16.2.
 */

/**
 * Kualitas unduhan BARU (`plugins/quality.ts`): [High] bitrate tertinggi (bawaan), [Normal] mendekati 128 kbps,
 * [Low] mendekati 64 kbps. Hanya berlaku untuk sumber plugin; lagu yang sudah diunduh tidak berubah.
 */
enum class DownloadQuality(
    val storedName: String,
) {
    High("high"),
    Normal("normal"),
    Low("low"),
    ;

    companion object {
        /** Padanan `isDownloadQuality`: nama persis, selain itu null. */
        fun fromStoredName(name: String?): DownloadQuality? = entries.firstOrNull { it.storedName == name }
    }
}

val DEFAULT_DOWNLOAD_QUALITY: DownloadQuality = DownloadQuality.High

/**
 * Setelan unduhan (`musicverse:download-settings:v1`). Semua MATI kecuali [quality] = [DownloadQuality.High].
 * [thirdPartyFallback]: cadangan terakhir bila YouTube tak menemukan yang cocok (belum dipakai sebelum Fase 18).
 */
data class DownloadSettings(
    val wifiOnly: Boolean = false,
    val chargingOnly: Boolean = false,
    val exportMusic: Boolean = false,
    val quality: DownloadQuality = DEFAULT_DOWNLOAD_QUALITY,
    val thirdPartyFallback: Boolean = false,
)

/** Bawaan aplikasi untuk instalasi baru: Wi-Fi saja + ekspor ke folder Musik menyala. */
val APP_DEFAULT_DOWNLOAD_SETTINGS: DownloadSettings = DownloadSettings(wifiOnly = true, exportMusic = true)

/** Tahap satu lagu di antrean (`TransferStatus`). Lagu selesai keluar dari daftar ini dan masuk daftar unduhan. */
enum class TransferStatus { Queued, Resolving, Downloading, Error }

/**
 * Keadaan satu lagu yang belum selesai (`Transfer`). [percent] 0..100 hanya bermakna saat [TransferStatus.Downloading]
 * dan ukuran total diketahui, selain itu null. [forced] = dipilih "unduh sekarang" (jalan walau dijeda/syarat belum
 * terpenuhi); [held] = ditahan satu per satu oleh pengguna.
 */
data class Transfer(
    val key: String,
    val status: TransferStatus,
    val percent: Int? = null,
    val title: String? = null,
    val bytes: Long? = null,
    val total: Long? = null,
    val message: String? = null,
    val forced: Boolean = false,
    val held: Boolean = false,
)

/**
 * Satu lagu di antrean (`Job`). [key] = [downloadKeyOf]. Pilihan sumber manual (`manual`) dan sumber yang dilewati
 * (`avoid`) tidak dibawa: keduanya menunggu pencocok sumber (Fase 18, D16-5).
 */
data class DownloadJob(
    val track: Track,
    val key: String,
    val forced: Boolean = false,
    val held: Boolean = false,
    /** Pengguna membatalkan lagu yang SEDANG berjalan; pengunduh berhenti lalu lagu dibuang dari antrean. */
    val cancelled: Boolean = false,
)

/** Unduhan gagal yang disimpan supaya bisa dicoba lagi tanpa membuka playlist asalnya. */
data class FailedDownload(
    val track: Track,
    val message: String,
)

/** Hasil menambah lagu ke antrean (`EnqueueResult`). [Unsupported] = platform tanpa unduhan, diputuskan pemanggil. */
enum class EnqueueResult { Queued, Already, Busy, Unsupported }
