package com.musicverse.app.log

import android.util.Log
import com.musicverse.shared.core.log.LogLevel
import com.musicverse.shared.core.log.LogSink

/**
 * Sink Logcat. Hanya menerima teks yang SUDAH diredaksi oleh `Logger` (kontrak `LogSink`).
 * Tag dipotong 23 karakter (batas API < 26 [I]) dan pesan dipecah agar tidak terpotong Logcat.
 */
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
