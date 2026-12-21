package com.musicverse.app.ui.image

import coil3.intercept.Interceptor
import coil3.request.ImageRequest
import coil3.request.ImageResult
import com.musicverse.shared.cover.OfflineCoverStore
import com.musicverse.shared.domain.track.isSafeHttpUrl
import com.musicverse.shared.sync.remote.CoverSize
import com.musicverse.shared.sync.remote.resizeCoverUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Padanan `OfflineArtworkInterceptor` Auralys untuk Coil 3. Untuk alamat http(s):
 * 1. berkas sudah ada di [OfflineCoverStore] -> pakai berkas itu (jalan tanpa internet);
 * 2. belum ada -> unduh versi [CoverSize.Stored] (dirapikan [resizeCoverUrl]), simpan, lalu pakai berkas itu;
 * 3. unduhan gagal (offline, 404, bukan gambar) -> lanjutkan permintaan asli supaya Coil/UI menangani galatnya
 *    (gradien cadangan tetap tampil).
 * Alamat lain (`file://`, `content://`, resource) tidak disentuh.
 */
class OfflineCoverInterceptor(
    private val store: OfflineCoverStore,
    private val client: OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build(),
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String
        if (url == null || !isSafeHttpUrl(url)) return chain.proceed()
        val file = store.get(url) ?: fetchOnce(url) ?: return chain.proceed()
        val request: ImageRequest = chain.request.newBuilder().data(file).build()
        return chain.withRequest(request).proceed()
    }

    /** Satu unduhan per sampul: baris lain yang meminta sampul sama menunggu lalu memakai berkas yang sudah tersimpan. */
    private suspend fun fetchOnce(url: String): java.io.File? {
        val lock = locks.getOrPut(store.fileFor(url).name) { Mutex() }
        return lock.withLock {
            store.get(url) ?: download(url)?.let { store.saveIfMissing(url, it) }
        }
    }

    private suspend fun download(url: String): ByteArray? {
        val target = resizeCoverUrl(url, CoverSize.Stored) ?: return null
        return try {
            runInterruptible(Dispatchers.IO) {
                client.newCall(Request.Builder().url(target).build()).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = response.body ?: return@use null
                    if (body.contentLength() > MAX_BYTES) return@use null
                    val bytes = body.source().readByteArray()
                    bytes.takeIf { it.size <= MAX_BYTES && looksLikeImage(it) }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun looksLikeImage(b: ByteArray): Boolean =
        b.size > 12 &&
            (
                (b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()) || // JPEG
                    (b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()) || // PNG
                    (b[0] == 'R'.code.toByte() && b[8] == 'W'.code.toByte()) // WEBP (RIFF....WEBP)
            )

    private val locks = ConcurrentHashMap<String, Mutex>()

    private companion object {
        const val MAX_BYTES = 8L * 1024 * 1024
    }
}
