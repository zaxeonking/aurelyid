@file:OptIn(UnstableApi::class)

package com.musicverse.shared.domain.player.engine

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.EOFException

/** Ukuran satu permintaan Range audio (~2 menit lagu 128 kbps). */
internal const val AUDIO_CHUNK_BYTES = 2L * 1024L * 1024L

private const val UNSET = C.LENGTH_UNSET.toLong()

/** Berapa kali berturut-turut potongan kosong diminta ulang sebelum dianggap galat. */
private const val MAX_EMPTY_CHUNKS = 3

/**
 * Mengubah SATU bacaan tak terbatas (`Range: bytes=N-`) menjadi permintaan Range berpotongan [chunkBytes]. Server
 * googlevideo melambatkan permintaan terbuka (tanpa `ratebypass`): awalnya kencang lalu turun di bawah kecepatan putar,
 * sehingga penyangga habis di menit yang SAMA setiap kali (dan lagu yang diulang dari 0 macet lagi di titik itu).
 * Permintaan berpotongan tidak dilambatkan. Hanya URL yang dipilih [shouldChunk] (tautan langsung YouTube); proxy, file
 * lokal, dan lainnya lewat apa adanya.
 */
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

    /** True bila potongan berikutnya terbuka; false = berkas habis. */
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
            val n = upstream.read(buffer, offset, length)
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
                        // Potongan terputus sebelum waktunya padahal berkas masih ada (sinyal lag): itu galat, BUKAN akhir
                        // lagu. Sisanya diminta lagi dari byte terakhir; potongan kosong berulang dilempar sebagai galat
                        // supaya pemain mengulang dengan jeda, bukan menganggap lagu sudah habis.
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

/** `Content-Range: bytes 0-2097151/12345678` -> 12345678; null bila tidak ada / bentuk lain (`*`). */
internal fun totalFromContentRange(headers: Map<String, List<String>>): Long? {
    val value =
        headers.entries
            .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
            ?.value
            ?.firstOrNull() ?: return null
    return value.substringAfterLast('/', "").trim().toLongOrNull()?.takeIf { it > 0 }
}
