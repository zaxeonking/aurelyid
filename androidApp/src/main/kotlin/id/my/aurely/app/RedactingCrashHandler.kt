package id.my.aurely.app

import id.my.aurely.shared.core.log.Logger

class RedactingCrashHandler(
    private val logger: Logger,
    private val previous: Thread.UncaughtExceptionHandler?,
    private val onCrash: ((String) -> Unit)? = null,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(
        thread: Thread,
        throwable: Throwable,
    ) {
        try {
            logger.error("Uncaught exception on thread ${thread.name}", throwable)
        } catch (ignored: Throwable) {
        }
        try {
            onCrash?.invoke(
                buildString {
                    appendLine("Aurely crash on thread ${thread.name}")
                    appendLine(throwable.stackTraceToString().take(MAX_REPORT_CHARS))
                },
            )
        } catch (ignored: Throwable) {
        }
        previous?.uncaughtException(thread, throwable)
    }

    private companion object {
        const val MAX_REPORT_CHARS = 6_000
    }
}
