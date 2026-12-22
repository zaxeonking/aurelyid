package id.my.aurely.shared.core.policy

data class RetryPolicy(
    val maxRetries: Int,
    val baseDelayMs: Long,
    val maxDelayMs: Long,
    val exponential: Boolean = false,
) {
    init {
        require(maxRetries >= 0) { "maxRetries must be >= 0" }
        require(baseDelayMs >= 0) { "baseDelayMs must be >= 0" }
        require(maxDelayMs >= baseDelayMs) { "maxDelayMs must be >= baseDelayMs" }
    }

    fun allowsRetryAfter(failureCount: Int): Boolean = failureCount <= maxRetries

    fun delayAfterFailureMs(failureCount: Int): Long {
        val attempt = failureCount.coerceAtLeast(1)
        if (exponential) return exponentialDelayMs(attempt)
        return when {
            baseDelayMs == 0L -> 0L
            attempt > maxDelayMs / baseDelayMs -> maxDelayMs
            else -> baseDelayMs * attempt
        }
    }

    private fun exponentialDelayMs(attempt: Int): Long {
        if (baseDelayMs == 0L) return 0L
        var delay = baseDelayMs
        repeat(attempt - 1) {
            if (delay >= maxDelayMs) return maxDelayMs
            delay = if (delay > maxDelayMs / 2) maxDelayMs else delay * 2
        }
        return minOf(delay, maxDelayMs)
    }
}
