package id.my.aurely.shared.domain.player.proxy

import id.my.aurely.shared.core.policy.RetryPolicy

class UpstreamIoException(
    message: String? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

class UpstreamStatusException(
    val code: Int,
) : Exception("HTTP $code")

interface UpstreamBody {
    suspend fun read(
        buffer: ByteArray,
        max: Int,
    ): Int

    suspend fun skip(count: Long): Long
}

class UpstreamOpened(
    val status: Int,
    val contentType: String?,
    val contentRange: String?,
    val contentLength: Long,
    val body: UpstreamBody,
    private val onClose: () -> Unit,
) {
    fun close() = onClose()
}

interface UpstreamPort {
    suspend fun open(
        from: Long,
        to: Long,
    ): UpstreamOpened
}

object ProxyTuning {
    const val MAX_FAILS: Int = 8

    const val NET_WAIT_MS: Long = 90_000L
    const val NET_POLL_MS: Long = 500L

    const val READAHEAD_BUFS: Int = 256
    const val READ_BUF_BYTES: Int = 16 * 1024

    val BACKOFF = RetryPolicy(maxRetries = MAX_FAILS, baseDelayMs = 500L, maxDelayMs = 5_000L)
}
