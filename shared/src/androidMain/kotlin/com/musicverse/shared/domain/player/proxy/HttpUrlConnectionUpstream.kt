package com.musicverse.shared.domain.player.proxy

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * [UpstreamPort] di atas `HttpURLConnection`, sama dengan legacy `StreamProxy.open` **[K]**: sambung 8 dtk,
 * baca 15 dtk, ikuti pengalihan, `User-Agent` dari sumber (bila ada), `Accept` bebas, `Range: bytes=from-to`.
 * `Content-Length` dibaca dari header (bukan `getContentLengthLong`, API 24+; `minSdk` = 23).
 */
internal class HttpUrlConnectionUpstream(
    private val url: String,
    private val userAgent: String,
    private val connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
    private val readTimeoutMs: Int = READ_TIMEOUT_MS,
    /** Unduhan: tanpa gzip, karena kompresi mengubah Content-Length dan membuat Range tak bisa dipercaya **[K]**. */
    private val identityEncoding: Boolean = false,
) : UpstreamPort {
    override suspend fun open(
        from: Long,
        to: Long,
    ): UpstreamOpened {
        val c =
            try {
                URL(url).openConnection() as HttpURLConnection
            } catch (e: IOException) {
                throw UpstreamIoException(cause = e)
            }
        c.connectTimeout = connectTimeoutMs
        c.readTimeout = readTimeoutMs
        c.instanceFollowRedirects = true
        if (userAgent.isNotEmpty()) c.setRequestProperty("User-Agent", userAgent)
        c.setRequestProperty("Accept", "*/*")
        if (identityEncoding) c.setRequestProperty("Accept-Encoding", "identity")
        c.setRequestProperty("Range", "bytes=$from-$to")
        try {
            return abortableIo(abort = c::disconnect) {
                val status = c.responseCode
                val body: UpstreamBody = if (status == 200 || status == 206) StreamBody(c, c.inputStream) else EmptyBody
                UpstreamOpened(
                    status = status,
                    contentType = c.contentType,
                    contentRange = c.getHeaderField("Content-Range"),
                    contentLength = c.getHeaderField("Content-Length")?.trim()?.toLongOrNull() ?: -1L,
                    body = body,
                    onClose = c::disconnect,
                )
            }
        } catch (e: IOException) {
            c.disconnect()
            throw UpstreamIoException(cause = e)
        }
    }

    private class StreamBody(
        private val c: HttpURLConnection,
        private val input: InputStream,
    ) : UpstreamBody {
        override suspend fun read(
            buffer: ByteArray,
            max: Int,
        ): Int =
            try {
                abortableIo(abort = c::disconnect) { input.read(buffer, 0, max) }
            } catch (e: IOException) {
                throw UpstreamIoException(cause = e)
            }

        override suspend fun skip(count: Long): Long =
            try {
                abortableIo(abort = c::disconnect) { input.skip(count) }
            } catch (e: IOException) {
                throw UpstreamIoException(cause = e)
            }
    }

    private object EmptyBody : UpstreamBody {
        override suspend fun read(
            buffer: ByteArray,
            max: Int,
        ): Int = -1

        override suspend fun skip(count: Long): Long = 0L
    }

    internal companion object {
        const val CONNECT_TIMEOUT_MS = 8_000
        const val READ_TIMEOUT_MS = 15_000
    }
}
