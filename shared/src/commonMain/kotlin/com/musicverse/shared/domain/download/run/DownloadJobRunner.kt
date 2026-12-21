package com.musicverse.shared.domain.download.run

import com.musicverse.shared.core.network.NetworkStatus
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.stored.buildDownloadMetaJson
import com.musicverse.shared.domain.audio.AudioSourceId
import com.musicverse.shared.domain.download.BAD_SIGNAL_TEXT
import com.musicverse.shared.domain.download.DEFAULT_FAILURE_TEXT
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.DownloadJob
import com.musicverse.shared.domain.download.DownloadSettings
import com.musicverse.shared.domain.download.JobEvent
import com.musicverse.shared.domain.download.MISMATCH_RETRY_DELAY_MS
import com.musicverse.shared.domain.download.MISMATCH_ROUNDS_MAX
import com.musicverse.shared.domain.download.NET_RETRY_MAX
import com.musicverse.shared.domain.download.OFFLINE_WAIT_MS
import com.musicverse.shared.domain.download.finish.FinishOutcome
import com.musicverse.shared.domain.download.finish.FinishRequest
import com.musicverse.shared.domain.download.networkRetryDelayMs
import com.musicverse.shared.domain.download.transfer.RangeDownloadResult
import com.musicverse.shared.domain.download.transfer.RangeFailure
import com.musicverse.shared.domain.download.transfer.RangeProgress
import com.musicverse.shared.domain.download.transfer.isSourceRejected
import com.musicverse.shared.domain.download.transfer.keepsPartFile
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.domain.track.isSafeHttpUrl
import com.musicverse.shared.search.PODCAST_TRACK_PREFIX
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.min

/** Hasil satu lagu: [Done] sudah tersimpan di indeks, [Interrupted] kembali ke depan antrean (bukan gagal). */
sealed interface JobResult {
    data class Done(
        val download: Download,
    ) : JobResult

    data class Failed(
        val message: String,
    ) : JobResult

    data object Interrupted : JobResult
}

/**
 * Menjalankan satu lagu dari awal sampai akhir; dipisah dari [DownloadJobRunner] supaya pengendali bisa diuji.
 * [shouldAbort] = pengguna menahan/membatalkan lagu INI: berbeda dari [shouldInterrupt], ia juga menghentikan berkas
 * yang sedang diunduh (`.part` tetap, bisa disambung). Lewatkan `{ false }` bila hanya perlu berhenti di titik aman.
 */
fun interface DownloadJobExecutor {
    suspend fun run(
        job: DownloadJob,
        settings: DownloadSettings,
        shouldInterrupt: () -> Boolean,
        shouldAbort: () -> Boolean,
        report: (JobEvent) -> Unit,
    ): JobResult
}

/** Selang periksa titik aman saat menunggu (`pausableSleep`, 250 md) dan saat menunggu jaringan (1 dtk). */
private const val SLEEP_STEP_MS: Long = 250L

/** Selang memeriksa permintaan tahan/batal saat berkas sedang diunduh. */
private const val ABORT_POLL_MS: Long = 150L
private const val ONLINE_POLL_MS: Long = 1_000L

/** Berkas lengkap ditolak (terpotong/durasi meleset) dan diulang dari nol: maksimal sekian kali sebelum lagu dinyatakan gagal. */
private const val REJECT_RETRY_MAX: Int = 2

/**
 * Padanan `downloadOne` (`native/downloads.ts`) tanpa serah-terima ke antrean native (D16-1), pilihan manual, dan
 * sumber cadangan pihak ketiga (D16-5, Fase 18): resolve sumber -> unduh -> periksa/selesaikan -> catat ke indeks.
 * Hitungan percobaan sama dengan legacy **[K]**: gangguan jaringan maks. [NET_RETRY_MAX] (jeda naik, tunggu internet
 * kembali maks. [OFFLINE_WAIT_MS]), putaran "semua sumber tidak cocok" maks. [MISMATCH_ROUNDS_MAX], dan dua kali
 * ditolak berturut-turut = plugin itu dilewati.
 *
 * Titik aman ([shouldInterrupt], `throwIfPaused`): awal tiap putaran, sebelum berkas diunduh, dan selama menunggu.
 * Jeda semua tidak menghentikan berkas yang sedang diunduh (sama dengan legacy), tetapi tahan/batal satu lagu
 * ([shouldAbort]) menghentikannya di tengah; `.part` dibiarkan supaya bisa disambung.
 *
 * Beda dari legacy: (1) [RangeFailure.Io] (disk penuh) gagal seketika dengan pesannya sendiri, bukan diulang 12 kali
 * lalu dilaporkan "sinyal jelek" (D16-15); (2) kegagalan penyelesaian ([FinishOutcome.Failed]) menggagalkan lagu,
 * legacy diam-diam jatuh ke ganti nama biasa tanpa tag (jalur itu hanya untuk APK lama tanpa penyelesai native).
 */
class DownloadJobRunner(
    private val resolver: DownloadSourceResolver,
    private val transfer: FileTransferPort,
    private val finish: suspend (FinishRequest) -> FinishOutcome,
    private val save: suspend (Download) -> Outcome<Unit, *>,
    private val network: NetworkStatus,
    private val clock: Clock,
    /** Video pendamping (episode podcast) yang diunduh bersama audio; null = tanpa video. */
    private val video: VideoCompanionPort? = null,
) : DownloadJobExecutor {
    /** Dilempar di titik aman; ditangkap di [run]. Bukan galat. */
    private class Interrupt : Exception()

    /** Tiga hitungan yang dibawa antar putaran (satu instance per lagu). */
    private class Attempts {
        val avoid = LinkedHashSet<AudioSourceId>()
        var netFailures = 0
        var httpRejects = 0
        var mismatchRounds = 0

        /** Berapa kali berkas yang SUDAH 100% ditolak lalu diunduh ulang dari nol (batas [REJECT_RETRY_MAX]). */
        var rejectRetries = 0

        /** Id video pendamping pekerjaan ini (null = tidak ada) dan apakah video sementaranya sudah lengkap. */
        var videoId: String? = null
        var videoStaged = false

        /** `.part` lama dibuang sekali saat sumber manual pertama kali dipakai (sisa unduhan dari sumber lain tidak boleh disambung). */
        var manualPartCleared = false
    }

    /**
     * Kemajuan gabungan audio + video: persen = (byte audio + byte video) / (total audio + total video). Selama ukuran
     * video belum diketahui (dan video belum selesai/gagal) tidak ada laporan supaya persen tidak melompat turun
     * saat ukuran video baru ketahuan. Video gagal/tidak ada = dihitung audio saja.
     */
    private class CombinedProgress(
        private val key: String,
        private val hasVideo: Boolean,
        private val report: (JobEvent) -> Unit,
    ) {
        private var audioBytes = 0L
        private var audioTotal = 0L
        private var videoBytes = 0L
        private var videoTotal = 0L
        private var videoReady = !hasVideo

        fun audio(
            bytes: Long,
            total: Long,
        ) {
            audioBytes = bytes
            audioTotal = total
            emit()
        }

        fun video(
            bytes: Long,
            total: Long,
        ) {
            videoBytes = bytes
            videoTotal = total
            if (total > 0L) videoReady = true
            emit()
        }

        /** Video selesai/gagal/tidak ada: bukan Done = tidak ikut dihitung. */
        fun videoSettled(result: VideoFetch) {
            if (result != VideoFetch.Done) {
                videoBytes = 0L
                videoTotal = 0L
            }
            videoReady = true
            emit()
        }

        private fun emit() {
            if (!videoReady) return
            val videoPart = videoTotal > 0L
            val total = if (audioTotal > 0L) audioTotal + (if (videoPart) videoTotal else 0L) else 0L
            val bytes = audioBytes + (if (videoPart) videoBytes else 0L)
            report(JobEvent.Progress(key, bytes, total))
        }
    }

    /** Tanpa permintaan henti di tengah berkas (hanya titik aman); dipakai pemanggil lama dan tes. */
    suspend fun run(
        job: DownloadJob,
        settings: DownloadSettings,
        shouldInterrupt: () -> Boolean,
        report: (JobEvent) -> Unit,
    ): JobResult = run(job, settings, shouldInterrupt, { false }, report)

    override suspend fun run(
        job: DownloadJob,
        settings: DownloadSettings,
        shouldInterrupt: () -> Boolean,
        shouldAbort: () -> Boolean,
        report: (JobEvent) -> Unit,
    ): JobResult {
        val attempts = Attempts()
        val result =
            try {
                execute(job, settings, shouldInterrupt, shouldAbort, report, attempts)
            } catch (e: Interrupt) {
                return JobResult.Interrupted
            }
        // Lagu gagal total: video sementaranya (dan pilihan video) ikut dibuang. Done sudah menyimpannya di execute.
        val id = attempts.videoId
        if (result is JobResult.Failed && id != null) video?.discard(id, job.key)
        return result
    }

    @Suppress("CyclomaticComplexMethod", "LongMethod", "ReturnCount")
    private suspend fun execute(
        job: DownloadJob,
        settings: DownloadSettings,
        interrupted: () -> Boolean,
        aborted: () -> Boolean,
        report: (JobEvent) -> Unit,
        a: Attempts,
    ): JobResult {
        val key = job.key
        val track = job.track

        suspend fun sleepSafely(ms: Long) = pausableSleep(ms, interrupted)

        suspend fun waitBeforeRetry() {
            sleepSafely(networkRetryDelayMs(a.netFailures))
            var waited = 0L
            while (!network.isOnline() && waited < OFFLINE_WAIT_MS) {
                sleepSafely(ONLINE_POLL_MS)
                waited += ONLINE_POLL_MS
            }
        }

        /** Gangguan sesaat: hitung, tunggu, lanjut; null = boleh ulang, selain itu lagu gagal. */
        suspend fun transientFailure(): JobResult.Failed? {
            a.netFailures += 1
            if (a.netFailures > NET_RETRY_MAX) return JobResult.Failed(BAD_SIGNAL_TEXT)
            waitBeforeRetry()
            return null
        }

        /** Isi tidak cocok: singkirkan sumbernya, atau (sumber habis) putaran baru. null = boleh ulang. */
        suspend fun mismatch(
            source: AudioSourceId?,
            message: String,
        ): JobResult.Failed? {
            if (source != null && source.isPlugin && source !in a.avoid) {
                a.avoid += source
                return null
            }
            a.mismatchRounds += 1
            if (a.mismatchRounds > MISMATCH_ROUNDS_MAX) {
                return JobResult.Failed(message.ifBlank { DEFAULT_FAILURE_TEXT })
            }
            a.avoid.clear()
            sleepSafely(MISMATCH_RETRY_DELAY_MS)
            return null
        }

        while (true) {
            if (interrupted()) throw Interrupt()

            // 1. Sumber.
            val found =
                when (
                    val r =
                        resolver.resolve(
                            DownloadSourceRequest(
                                track = track,
                                avoid = a.avoid.toSet(),
                                quality = settings.quality,
                                thirdPartyFallback = settings.thirdPartyFallback,
                            ),
                        )
                ) {
                    is DownloadSourceResult.Found -> r.source
                    is DownloadSourceResult.Failed -> {
                        when (r.kind) {
                            SourceFailureKind.NoAudio ->
                                return JobResult.Failed(r.message.ifBlank { DEFAULT_FAILURE_TEXT })
                            SourceFailureKind.ClipOnly -> mismatch(null, r.message)?.let { return it }
                            SourceFailureKind.Transient -> transientFailure()?.let { return it }
                        }
                        continue
                    }
                }
            if (!isSafeHttpUrl(found.url)) return JobResult.Failed("Invalid audio source.")
            // Pilihan manual = sumber BARU untuk lagu ini: sisa `.part` dari unduhan sebelumnya (sumber otomatis yang gagal)
            // bukan berkas yang sama, jadi menyambungnya menghasilkan berkas rusak yang ditolak lalu diulang dari 0.
            if (found.manual && !a.manualPartCleared) {
                a.manualPartCleared = true
                transfer.deletePart(key)
            }
            // Titik aman terakhir sebelum berkas diunduh (tidak bisa dihentikan di tengah).
            if (interrupted()) throw Interrupt()

            // 2. Unduh audio DAN video bersamaan (satu persen gabungan). Video hanya sampai berkas sementara;
            // baru disimpan bersama audionya di langkah 3.
            report(JobEvent.Downloading(key))
            val plannedVideo = video?.planFor(track, key)
            a.videoId = plannedVideo
            val combined = CombinedProgress(key, plannedVideo != null, report)
            val progress = RangeProgress { bytes, total -> combined.audio(bytes, total) }
            var videoResult: VideoFetch? = null
            // Tahan/batal oleh pengguna menghentikan unduhan di tengah jalan (audio dan video); `.part` dibiarkan.
            val transferred =
                abortable(aborted) {
                    coroutineScope {
                        val videoJob =
                            if (plannedVideo != null && video != null) {
                                async {
                                    video
                                        .fetch(plannedVideo, key) { bytes, total -> combined.video(bytes, total) }
                                        .also { combined.videoSettled(it) }
                                }
                            } else {
                                null
                            }
                        val audioResult = transfer.download(key, found.url, found.userAgent, progress)
                        videoResult = videoJob?.await()
                        audioResult
                    }
                } ?: throw Interrupt()
            a.videoStaged = videoResult == VideoFetch.Done
            val done =
                when (val r = transferred) {
                    is RangeDownloadResult.Done -> r
                    is RangeDownloadResult.Failed -> {
                        val failure = r.failure
                        if (failure is RangeFailure.Io) return JobResult.Failed(failure.message)
                        if (failure.isSourceRejected) {
                            a.httpRejects += 1
                            // Dua kali ditolak berturut-turut: lewati plugin itu, coba plugin berikutnya.
                            val source = found.source
                            if (a.httpRejects >= 2 && source != null && source.isPlugin) a.avoid += source
                        }
                        if (!failure.keepsPartFile) transfer.deletePart(key)
                        transientFailure()?.let { return it }
                        continue
                    }
                }

            // 3. Periksa, sampul, tag, ganti nama, jurnal, salinan publik.
            val outcome =
                finish(
                    FinishRequest(
                        track = track,
                        key = key,
                        expectedSeconds = track.durationSeconds,
                        remoteSeconds = found.remoteSeconds,
                        declaredBytes = done.total,
                        // Episode podcast: hanya integritas berkas yang dijaga. Aturan lagu (bitrate 88-336 kbps, durasi
                        // harus pas dengan playlist) menolak audio podcast yang berbitrate rendah SETELAH 100%, lalu
                        // mengunduh ulang berulang-ulang.
                        // Pilihan manual juga bebas: pengguna sendiri yang menunjuk sumbernya (versi/durasi boleh beda dari playlist).
                        free = track.id.value.startsWith(PODCAST_TRACK_PREFIX) || found.manual,
                        coverUrl = track.coverUrl ?: found.coverUrl,
                        exportMusic = settings.exportMusic,
                        buildMetaJson = { fileName, cover, bytes ->
                            buildDownloadMetaJson(entryOf(job, fileName, cover, bytes))
                        },
                    ),
                )
            when (outcome) {
                is FinishOutcome.Done -> {
                    // Audio sudah final: video sementara dijadikan video tersimpan di saat yang sama.
                    val staged = a.videoId
                    if (staged != null) {
                        // Video tidak ada/gagal: audio tetap disimpan sendiri; pilihan video dibersihkan.
                        if (a.videoStaged) video?.commit(staged, key) else video?.discard(staged, key)
                    }
                    val entry = entryOf(job, outcome.fileName, outcome.coverFileName, outcome.bytes)
                    return when (save(entry)) {
                        is Outcome.Ok -> JobResult.Done(entry)
                        else -> JobResult.Failed("Download finished but could not be recorded.")
                    }
                }
                FinishOutcome.NotAudio -> {
                    // Pilihan manual itu mutlak: mengunduh sumber yang sama lagi hanya mengulang 0-100% tanpa hasil baru.
                    if (found.manual) return JobResult.Failed("The downloaded content is not audio.")
                    // Podcast: sumbernya satu-satunya; mengunduh ulang berkas yang sama hanya mengulang 0-100%.
                    if (track.id.value.startsWith(PODCAST_TRACK_PREFIX)) {
                        a.rejectRetries += 1
                        if (a.rejectRetries >= REJECT_RETRY_MAX) {
                            return JobResult.Failed("The downloaded content is not audio.")
                        }
                    }
                    mismatch(found.source, "The downloaded content is not audio.")?.let { return it }
                }
                is FinishOutcome.Rejected -> {
                    val problem = outcome.problem
                    if (problem.retrySame) {
                        // Tiap putaran ini mengunduh ULANG seluruh berkas (podcast bisa ratusan MB): jangan sampai 12 kali.
                        a.rejectRetries += 1
                        if (a.rejectRetries > REJECT_RETRY_MAX) {
                            return JobResult.Failed(problem.reason.ifBlank { DEFAULT_FAILURE_TEXT })
                        }
                        transientFailure()?.let { return it }
                    } else {
                        // Pilihan manual: sumbernya mutlak, tidak ada sumber lain untuk dicoba (jangan "100% lalu 0" sampai gagal).
                        if (found.manual) return JobResult.Failed(problem.reason.ifBlank { DEFAULT_FAILURE_TEXT })
                        // Podcast: sumbernya satu-satunya (pin episode), jadi berkas yang sama diunduh ulang percuma.
                        // Batasi seperti retrySame supaya tidak "100% lalu mulai lagi" sampai gagal.
                        if (track.id.value.startsWith(PODCAST_TRACK_PREFIX)) {
                            a.rejectRetries += 1
                            if (a.rejectRetries >= REJECT_RETRY_MAX) {
                                return JobResult.Failed(problem.reason.ifBlank { DEFAULT_FAILURE_TEXT })
                            }
                        }
                        mismatch(found.source, problem.reason)?.let { return it }
                    }
                }
                is FinishOutcome.Failed -> return JobResult.Failed(outcome.message.ifBlank { DEFAULT_FAILURE_TEXT })
            }
        }
    }

    /**
     * `track.id` HARUS sama dengan kunci ([Download] invarian); lagu antrean boleh ber-ID lain (mis. `restored-...`).
     * `tagged` selalu true: penyelesaian sudah mencoba (wadah tak didukung bukan kegagalan), seperti legacy.
     */
    private fun entryOf(
        job: DownloadJob,
        fileName: String,
        coverFileName: String?,
        bytes: Long,
    ): Download =
        Download(
            key = job.key,
            track = job.track.copy(id = TrackId(job.key)),
            fileName = fileName,
            coverFileName = coverFileName,
            bytes = bytes,
            savedAt = clock.nowMs(),
            tagged = true,
        )

    /**
     * Menjalankan [block] sambil memantau [shouldAbort]; bila permintaan datang, [block] dibatalkan dan hasilnya null.
     * Pembatalan dari LUAR (cakupan induk dihentikan) tetap dilempar apa adanya.
     */
    private suspend fun <T : Any> abortable(
        shouldAbort: () -> Boolean,
        block: suspend () -> T,
    ): T? =
        coroutineScope {
            val work = async { block() }
            val watcher =
                launch {
                    while (isActive) {
                        delay(ABORT_POLL_MS)
                        if (shouldAbort()) {
                            work.cancel()
                            break
                        }
                    }
                }
            try {
                work.await()
            } catch (e: CancellationException) {
                if (!isActive) throw e
                null
            } finally {
                watcher.cancel()
            }
        }

    /** `pausableSleep`: tidur per [SLEEP_STEP_MS] dan periksa titik aman tiap langkah. */
    private suspend fun pausableSleep(
        ms: Long,
        interrupted: () -> Boolean,
    ) {
        var left = ms
        while (left > 0L) {
            if (interrupted()) throw Interrupt()
            val step = min(SLEEP_STEP_MS, left)
            delay(step)
            left -= step
        }
        if (interrupted()) throw Interrupt()
    }
}
