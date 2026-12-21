package com.musicverse.shared.core.policy

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class RetryExecutorTest {
    private val policy = RetryPolicy(maxRetries = 3, baseDelayMs = 100, maxDelayMs = 250)
    private val network = MvError.Network(timedOut = false)

    @Test
    fun succeedsAfterTransientFailuresWithLinearDelays() =
        runTest {
            val attempts = mutableListOf<Int>()
            val result =
                policy.execute<String> { attempt ->
                    attempts += attempt
                    if (attempt < 3) Outcome.Err(network) else Outcome.Ok("ok")
                }
            assertEquals(Outcome.Ok("ok"), result)
            assertEquals(listOf(1, 2, 3), attempts)
            assertEquals(300L, currentTime) // 100 + 200
        }

    @Test
    fun givesUpAfterMaxRetriesAndReturnsLastError() =
        runTest {
            var calls = 0
            val result =
                policy.execute<Int> {
                    calls++
                    Outcome.Err(network)
                }
            assertEquals(Outcome.Err(network), result)
            assertEquals(4, calls) // 1 percobaan + 3 coba-ulang
            assertEquals(550L, currentTime) // 100 + 200 + 250 (dibatasi)
        }

    @Test
    fun cancelledIsNeverRetried() =
        runTest {
            var calls = 0
            val result =
                policy.execute<Int>(isRetryable = { true }) {
                    calls++
                    Outcome.Err(MvError.Cancelled)
                }
            assertEquals(Outcome.Err(MvError.Cancelled), result)
            assertEquals(1, calls)
            assertEquals(0L, currentTime)
        }

    @Test
    fun nonTransientErrorIsNotRetriedByDefault() =
        runTest {
            var calls = 0
            val result =
                policy.execute<Int> {
                    calls++
                    Outcome.Err(MvError.Unsupported)
                }
            assertEquals(Outcome.Err(MvError.Unsupported), result)
            assertEquals(1, calls)
        }

    @Test
    fun customPredicateCanRetryOtherErrors() =
        runTest {
            var calls = 0
            val result =
                policy.execute<Int>(isRetryable = { it is MvError.BadResponse }) { attempt ->
                    calls++
                    if (attempt < 2) Outcome.Err(MvError.BadResponse("x")) else Outcome.Ok(7)
                }
            assertEquals(Outcome.Ok(7), result)
            assertEquals(2, calls)
        }

    @Test
    fun leakedExceptionBecomesUnexpectedAndIsNotRetried() =
        runTest {
            var calls = 0
            val result =
                policy.execute<Int> {
                    calls++
                    throw IllegalStateException("bug")
                }
            assertEquals(Outcome.Err(MvError.Unexpected("IllegalStateException")), result)
            assertEquals(1, calls)
        }

    @Test
    fun transientClassification() {
        assertTrue(network.isTransient())
        assertFalse(MvError.Cancelled.isTransient())
        assertFalse(MvError.Unexpected("X").isTransient())
    }
}
