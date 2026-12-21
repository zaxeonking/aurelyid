package com.musicverse.shared.core.policy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RetryPolicyTest {
    // Angka contoh = NetWatch.backoff legacy: min(5000, 500 * percobaan).
    private val netWatchLike = RetryPolicy(maxRetries = 3, baseDelayMs = 500, maxDelayMs = 5_000)

    @Test
    fun delayGrowsLinearlyThenCaps() {
        assertEquals(500L, netWatchLike.delayAfterFailureMs(1))
        assertEquals(1_000L, netWatchLike.delayAfterFailureMs(2))
        assertEquals(5_000L, netWatchLike.delayAfterFailureMs(10))
        assertEquals(5_000L, netWatchLike.delayAfterFailureMs(11))
        assertEquals(5_000L, netWatchLike.delayAfterFailureMs(1_000_000))
    }

    @Test
    fun failureCountBelowOneIsTreatedAsOne() {
        assertEquals(500L, netWatchLike.delayAfterFailureMs(0))
        assertEquals(500L, netWatchLike.delayAfterFailureMs(-5))
    }

    @Test
    fun zeroBaseMeansNoDelay() {
        assertEquals(0L, RetryPolicy(maxRetries = 1, baseDelayMs = 0, maxDelayMs = 0).delayAfterFailureMs(3))
    }

    @Test
    fun hugeValuesDoNotOverflow() {
        val policy = RetryPolicy(maxRetries = 1, baseDelayMs = Long.MAX_VALUE / 2, maxDelayMs = Long.MAX_VALUE)
        assertEquals(Long.MAX_VALUE, policy.delayAfterFailureMs(3))
    }

    @Test
    fun retriesAllowedUpToMaxRetries() {
        assertTrue(netWatchLike.allowsRetryAfter(1))
        assertTrue(netWatchLike.allowsRetryAfter(3))
        assertFalse(netWatchLike.allowsRetryAfter(4))
    }

    @Test
    fun zeroRetriesNeverRetries() {
        assertFalse(RetryPolicy(maxRetries = 0, baseDelayMs = 1, maxDelayMs = 1).allowsRetryAfter(1))
    }

    @Test
    fun invalidValuesAreRejected() {
        assertFailsWith<IllegalArgumentException> { RetryPolicy(maxRetries = -1, baseDelayMs = 1, maxDelayMs = 1) }
        assertFailsWith<IllegalArgumentException> { RetryPolicy(maxRetries = 1, baseDelayMs = -1, maxDelayMs = 1) }
        assertFailsWith<IllegalArgumentException> { RetryPolicy(maxRetries = 1, baseDelayMs = 10, maxDelayMs = 5) }
    }

    @Test
    fun exponentialDelayDoublesThenCaps() {
        // Importer Spotify legacy: min(5000, 800 * 2^percobaan).
        val policy = RetryPolicy(maxRetries = 5, baseDelayMs = 800, maxDelayMs = 5_000, exponential = true)
        assertEquals(listOf(800L, 1_600L, 3_200L, 5_000L, 5_000L), (1..5).map { policy.delayAfterFailureMs(it) })
        assertEquals(5_000L, policy.delayAfterFailureMs(1_000_000))
        assertEquals(800L, policy.delayAfterFailureMs(0))
    }

    @Test
    fun exponentialZeroBaseAndHugeValuesAreSafe() {
        assertEquals(0L, RetryPolicy(1, 0, 0, exponential = true).delayAfterFailureMs(4))
        val huge = RetryPolicy(1, Long.MAX_VALUE / 2 + 1, Long.MAX_VALUE, exponential = true)
        assertEquals(Long.MAX_VALUE, huge.delayAfterFailureMs(3))
    }
}
