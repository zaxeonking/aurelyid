package id.my.aurely.shared.domain.download.run

import id.my.aurely.shared.core.network.NetworkStatus
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.core.time.Clock
import id.my.aurely.shared.data.stored.buildDownloadMetaJson
import id.my.aurely.shared.domain.audio.AudioSourceId
import id.my.aurely.shared.domain.download.BAD_SIGNAL_TEXT
import id.my.aurely.shared.domain.download.DEFAULT_FAILURE_TEXT
import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.DownloadJob
import id.my.aurely.shared.domain.download.DownloadSettings
import id.my.aurely.shared.domain.download.JobEvent
import id.my.aurely.shared.domain.download.MISMATCH_RETRY_DELAY_MS
import id.my.aurely.shared.domain.download.MISMATCH_ROUNDS_MAX
import id.my.aurely.shared.domain.download.NET_RETRY_MAX
import id.my.aurely.shared.domain.download.OFFLINE_WAIT_MS
import id.my.aurely.shared.domain.download.finish.FinishOutcome
import id.my.aurely.shared.domain.download.finish.FinishRequest
import id.my.aurely.shared.domain.download.networkRetryDelayMs
import id.my.aurely.shared.domain.download.transfer.RangeDownloadResult
import id.my.aurely.shared.domain.download.transfer.RangeFailure
import id.my.aurely.shared.domain.download.transfer.RangeProgress
import id.my.aurely.shared.domain.download.transfer.isSourceRejected
import id.my.aurely.shared.domain.download.transfer.keepsPartFile
import id.my.aurely.shared.domain.track.TrackId
import id.my.aurely.shared.domain.track.isSafeHttpUrl
import id.my.aurely.shared.search.PODCAST_TRACK_PREFIX
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.min

sealed interface JobResult {
    data class Done(
        val download: Download,
    ) : JobResult

    data class Failed(
        val message: String,
    ) : JobResult

    data object Interrupted : JobResult
}

fun interface DownloadJobExecutor {
    suspend fun run(
        job: DownloadJob,
        settings: DownloadSettings,
        shouldInterrupt: () -> Boolean,
        shouldAbort: () -> Boolean,
        report: (JobEvent) -> Unit,
    ): JobResult
}

private const val SLEEP_STEP_MS: Long = 250L

private const val ABORT_POLL_MS: Long = 150L
private const val ONLINE_POLL_MS: Long = 1_000L

private const val REJECT_RETRY_MAX: Int = 2

class DownloadJobRunner(
    private val resolver: DownloadSourceResolver,
    private val transfer: FileTransferPort,
    private val finish: suspend (FinishRequest) -> FinishOutcome,
    private val save: suspend (Download) -> Outcome<Unit, *>,
    private val network: NetworkStatus,
    private val clock: Clock,
    private val video: VideoCompanionPort? = null,
) : DownloadJobExecutor {
    private class Interrupt : Exception()

    private class Attempts {
        val avoid = LinkedHashSet<AudioSourceId>()
        var netFailures = 0
        var httpRejects = 0
        var mismatchRounds = 0

        var rejectRetries = 0

        var videoId: String? = null
        var videoStaged = false

        var manualPartCleared = false
    }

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

        suspend fun transientFailure(): JobResult.Failed? {
            a.netFailures += 1
            if (a.netFailures > NET_RETRY_MAX) return JobResult.Failed(BAD_SIGNAL_TEXT)
            waitBeforeRetry()
            return null
        }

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
            if (found.manual && !a.manualPartCleared) {
                a.manualPartCleared = true
                transfer.deletePart(key)
            }
            if (interrupted()) throw Interrupt()

            report(JobEvent.Downloading(key))
            val plannedVideo = video?.planFor(track, key)
            a.videoId = plannedVideo
            val combined = CombinedProgress(key, plannedVideo != null, report)
            val progress = RangeProgress { bytes, total -> combined.audio(bytes, total) }
            var videoResult: VideoFetch? = null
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
                            val source = found.source
                            if (a.httpRejects >= 2 && source != null && source.isPlugin) a.avoid += source
                        }
                        if (!failure.keepsPartFile) transfer.deletePart(key)
                        transientFailure()?.let { return it }
                        continue
                    }
                }

            val outcome =
                finish(
                    FinishRequest(
                        track = track,
                        key = key,
                        expectedSeconds = track.durationSeconds,
                        remoteSeconds = found.remoteSeconds,
                        declaredBytes = done.total,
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
                    val staged = a.videoId
                    if (staged != null) {
                        if (a.videoStaged) video?.commit(staged, key) else video?.discard(staged, key)
                    }
                    val entry = entryOf(job, outcome.fileName, outcome.coverFileName, outcome.bytes)
                    return when (save(entry)) {
                        is Outcome.Ok -> JobResult.Done(entry)
                        else -> JobResult.Failed("Download finished but could not be recorded.")
                    }
                }
                FinishOutcome.NotAudio -> {
                    if (found.manual) return JobResult.Failed("The downloaded content is not audio.")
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
                        a.rejectRetries += 1
                        if (a.rejectRetries > REJECT_RETRY_MAX) {
                            return JobResult.Failed(problem.reason.ifBlank { DEFAULT_FAILURE_TEXT })
                        }
                        transientFailure()?.let { return it }
                    } else {
                        if (found.manual) return JobResult.Failed(problem.reason.ifBlank { DEFAULT_FAILURE_TEXT })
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
