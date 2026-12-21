package com.musicverse.shared.domain.download.run

import com.musicverse.shared.core.network.NetworkStatus
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.audio.AudioSourceId
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.DownloadJob
import com.musicverse.shared.domain.download.DownloadProblem
import com.musicverse.shared.domain.download.finish.AudioContainer
import com.musicverse.shared.domain.download.finish.FinishOutcome
import com.musicverse.shared.domain.download.finish.FinishRequest
import com.musicverse.shared.domain.download.transfer.RangeDownloadResult
import com.musicverse.shared.domain.download.transfer.RangeFailure
import com.musicverse.shared.domain.download.transfer.RangeProgress
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.test.TestScope

/** Lagu SINTETIS. ID sengaja BUKAN kunci unduhan (lagu antrean boleh ber-ID lain). */
internal fun sampleTrack(
    title: String = "Judul",
    cover: String? = "https://img.test/c.jpg",
    seconds: Int? = 200,
): Track = Track(TrackId("sp-1"), title, "Artis", "Album", seconds, cover, null, null)

internal fun sampleJob(key: String = "k1"): DownloadJob = DownloadJob(sampleTrack(), key)

internal val PLUGIN_A = AudioSourceId.plugin("a")
internal val PLUGIN_B = AudioSourceId.plugin("b")

internal fun found(
    source: AudioSourceId? = PLUGIN_A,
    url: String = "https://cdn.test/a.m4a",
    remote: Double? = 200.0,
    cover: String? = null,
): DownloadSourceResult = DownloadSourceResult.Found(ResolvedDownloadSource(url, "UA", source, remote, cover))

internal fun sourceFailure(
    kind: SourceFailureKind,
    message: String = "gagal",
): DownloadSourceResult = DownloadSourceResult.Failed(kind, message)

internal fun transferDone(
    bytes: Long = 3_000_000L,
    total: Long = 3_000_000L,
): RangeDownloadResult = RangeDownloadResult.Done(bytes, total, resumed = false)

internal fun transferFailed(failure: RangeFailure): RangeDownloadResult = RangeDownloadResult.Failed(failure)

internal fun finishDone(
    fileName: String = "k1.m4a",
    cover: String? = "k1.jpg",
    bytes: Long = 3_000_000L,
): FinishOutcome =
    FinishOutcome.Done(
        fileName = fileName,
        coverFileName = cover,
        bytes = bytes,
        container = AudioContainer("m4a", "audio/mp4"),
        tagged = true,
        exported = false,
        exportError = null,
    )

internal fun rejected(
    retrySame: Boolean,
    reason: String = "ditolak",
): FinishOutcome = FinishOutcome.Rejected(DownloadProblem(reason, retrySame))

/** Penyelesai sumber terskrip: jawaban diambil berurutan, yang terakhir diulang. Mencatat permintaannya. */
internal class ScriptedResolver(
    private val script: List<DownloadSourceResult>,
) : DownloadSourceResolver {
    val requests = ArrayList<DownloadSourceRequest>()

    override suspend fun resolve(request: DownloadSourceRequest): DownloadSourceResult {
        requests += request
        return script[minOf(requests.size - 1, script.lastIndex)]
    }
}

internal class ScriptedTransfer(
    private val script: List<RangeDownloadResult>,
    private val reportBytes: Pair<Long, Long>? = null,
) : FileTransferPort {
    val downloads = ArrayList<String>()
    val deleted = ArrayList<String>()

    override suspend fun download(
        key: String,
        url: String,
        userAgent: String?,
        progress: RangeProgress?,
    ): RangeDownloadResult {
        downloads += key
        reportBytes?.let { (b, t) -> progress?.onProgress(b, t) }
        return script[minOf(downloads.size - 1, script.lastIndex)]
    }

    override suspend fun deletePart(key: String) {
        deleted += key
    }
}

internal class ScriptedFinish(
    private val script: List<FinishOutcome>,
) {
    val requests = ArrayList<FinishRequest>()

    suspend fun finish(request: FinishRequest): FinishOutcome {
        requests += request
        return script[minOf(requests.size - 1, script.lastIndex)]
    }
}

internal class SaveSpy(
    private val fail: Boolean = false,
) {
    val saved = ArrayList<Download>()

    suspend fun save(download: Download): Outcome<Unit, Unit> {
        saved += download
        return if (fail) Outcome.Err(Unit) else Outcome.Ok(Unit)
    }
}

/** Jaringan yang mati selama [offlinePolls] pemeriksaan pertama. */
internal class FlakyNetwork(
    private var offlinePolls: Int,
) : NetworkStatus {
    var polls = 0
        private set

    override fun isOnline(): Boolean {
        polls++
        if (offlinePolls > 0) {
            offlinePolls--
            return false
        }
        return true
    }
}

internal fun TestScope.testClock(): Clock =
    object : Clock {
        override fun nowMs(): Long = 1_700_000_000_000L + testScheduler.currentTime
    }
