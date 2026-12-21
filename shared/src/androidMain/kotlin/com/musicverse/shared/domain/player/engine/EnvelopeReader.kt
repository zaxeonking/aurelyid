package com.musicverse.shared.domain.player.engine

import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import java.nio.ByteOrder
import kotlin.math.sqrt

/** Envelope RMS (10 ms) dari lagu yang SUDAH utuh di cache pemutaran; tidak memakai jaringan. */
@UnstableApi
internal object EnvelopeReader {
    const val HOP_S = 0.01

    fun read(cache: SimpleCache, key: String): FloatArray? {
        val length = ContentMetadata.getContentLength(cache.getContentMetadata(key))
        if (length <= 0 || !cache.isCached(key, 0, length)) return null
        val source = CacheSource(cache, key, length)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(source)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            var perHop = format.getInteger(MediaFormat.KEY_SAMPLE_RATE) / 100 * format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val out = ArrayList<Float>()
            var sum = 0.0
            var count = 0
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var idle = 0
            while (idle < 500) {
                if (!inputDone) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = extractor.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (n < 0) {
                            c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = c.outputFormat
                    perHop = f.getInteger(MediaFormat.KEY_SAMPLE_RATE) / 100 * f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (o >= 0) {
                    idle = 0
                    val buffer = c.getOutputBuffer(o)!!
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    val pcm = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
                    while (pcm.hasRemaining()) {
                        val v = pcm.get() / 32768.0
                        sum += v * v
                        if (++count >= perHop) {
                            out.add(sqrt(sum / count).toFloat())
                            sum = 0.0
                            count = 0
                        }
                    }
                    c.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return out.toFloatArray()
                } else {
                    idle++
                }
            }
            return null
        } catch (e: Exception) {
            return null // format tak didukung / cache terhapus di tengah baca: pakai crossfade biasa
        } finally {
            codec?.release()
            extractor.release()
            source.close()
        }
    }

    private class CacheSource(cache: SimpleCache, private val key: String, private val length: Long) : MediaDataSource() {
        private val data = CacheDataSource(cache, null)
        private var next = -1L

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= length) return -1
            if (position != next) {
                data.close()
                data.open(DataSpec.Builder().setUri(Uri.parse("cache://audio")).setKey(key).setPosition(position).build())
            }
            val n = data.read(buffer, offset, size)
            if (n == C.RESULT_END_OF_INPUT) return -1
            next = position + n
            return n
        }

        override fun getSize(): Long = length

        override fun close() = data.close()
    }
}
