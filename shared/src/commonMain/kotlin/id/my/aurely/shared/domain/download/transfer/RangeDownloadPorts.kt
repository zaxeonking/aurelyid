package id.my.aurely.shared.domain.download.transfer

import id.my.aurely.shared.core.policy.RetryPolicy

interface PartFile {
    suspend fun length(): Long

    suspend fun truncate(): Long

    suspend fun openAppend(): PartSink

    suspend fun readTotal(): Long

    suspend fun writeTotal(total: Long)

    suspend fun clearTotal()
}

interface PartSink {
    suspend fun write(
        buffer: ByteArray,
        count: Int,
    )

    suspend fun close()
}

class PartFileException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

sealed interface RangeFailure {
    val message: String

    data class Http(
        val status: Int,
        override val message: String,
    ) : RangeFailure

    data class Network(
        override val message: String,
    ) : RangeFailure

    data class SourceChanged(
        override val message: String,
    ) : RangeFailure

    data class Io(
        override val message: String,
    ) : RangeFailure
}

val RangeFailure.isSourceRejected: Boolean
    get() = this is RangeFailure.Http && status in REJECTED_STATUSES

val RangeFailure.keepsPartFile: Boolean
    get() = this is RangeFailure.Network || isSourceRejected

private val REJECTED_STATUSES = setOf(401, 403, 404, 410)

sealed interface RangeDownloadResult {
    data class Done(
        val bytes: Long,
        val total: Long,
        val resumed: Boolean,
    ) : RangeDownloadResult

    data class Failed(
        val failure: RangeFailure,
    ) : RangeDownloadResult
}

object RangeTuning {
    const val RANGE_CHUNK: Long = 4L * 1024L * 1024L

    const val MAX_FAILS: Int = 10

    const val NET_WAIT_MS: Long = 5L * 60_000L
    const val NET_POLL_MS: Long = 500L

    const val REPORT_EVERY_MS: Long = 250L

    const val READ_BUF_BYTES: Int = 32 * 1024

    val BACKOFF = RetryPolicy(maxRetries = MAX_FAILS, baseDelayMs = 500L, maxDelayMs = 5_000L)
}
