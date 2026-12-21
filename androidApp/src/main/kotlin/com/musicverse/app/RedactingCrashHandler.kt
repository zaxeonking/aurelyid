package com.musicverse.app

import com.musicverse.shared.core.log.Logger

/**
 * Last line of defense (D7-3a): an exception that escapes every `guarded`/`launchGuarded` (e.g. a composition bug that
 * cannot be caught per composable) is logged through [Logger] (stack trace redacted), then passed to the previous
 * handler. This handler does NOT prevent the process from dying and does not restart the app.
 */
class RedactingCrashHandler(
    private val logger: Logger,
    private val previous: Thread.UncaughtExceptionHandler?,
    /** Called with the report text (error + stack trace only, no device info) before the process dies; must be fast and must not throw. */
    private val onCrash: ((String) -> Unit)? = null,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(
        thread: Thread,
        throwable: Throwable,
    ) {
        try {
            logger.error("Uncaught exception on thread ${thread.name}", throwable)
        } catch (ignored: Throwable) {
            // Logging must not block the previous handler.
        }
        try {
            onCrash?.invoke(
                buildString {
                    appendLine("MusicVerse crash on thread ${thread.name}")
                    appendLine(throwable.stackTraceToString().take(MAX_REPORT_CHARS))
                },
            )
        } catch (ignored: Throwable) {
            // The report must not block the previous handler.
        }
        previous?.uncaughtException(thread, throwable)
    }

    private companion object {
        const val MAX_REPORT_CHARS = 6_000
    }
}
