package com.musicverse.shared.core.coroutines

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.log.LogLevel
import com.musicverse.shared.core.log.LogSink
import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.result.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

class GuardedTest {
    private class Recorder : LogSink {
        val lines = mutableListOf<String>()

        override fun write(
            level: LogLevel,
            tag: String,
            message: String,
        ) {
            lines += message
        }
    }

    @Test
    fun okPassesThrough() =
        runTest {
            assertEquals(Outcome.Ok(1), guarded<Int> { Outcome.Ok(1) })
        }

    @Test
    fun unexpectedExceptionBecomesErrWithClassNameOnly() =
        runTest {
            val result = guarded<Int> { throw IllegalStateException("boom https://h.example/x?token=SECRET123") }
            assertEquals(Outcome.Err(MvError.Unexpected(kind = "IllegalStateException")), result)
            assertFalse(result.toString().contains("SECRET123"), result.toString())
        }

    @Test
    fun ownCancellationIsRethrownNotSwallowed() =
        runTest {
            var reachedAfterGuarded = false
            val job =
                launch {
                    guarded<Unit> {
                        delay(10_000)
                        Outcome.Ok(Unit)
                    }
                    reachedAfterGuarded = true
                }
            yield()
            job.cancelAndJoin()
            assertTrue(job.isCancelled)
            assertFalse(reachedAfterGuarded)
        }

    @Test
    fun innerTimeoutBecomesTimedOutNetworkError() =
        runTest {
            val result =
                guarded<Int> {
                    withTimeout(100) { delay(500) }
                    Outcome.Ok(1)
                }
            assertEquals(Outcome.Err(MvError.Network(timedOut = true)), result)
        }

    @Test
    fun throwableMapping() {
        assertEquals(MvError.Cancelled, CancellationException("x").toMvError())
        assertEquals(MvError.Unexpected("IllegalArgumentException"), IllegalArgumentException("s").toMvError())
    }

    @Test
    fun launchGuardedReportsFailureAndRedactsLog() =
        runTest {
            val sink = Recorder()
            var reported: MvError? = null
            val job =
                backgroundScope.launchGuarded(
                    logger = Logger("T", sink),
                    onError = { reported = it },
                ) { error("failed https://h.example/x?token=SECRET123") }
            job.join()
            assertEquals(MvError.Unexpected("IllegalStateException"), reported)
            assertTrue(sink.lines.isNotEmpty())
            assertFalse(sink.lines.any { it.contains("SECRET123") }, sink.lines.toString())
        }

    @Test
    fun launchGuardedDoesNotReportCancellation() =
        runTest {
            var reported: MvError? = null
            val job =
                backgroundScope.launchGuarded(
                    logger = Logger("T", Recorder()),
                    onError = { reported = it },
                ) { delay(10_000) }
            yield()
            job.cancelAndJoin()
            assertEquals(null, reported)
        }
}
