package com.musicverse.shared.domain.lyrics.embedded

import android.content.ContentUris
import android.content.Context
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.localIdOf
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [EmbeddedLyricsSource] untuk lagu lokal Android: `local:<id>` = id MediaStore (sama dengan
 * `MediaStoreLocalAudioSource`). Berkas dibuka hanya-baca dan hanya tag-nya yang dibaca ([EmbeddedLyrics]).
 * Izin dicabut, berkas sudah dihapus, atau format tak dikenal = `null`.
 */
class MediaStoreEmbeddedLyricsSource(
    private val context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : EmbeddedLyricsSource {
    override suspend fun read(track: Track): String? {
        val mediaId = localIdOf(track.externalUrl)?.toLongOrNull() ?: return null
        return withContext(io) {
            try {
                readBlocking(mediaId)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: SecurityException) {
                null
            } catch (failure: IOException) {
                null
            } catch (failure: RuntimeException) {
                null
            }
        }
    }

    private fun readBlocking(mediaId: Long): String? {
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaId)
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
        // Aliran memiliki descriptor dan menutupnya bersama channel; menutup descriptor mentah dan ParcelFileDescriptor
        // terpisah = double close yang bisa membuat Android abort.
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).channel.use { channel ->
            EmbeddedLyrics.find(ChannelSource(channel))
        }
    }

    private class ChannelSource(
        private val channel: FileChannel,
    ) : EmbeddedLyrics.Source {
        override val size: Long = channel.size()

        override fun read(
            position: Long,
            length: Int,
        ): ByteArray {
            if (position < 0 || position >= size || length <= 0) return ByteArray(0)
            val buffer = ByteBuffer.allocate(minOf(length.toLong(), size - position).toInt())
            var at = position
            while (buffer.hasRemaining()) {
                val read = channel.read(buffer, at)
                if (read <= 0) break
                at += read
            }
            return buffer.array().copyOf(buffer.position())
        }
    }
}
