@file:OptIn(UnstableApi::class)

package id.my.aurely.shared.domain.player.engine

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import id.my.aurely.shared.domain.player.proxy.PlaybackBandwidthMeter
import java.io.EOFException
import kotlin.time.TimeSource

internal const val AUDIO_CHUNK_BYTES = 2L * 1024L * 1024L

private const val UNSET = C.LENGTH_UNSET.toLong()

private const val MAX_EMPTY_CHUNKS = 3

internal class ChunkedAudioDataSource(
    private val upstream: DataSource,
    private val chunkBytes: Long,
    private val shouldChunk: (Uri) -> Boolean,
) : DataSource {
    private var spec: DataSpec? = null
    private var passthrough = false
    private var nextPos = 0L
    private var endPos = UNSET
    private var chunkOpen = false
    private var chunkWanted = 0L
    private var chunkRead = 0L
    private var finished = false
    private var emptyChunks = 0

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        passthrough = !shouldChunk(dataSpec.uri)
        if (passthrough) return upstream.open(dataSpec)
        spec = dataSpec
        nextPos = dataSpec.position
        endPos = if (dataSpec.length != UNSET) dataSpec.position + dataSpec.length else UNSET
        finished = false
        emptyChunks = 0
        chunkOpen = false
        openChunk()
        return if (endPos != UNSET) endPos - dataSpec.position else UNSET
    }

    private fun openChunk() {
        val s = spec ?: return
        val want = if (endPos != UNSET) minOf(chunkBytes, endPos - nextPos) else chunkBytes
        upstream.open(s.buildUpon().setPosition(nextPos).setLength(want).build())
        chunkOpen = true
        chunkWanted = want
        chunkRead = 0L
        if (endPos == UNSET) {
            val total = totalFromContentRange(upstream.responseHeaders)
            if (total != null && total > nextPos) endPos = total
        }
    }

    private fun openNext(): Boolean {
        if (endPos != UNSET && nextPos >= endPos) return false
        return try {
            openChunk()
            true
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            if (e.responseCode == 416) false else throw e
        }
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        if (passthrough) return upstream.read(buffer, offset, length)
        if (length == 0) return 0
        while (true) {
            if (finished) return C.RESULT_END_OF_INPUT
            if (!chunkOpen && !openNext()) {
                finished = true
                return C.RESULT_END_OF_INPUT
            }
            val t0 = TimeSource.Monotonic.markNow()
            val n = upstream.read(buffer, offset, length)
            if (n > 0) PlaybackBandwidthMeter.recordSample(n.toLong(), t0.elapsedNow().inWholeNanoseconds)
            if (n == C.RESULT_END_OF_INPUT) {
                upstream.close()
                chunkOpen = false
                val reachedEnd = endPos != UNSET && nextPos >= endPos
                if (reachedEnd) {
                    finished = true
                } else if (chunkRead < chunkWanted) {
                    if (endPos == UNSET) {
                        finished = true
                    } else {
                        if (chunkRead == 0L && ++emptyChunks > MAX_EMPTY_CHUNKS) {
                            throw EOFException("Stream stopped at byte $nextPos of $endPos")
                        }
                    }
                }
                continue
            }
            nextPos += n
            chunkRead += n
            emptyChunks = 0
            return n
        }
    }

    override fun getUri(): Uri? = upstream.uri ?: spec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        try {
            upstream.close()
        } finally {
            chunkOpen = false
            finished = true
            passthrough = false
            spec = null
        }
    }

    class Factory(
        private val upstream: DataSource.Factory,
        private val chunkBytes: Long = AUDIO_CHUNK_BYTES,
        private val shouldChunk: (Uri) -> Boolean,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = ChunkedAudioDataSource(upstream.createDataSource(), chunkBytes, shouldChunk)
    }
}

internal fun totalFromContentRange(headers: Map<String, List<String>>): Long? {
    val value =
        headers.entries
            .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
            ?.value
            ?.firstOrNull() ?: return null
    return value.substringAfterLast('/', "").trim().toLongOrNull()?.takeIf { it > 0 }
}
