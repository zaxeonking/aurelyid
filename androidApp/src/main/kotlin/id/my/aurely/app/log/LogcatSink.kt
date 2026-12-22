package id.my.aurely.app.log

import android.util.Log
import id.my.aurely.shared.core.log.LogLevel
import id.my.aurely.shared.core.log.LogSink

class LogcatSink : LogSink {
    override fun write(
        level: LogLevel,
        tag: String,
        message: String,
    ) {
        val priority =
            when (level) {
                LogLevel.Debug -> Log.DEBUG
                LogLevel.Info -> Log.INFO
                LogLevel.Warn -> Log.WARN
                LogLevel.Error -> Log.ERROR
            }
        val safeTag = tag.take(MAX_TAG_LENGTH)
        message.chunked(MAX_CHUNK_LENGTH).forEach { Log.println(priority, safeTag, it) }
    }

    private companion object {
        const val MAX_TAG_LENGTH = 23
        const val MAX_CHUNK_LENGTH = 3_500
    }
}
