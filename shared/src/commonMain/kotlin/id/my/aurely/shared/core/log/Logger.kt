package id.my.aurely.shared.core.log

enum class LogLevel {
    Debug,
    Info,
    Warn,
    Error,
}

fun interface LogSink {
    fun write(
        level: LogLevel,
        tag: String,
        message: String,
    )
}

object NoOpLogSink : LogSink {
    override fun write(
        level: LogLevel,
        tag: String,
        message: String,
    ) = Unit
}

class Logger(
    private val tag: String,
    private val sink: LogSink,
    private val minLevel: LogLevel = LogLevel.Debug,
) {
    fun debug(message: String) = log(LogLevel.Debug, message)

    fun info(message: String) = log(LogLevel.Info, message)

    fun warn(
        message: String,
        throwable: Throwable? = null,
    ) = log(LogLevel.Warn, message, throwable)

    fun error(
        message: String,
        throwable: Throwable? = null,
    ) = log(LogLevel.Error, message, throwable)

    fun log(
        level: LogLevel,
        message: String,
        throwable: Throwable? = null,
    ) {
        if (level < minLevel) return
        val text = if (throwable == null) message else message + "\n" + throwable.stackTraceToString()
        try {
            sink.write(level, tag, Redactor.redact(text))
        } catch (ignored: Exception) {
        }
    }
}
