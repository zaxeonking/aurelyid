@file:OptIn(UnstableApi::class)

package id.my.aurely.app.ui.image

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener

internal const val VIDEO_CHUNK_BYTES = 2L * 1024L * 1024L

private const val UNSET = C.LENGTH_UNSET.toLong()

internal class ChunkedDataSource(
    private val upstream: DataSource,
    private val chunkBytes: Long = VIDEO_CHUNK_BYTES,
) : DataSource {
    private var spec: DataSpec? = null
    private var nextPos = 0L
    private var endPos = UNSET
    private var chunkOpen = false
    private var chunkWanted = 0L
    private var chunkRead = 0L
    private var finished = false

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        nextPos = dataSpec.position
        endPos = if (dataSpec.length != UNSET) dataSpec.position + dataSpec.length else UNSET
        finished = false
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
        if (length == 0) return 0
        while (true) {
            if (finished) return C.RESULT_END_OF_INPUT
            if (!chunkOpen && !openNext()) {
                finished = true
                return C.RESULT_END_OF_INPUT
            }
            val n = upstream.read(buffer, offset, length)
            if (n == C.RESULT_END_OF_INPUT) {
                upstream.close()
                chunkOpen = false
                if ((endPos != UNSET && nextPos >= endPos) || chunkRead < chunkWanted) finished = true
                continue
            }
            nextPos += n
            chunkRead += n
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
            spec = null
        }
    }

    class Factory(
        private val upstream: DataSource.Factory,
        private val chunkBytes: Long = VIDEO_CHUNK_BYTES,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = ChunkedDataSource(upstream.createDataSource(), chunkBytes)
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
