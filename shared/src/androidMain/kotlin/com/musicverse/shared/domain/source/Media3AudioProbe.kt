package com.musicverse.shared.domain.source

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.MetadataRetriever
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executor
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [AudioProbe] dengan `MetadataRetriever` Media3 (padanan `probeAudioDuration` legacy): hanya membaca metadata (tanpa
 * memutar) lewat pengekstrak yang sama dengan mesin pemutar. Null bila durasi tak terbaca, gagal dimuat, tidak
 * terhingga (siaran langsung), atau lewat batas waktu. Pembatalan membatalkan pembacaan dan menutup retriever.
 *
 * **[W] API `MetadataRetriever.Builder(...).retrieveDurationUs()` ditulis dari ingatan dan BELUM dikompilasi** dengan
 * media3 1.11.1; bila namanya beda, hanya berkas ini yang perlu disesuaikan. Tanpa tes otomatis (butuh perangkat).
 */
@OptIn(UnstableApi::class)
class Media3AudioProbe(
    context: Context,
) : AudioProbe {
    private val appContext = context.applicationContext

    override suspend fun probeDurationSeconds(
        url: String,
        timeoutMs: Long,
    ): Double? = withTimeoutOrNull(timeoutMs) { readDuration(url) }

    private suspend fun readDuration(url: String): Double? {
        val retriever =
            try {
                MetadataRetriever.Builder(appContext, MediaItem.fromUri(url)).build()
            } catch (e: Exception) {
                return null
            }
        return try {
            val micros = retriever.retrieveDurationUs().awaitResult()
            if (micros == C.TIME_UNSET || micros <= 0L) null else micros / MICROS_PER_SECOND
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } finally {
            retriever.close()
        }
    }

    private companion object {
        const val MICROS_PER_SECOND = 1_000_000.0
    }
}

private suspend fun <T> ListenableFuture<T>.awaitResult(): T =
    suspendCancellableCoroutine { cont ->
        addListener(
            {
                try {
                    cont.resume(get())
                } catch (e: Exception) {
                    cont.resumeWithException(e)
                }
            },
            Executor { it.run() },
        )
        cont.invokeOnCancellation { cancel(true) }
    }
