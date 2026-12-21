package com.musicverse.shared.core.policy

/**
 * Kebijakan coba-ulang dengan jeda naik LINEAR yang dibatasi, sama dengan pola legacy
 * (`min(MAX, BASE * percobaan)` di `useAudioPlayerController.ts`, `downloads.ts`, `NetWatch.backoff`).
 *
 * Ini hanya NILAI dan hitungan. Angka konkret per kasus (mis. link 6x, stream 3x) ditetapkan di fase yang
 * memakainya (9, 11, 16, 17), bukan di sini. Eksekutor coba-ulang butuh coroutine dan belum ada (keputusan D7-1).
 *
 * Irisan 9.5: [exponential] = true memakai jeda GANDA (`min(max, base * 2^(k-1))`), pola importer Spotify legacy
 * (`min(5000, 800 * 2^percobaan)` di `services/spotifyApi.ts`). Bawaan false = linear (perilaku lama tidak berubah).
 *
 * @property maxRetries jumlah coba-ulang SETELAH percobaan pertama (0 = tidak pernah mengulang).
 */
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

    /**
     * Apakah masih boleh mengulang setelah kegagalan ke-[failureCount] (1 = kegagalan pertama).
     * Legacy: "menyerah bila gagal > RESOLVE_RETRY_MAX" sama dengan `failureCount <= maxRetries`.
     */
    fun allowsRetryAfter(failureCount: Int): Boolean = failureCount <= maxRetries

    /** Jeda sebelum mengulang setelah kegagalan ke-[failureCount]: `min(maxDelayMs, baseDelayMs * failureCount)`. */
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
