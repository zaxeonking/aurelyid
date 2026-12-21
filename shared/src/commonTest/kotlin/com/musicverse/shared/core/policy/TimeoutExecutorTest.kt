package com.musicverse.shared.core.policy

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class TimeoutExecutorTest {
    private val policy = TimeoutPolicy(perRequestMs = 100, totalMs = 300)

    @Test
    fun finishesWithinRequestTimeout() =
        runTest {
            val result =
                policy.withRequestTimeout<Int> {
                    delay(50)
                    Outcome.Ok(1)
                }
            assertEquals(Outcome.Ok(1), result)
            assertEquals(50L, currentTime)
        }

    @Test
    fun requestTimeoutBecomesTimedOutNetworkError() =
        runTest {
            val result =
                policy.withRequestTimeout<Int> {
                    delay(500)
                    Outcome.Ok(1)
                }
            assertEquals(Outcome.Err(MvError.Network(timedOut = true)), result)
            assertEquals(100L, currentTime)
        }

    @Test
    fun totalBudgetIsEnforced() =
        runTest {
            val result =
                policy.withTotalBudget<Int> {
                    delay(500)
                    Outcome.Ok(1)
                }
            assertEquals(Outcome.Err(MvError.Network(timedOut = true)), result)
            assertEquals(300L, currentTime)
        }

    @Test
    fun leakedExceptionBecomesUnexpected() =
        runTest {
            val result = policy.withTotalBudget<Int> { throw IllegalStateException("bug") }
            assertEquals(Outcome.Err(MvError.Unexpected("IllegalStateException")), result)
        }
}
