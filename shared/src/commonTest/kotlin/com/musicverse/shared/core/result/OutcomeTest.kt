package com.musicverse.shared.core.result

import com.musicverse.shared.core.error.MvError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OutcomeTest {
    private val ok: AppResult<Int> = Outcome.Ok(2)
    private val err: AppResult<Int> = Outcome.Err(MvError.Network(timedOut = true))

    @Test
    fun foldPicksBranch() {
        assertEquals("ok:2", ok.fold(onOk = { "ok:$it" }, onErr = { "err" }))
        assertEquals("err", err.fold(onOk = { "ok:$it" }, onErr = { "err" }))
    }

    @Test
    fun mapTransformsOnlyOk() {
        assertEquals(Outcome.Ok(4), ok.map { it * 2 })
        assertEquals(err, err.map { it * 2 })
    }

    @Test
    fun mapDoesNotInvokeTransformOnErr() {
        var called = false
        err.map { called = true }
        assertEquals(false, called)
    }

    @Test
    fun mapErrorTransformsOnlyErr() {
        assertEquals(ok, ok.mapError { MvError.Cancelled })
        assertEquals(Outcome.Err(MvError.Cancelled), err.mapError { MvError.Cancelled })
    }

    @Test
    fun flatMapChainsAndShortCircuits() {
        assertEquals(Outcome.Ok(3), ok.flatMap { Outcome.Ok(it + 1) })
        assertEquals(err, err.flatMap { Outcome.Ok(it + 1) })
        val failing: AppResult<Int> = ok.flatMap { Outcome.Err(MvError.Unsupported) }
        assertEquals(Outcome.Err(MvError.Unsupported), failing)
    }

    @Test
    fun getOrNullReturnsValueOrNull() {
        assertEquals(2, ok.getOrNull())
        assertNull(err.getOrNull())
    }
}
