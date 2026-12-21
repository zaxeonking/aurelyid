package com.musicverse.shared.domain.download

import com.musicverse.shared.core.text.collapseJsWhitespace
import com.musicverse.shared.core.text.jsRound
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.audio.isLikelyClip
import com.musicverse.shared.domain.audio.strictDurationProblem
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.isLocalTrackUrl
import kotlin.math.abs
import kotlin.math.min

/**
 * Aturan MURNI unduhan dari `downloads.ts`, `offline.ts`, dan `DownloadQueue.java`: syarat jaringan/cas, keputusan
 * menambah ke antrean, pemulihan antrean, teks ringkasan, pemeriksaan berkas, penamaan salinan publik. Tanpa waktu,
 * berkas, atau jaringan: semua masukan datang dari pemanggil (mesin antrean = 16.2, adaptor = 16.4+).
 */

/** Berkas lagu wajar: ~88 sampai ~336 kbps (`MIN/MAX_BYTES_PER_SEC_STRICT`). Di luar itu hampir pasti bukan lagunya. */
const val MIN_BYTES_PER_SEC_STRICT: Long = 11_000L
const val MAX_BYTES_PER_SEC_STRICT: Long = 42_000L

/** Selisih maksimum (detik) antara durasi sumber sebelum diunduh dan durasi berkas hasil unduhan. */
const val REMOTE_LOCAL_DRIFT_S: Double = 3.0

/** Gangguan jaringan saat unduh: dicoba lagi sampai [NET_RETRY_MAX] kali, jeda naik bertahap, lalu menyerah. */
const val NET_RETRY_MAX: Int = 12
const val NET_RETRY_DELAY_MS: Long = 2_000L
const val NET_RETRY_MAX_DELAY_MS: Long = 10_000L

/** Menunggu perangkat online lagi sebelum mencoba ulang (`OFFLINE_WAIT_MS`). */
const val OFFLINE_WAIT_MS: Long = 10L * 60_000L

/** Berkas tidak cocok di semua sumber: semua sumber dicoba lagi dari awal sampai sekian putaran. */
const val MISMATCH_ROUNDS_MAX: Int = 5
const val MISMATCH_RETRY_DELAY_MS: Long = 1_500L

/** Pesan bila gangguan jaringan melampaui [NET_RETRY_MAX]. */
const val BAD_SIGNAL_TEXT: String = "Weak signal, download failed. Try again when the connection is better."

/** Pesan gagal bawaan untuk entri antrean yang dipulihkan tanpa pesan. */
const val DEFAULT_FAILURE_TEXT: String = "Download failed."

private const val EXPORT_NAME_MAX = 120
private const val TRUNCATION_TOLERANCE = 0.99

/** Jeda sebelum percobaan ke-[attempt] (mulai 1): `min(10 dtk, 2 dtk x attempt)`. */
fun networkRetryDelayMs(attempt: Int): Long = min(NET_RETRY_MAX_DELAY_MS, NET_RETRY_DELAY_MS * attempt)

/** Syarat yang belum terpenuhi (`heldReason`). */
enum class HeldReason(
    val text: String,
) {
    Wifi("Wi-Fi"),
    Charging("charging"),
    WifiAndCharging("Wi-Fi and charging"),
}

/**
 * Alasan antrean ditahan sekarang, atau null bila boleh jalan. [cellular]/[unplugged] hanya bermakna bila syaratnya
 * menyala; yang tak terbaca dianggap TIDAK melanggar (pemanggil mengirim false), jadi tidak memblokir unduhan.
 */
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

/** Teks notifikasi "Lanjut otomatis saat ..." untuk [reason] (`downloads.ts`, blok `finally` `pump`). */
fun resumeHintText(reason: HeldReason): String =
    when (reason) {
        HeldReason.Charging -> "the phone is charging"
        HeldReason.Wifi -> "connected to Wi-Fi"
        HeldReason.WifiAndCharging -> "connected to Wi-Fi and charging"
    }

/**
 * Padanan `enqueue` (tanpa efek): lagu lokal dan yang sudah diunduh = [EnqueueResult.Already]; yang sedang diproses
 * (bukan [TransferStatus.Error]) = [EnqueueResult.Busy]; selain itu [EnqueueResult.Queued]. Lagu yang gagal boleh
 * diantre ulang.
 */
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

/** Hitungan hasil mengunduh banyak lagu (`BulkEnqueueResult`). */
data class BulkEnqueueResult(
    val queued: Int = 0,
    val already: Int = 0,
    val busy: Int = 0,
    val unsupported: Boolean = false,
)

/** Padanan `bulkDownloadText`. */
fun bulkDownloadText(result: BulkEnqueueResult): String {
    if (result.unsupported) return "Downloads are only available in the Android app"
    if (result.queued == 0) return if (result.already > 0) "All songs are already downloaded" else "Songs are already downloading"
    val skipped = result.already + result.busy
    val note = if (skipped > 0) " ($skipped skipped)" else ""
    return "Downloading ${result.queued} ${songsWord(result.queued)}$note. Track progress in the notification or the Downloads tab"
}

/** Antrean tersimpan (`musicverse:download-queue:v1`): lagu menunggu (yang sedang berjalan ikut) + yang gagal. */
data class SavedDownloadQueue(
    val queue: List<Track>,
    val failed: List<FailedDownload>,
)

/** Hasil [restoreDownloadQueue]. */
data class RestoredDownloadQueue(
    val jobs: List<DownloadJob>,
    val failed: List<FailedDownload>,
) {
    /** Jumlah lagu menunggu yang dipulihkan. */
    val restored: Int get() = jobs.size

    /** Antrean yang dipulihkan DIJEDA dulu (tidak langsung memakai data); pengguna menekan "Lanjutkan unduhan". */
    val startPaused: Boolean get() = jobs.isNotEmpty()
}

/**
 * Padanan pemulihan di `initDownloads`: daftar gagal dulu, lalu antrean. Lagu yang sudah diunduh ([downloadedKeys]),
 * sudah ada di daftar gagal, atau sudah ada di antrean (kunci [downloadKeyOf] sama) dilewati; yang pertama menang.
 */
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

/** Padanan `sessionLine`: "Lagu 2 dari 12" untuk notifikasi, atau "Mengunduh lagu" bila hanya satu. */
fun sessionLine(
    total: Int,
    done: Int,
    failed: Int,
): String = if (total > 1) "Song ${min(done + failed + 1, total)} of $total" else "Downloading song"

/** Teks notifikasi akhir sesi (`finishSession`); null bila tidak ada yang diproses. */
fun finishSessionText(
    done: Int,
    failed: Int,
): String? =
    when {
        done + failed == 0 -> null
        failed == 0 -> if (done == 1) "1 song downloaded" else "$done songs downloaded"
        else -> "$done done, $failed failed. Open Downloads to see details."
    }

/** Padanan `reportProgress`: persen 0..100 bila ukuran total diketahui ([contentLength] > 0), selain itu null. */
fun progressPercent(
    bytes: Long,
    contentLength: Long,
): Int? {
    if (contentLength <= 0L) return null
    return min(100L, jsRound(bytes.toDouble() / contentLength.toDouble() * 100.0)).toInt()
}

/** Masalah pada berkas hasil unduhan; [retrySame] = gangguan jaringan, sumber yang sama boleh dicoba sekali lagi. */
data class DownloadProblem(
    val reason: String,
    val retrySame: Boolean = false,
)

/**
 * Padanan `checkDownloaded` (tanpa membaca berkas): [actualSeconds] = durasi berkas hasil [probe] platform, null bila
 * tak terbaca. [remoteSeconds] = durasi menurut sumber sebelum diunduh, [declaredBytes] = ukuran yang dijanjikan
 * server (<= 0 = tidak diketahui). [free] = pilihan manual: hanya integritas berkas yang dijaga, durasi playlist tidak
 * dibandingkan. null = lolos. Urutan pemeriksaan sama dengan legacy.
 */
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
    // Podcast (free): hanya integritas berkas yang dijaga (ukuran minimum + ukuran dari server di atas). Durasi dari metadata
    // sumber (YouTube/Apple/RSS) sering meleset jauh dan bitrate podcast rendah/VBR, sehingga aturan lagu (batas KB/dtk,
    // durasi playlist) menolak berkas yang SUDAH 100% lalu mengunduhnya ulang berulang-ulang sampai gagal.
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
        // Podcast (free): perbandingan durasi sumber vs berkas dilewati. Durasi sumber hanya perkiraan dan probe durasi MP3 VBR
        // tanpa header Xing juga meleset; berkas terpotong sungguhan sudah tertangkap cek `declaredBytes` di atas.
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

/** Padanan `exportDisplayName`: "Artis - Judul.ext" salinan publik, tanpa karakter terlarang, maks. 120 huruf. */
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
    return "${base.ifEmpty { "MusicVerse" }}.$ext"
}

/** Padanan `MIME_BY_EXT`; ekstensi tak dikenal = `audio/mpeg`. */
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

/** "song" / "songs" menurut jumlah [n]. */
internal fun songsWord(n: Int): String = if (n == 1) "song" else "songs"
