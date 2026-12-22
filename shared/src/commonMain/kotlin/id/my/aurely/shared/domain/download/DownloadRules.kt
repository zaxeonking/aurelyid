package id.my.aurely.shared.domain.download

import id.my.aurely.shared.core.text.collapseJsWhitespace
import id.my.aurely.shared.core.text.jsRound
import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.audio.isLikelyClip
import id.my.aurely.shared.domain.audio.strictDurationProblem
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.isLocalTrackUrl
import kotlin.math.abs
import kotlin.math.min

const val MIN_BYTES_PER_SEC_STRICT: Long = 11_000L
const val MAX_BYTES_PER_SEC_STRICT: Long = 42_000L

const val REMOTE_LOCAL_DRIFT_S: Double = 3.0

const val NET_RETRY_MAX: Int = 12
const val NET_RETRY_DELAY_MS: Long = 2_000L
const val NET_RETRY_MAX_DELAY_MS: Long = 10_000L

const val OFFLINE_WAIT_MS: Long = 10L * 60_000L

const val MISMATCH_ROUNDS_MAX: Int = 5
const val MISMATCH_RETRY_DELAY_MS: Long = 1_500L

const val BAD_SIGNAL_TEXT: String = "Weak signal, download failed. Try again when the connection is better."

const val DEFAULT_FAILURE_TEXT: String = "Download failed."

private const val EXPORT_NAME_MAX = 120
private const val TRUNCATION_TOLERANCE = 0.99

fun networkRetryDelayMs(attempt: Int): Long = min(NET_RETRY_MAX_DELAY_MS, NET_RETRY_DELAY_MS * attempt)

enum class HeldReason(
    val text: String,
) {
    Wifi("Wi-Fi"),
    Charging("charging"),
    WifiAndCharging("Wi-Fi and charging"),
}

fun heldReason(
    settings: DownloadSettings,
    cellular: Boolean,
    unplugged: Boolean,
): HeldReason? {
    val wifi = settings.wifiOnly && cellular
    val charge = settings.chargingOnly && unplugged
    return when {
        wifi && charge -> HeldReason.WifiAndCharging
        wifi -> HeldReason.Wifi
        charge -> HeldReason.Charging
        else -> null
    }
}

fun isHeldByConditions(
    settings: DownloadSettings,
    cellular: Boolean,
    unplugged: Boolean,
): Boolean = heldReason(settings, cellular, unplugged) != null

fun resumeHintText(reason: HeldReason): String =
    when (reason) {
        HeldReason.Charging -> "the phone is charging"
        HeldReason.Wifi -> "connected to Wi-Fi"
        HeldReason.WifiAndCharging -> "connected to Wi-Fi and charging"
    }

fun decideEnqueue(
    track: Track,
    downloadedKeys: Set<String>,
    transfers: Map<String, Transfer>,
): EnqueueResult {
    if (isLocalTrackUrl(track.externalUrl)) return EnqueueResult.Already
    val key = downloadKeyOf(track)
    if (key in downloadedKeys) return EnqueueResult.Already
    val current = transfers[key]
    if (current != null && current.status != TransferStatus.Error) return EnqueueResult.Busy
    return EnqueueResult.Queued
}

data class BulkEnqueueResult(
    val queued: Int = 0,
    val already: Int = 0,
    val busy: Int = 0,
    val unsupported: Boolean = false,
)

fun bulkDownloadText(result: BulkEnqueueResult): String {
    if (result.unsupported) return "Downloads are only available in the Android app"
    if (result.queued == 0) return if (result.already > 0) "All songs are already downloaded" else "Songs are already downloading"
    val skipped = result.already + result.busy
    val note = if (skipped > 0) " ($skipped skipped)" else ""
    return "Downloading ${result.queued} ${songsWord(result.queued)}$note. Track progress in the notification or the Downloads tab"
}

data class SavedDownloadQueue(
    val queue: List<Track>,
    val failed: List<FailedDownload>,
)

data class RestoredDownloadQueue(
    val jobs: List<DownloadJob>,
    val failed: List<FailedDownload>,
) {
    val restored: Int get() = jobs.size

    val startPaused: Boolean get() = jobs.isNotEmpty()
}

fun restoreDownloadQueue(
    saved: SavedDownloadQueue,
    downloadedKeys: Set<String>,
): RestoredDownloadQueue {
    val seen = HashSet<String>(downloadedKeys)
    val failed = ArrayList<FailedDownload>()
    for (entry in saved.failed) {
        if (seen.add(downloadKeyOf(entry.track))) failed.add(entry)
    }
    val jobs = ArrayList<DownloadJob>()
    for (track in saved.queue) {
        val key = downloadKeyOf(track)
        if (seen.add(key)) jobs.add(DownloadJob(track, key))
    }
    return RestoredDownloadQueue(jobs, failed)
}

fun sessionLine(
    total: Int,
    done: Int,
    failed: Int,
): String = if (total > 1) "Song ${min(done + failed + 1, total)} of $total" else "Downloading song"

fun finishSessionText(
    done: Int,
    failed: Int,
): String? =
    when {
        done + failed == 0 -> null
        failed == 0 -> if (done == 1) "1 song downloaded" else "$done songs downloaded"
        else -> "$done done, $failed failed. Open Downloads to see details."
    }

fun progressPercent(
    bytes: Long,
    contentLength: Long,
): Int? {
    if (contentLength <= 0L) return null
    return min(100L, jsRound(bytes.toDouble() / contentLength.toDouble() * 100.0)).toInt()
}

data class DownloadProblem(
    val reason: String,
    val retrySame: Boolean = false,
)

fun checkDownloadedFile(
    bytes: Long,
    expectedSeconds: Int?,
    actualSeconds: Double?,
    remoteSeconds: Double?,
    declaredBytes: Long,
    free: Boolean = false,
): DownloadProblem? {
    if (bytes < MIN_VALID_DOWNLOAD_BYTES) return DownloadProblem("The downloaded file is invalid (too small).")
    if (declaredBytes > 0L && bytes.toDouble() < declaredBytes.toDouble() * TRUNCATION_TOLERANCE) {
        return DownloadProblem("Download was cut off ($bytes of $declaredBytes bytes).", retrySame = true)
    }
    if (!free && isTooSmallForDuration(bytes, expectedSeconds)) {
        return DownloadProblem("The downloaded file is too small for the song's length, likely a preview clip.")
    }
    val expected = expectedSeconds?.toDouble()
    if (actualSeconds != null) {
        if (!free) {
            strictDurationProblem(actualSeconds, expected)?.let { return DownloadProblem(it) }
            if (isLikelyClip(actualSeconds, expected)) {
                return DownloadProblem("Audio length (${jsRound(actualSeconds)} s) suggests a preview clip.")
            }
        }
        if (!free && remoteSeconds != null && abs(actualSeconds - remoteSeconds) > REMOTE_LOCAL_DRIFT_S) {
            return DownloadProblem(
                "File length (${jsRound(actualSeconds)} s) does not match the source " +
                    "(${jsRound(remoteSeconds)} s), download is incomplete.",
                retrySame = true,
            )
        }
    }
    if (free) return null
    val reference = actualSeconds ?: expected
    if (reference == null || reference <= 0.0) {
        return DownloadProblem("Song length is unknown and the file cannot be verified.")
    }
    val rate = bytes.toDouble() / reference
    if (rate < MIN_BYTES_PER_SEC_STRICT || rate > MAX_BYTES_PER_SEC_STRICT) {
        return DownloadProblem(
            "File size is unusual for its length (${jsRound(rate * 8.0 / 1000.0)} kbps), " +
                "it may not be the intended song.",
        )
    }
    return null
}

fun exportDisplayName(
    track: Track,
    ext: String,
): String {
    fun clean(text: String): String =
        text
            .map { if (it in "\\/:*?\"<>|" || it.code <= 0x1F) ' ' else it }
            .joinToString("")
            .collapseJsWhitespace()
            .trimJs()
    val joined = listOf(track.artistText, track.title).filter { it.isNotEmpty() }.joinToString(" - ")
    val base = clean(joined).take(EXPORT_NAME_MAX).trimJs()
    return "${base.ifEmpty { "Aurely" }}.$ext"
}

fun mimeForExtension(ext: String): String =
    when (ext) {
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        "webm" -> "audio/webm"
        "wav" -> "audio/wav"
        else -> "audio/mpeg"
    }

internal fun songsWord(n: Int): String = if (n == 1) "song" else "songs"
