package id.my.aurely.shared.domain.download

import id.my.aurely.shared.domain.track.Track

enum class DownloadQuality(
    val storedName: String,
) {
    High("high"),
    Normal("normal"),
    Low("low"),
    ;

    companion object {
        fun fromStoredName(name: String?): DownloadQuality? = entries.firstOrNull { it.storedName == name }
    }
}

val DEFAULT_DOWNLOAD_QUALITY: DownloadQuality = DownloadQuality.High

data class DownloadSettings(
    val wifiOnly: Boolean = false,
    val chargingOnly: Boolean = false,
    val exportMusic: Boolean = false,
    val quality: DownloadQuality = DEFAULT_DOWNLOAD_QUALITY,
    val thirdPartyFallback: Boolean = false,
)

val APP_DEFAULT_DOWNLOAD_SETTINGS: DownloadSettings = DownloadSettings(wifiOnly = true, exportMusic = true)

enum class TransferStatus { Queued, Resolving, Downloading, Error }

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

data class DownloadJob(
    val track: Track,
    val key: String,
    val forced: Boolean = false,
    val held: Boolean = false,
    val cancelled: Boolean = false,
)

data class FailedDownload(
    val track: Track,
    val message: String,
)

enum class EnqueueResult { Queued, Already, Busy, Unsupported }
