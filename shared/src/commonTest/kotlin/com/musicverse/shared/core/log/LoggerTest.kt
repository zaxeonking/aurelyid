package com.musicverse.shared.core.log

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LoggerTest {
    private class Recorder : LogSink {
        val lines = mutableListOf<Triple<LogLevel, String, String>>()

        override fun write(
            level: LogLevel,
            tag: String,
            message: String,
        ) {
            lines += Triple(level, tag, message)
        }
    }

    @Test
    fun messageIsRedactedBeforeReachingSink() {
        val sink = Recorder()
        Logger("Net", sink).info("fetch https://h.example/a?token=SECRET123 done")
        val expected = Triple(LogLevel.Info, "Net", "fetch https://h.example/a?token=[REDACTED] done")
        assertEquals(listOf(expected), sink.lines)
    }

    @Test
    fun throwableStackTraceIsRedactedToo() {
        val sink = Recorder()
        val boom = IllegalStateException("failed https://h.example/x?token=SECRET123")
        Logger("Net", sink).error("request failed", boom)
        val written = sink.lines.single().third
        assertFalse(written.contains("SECRET123"), written)
        assertTrue(written.contains("request failed"), written)
        assertTrue(written.contains("token=[REDACTED]"), written)
    }

    @Test
    fun belowMinLevelIsDropped() {
        val sink = Recorder()
        val logger = Logger("T", sink, minLevel = LogLevel.Warn)
        logger.debug("d")
        logger.info("i")
        logger.warn("w")
        logger.error("e")
        assertEquals(listOf(LogLevel.Warn, LogLevel.Error), sink.lines.map { it.first })
    }

    @Test
    fun failingSinkNeverPropagates() {
        val logger = Logger("T", LogSink { _, _, _ -> error("sink down") })
        logger.error("still fine")
    }
}
