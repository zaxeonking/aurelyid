package com.musicverse.app.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Pemuat sampul untuk notifikasi/layar kunci. Padanan `fetchCover` legacy **[K]**: batas 4 MB, waktu tunggu
 * 10 dtk, diperkecil sampai sisi terpendek >= 512 px; memo 16 sampul terakhir. Sampul hanya pemanis: segala
 * kegagalan = null. Panggil [load] dari thread IO; [peek] aman dari mana saja.
 *
 * Sumber boleh http(s) (sampul jaringan) ATAU lokal: `file://`, `content://`, atau jalur berkas mutlak
 * (sampul unduhan / folder Lokal). Sumber lokal tidak butuh jaringan, jadi sampul tetap tampil saat offline.
 *
 * Sinyal lag: sampul jaringan disimpan juga ke DISK (`cacheDir/notif-covers`, maks [DISK_MAX_FILES] berkas) dan diulang
 * sekali bila gagal, jadi lagu yang pernah dimuat / sudah dipramuat ([prefetch]) tampil seketika tanpa menunggu jaringan.
 */
internal class CoverLoader(private val context: Context) {
    private val memo =
        object : LinkedHashMap<String, Bitmap>(MEMO_SIZE, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>): Boolean =
                size > MEMO_SIZE
        }

    @Synchronized
    fun peek(url: String): Bitmap? = memo[url]

    /** Memo, lalu disk. Cepat (tanpa jaringan) tapi menyentuh disk: panggil dari thread IO. */
    fun peekCached(source: String): Bitmap? {
        peek(source)?.let { return it }
        val bitmap = readDisk(source)?.let { decode(it) } ?: return null
        synchronized(this) { memo[source] = bitmap }
        return bitmap
    }

    fun load(url: String): Bitmap? {
        peekCached(url)?.let { return it }
        val bitmap = download(url) ?: return null
        synchronized(this) { memo[url] = bitmap }
        return bitmap
    }

    /** Pramuat diam-diam (sampul lagu berikutnya); hasil masuk memo + disk. Panggil dari thread IO. */
    fun prefetch(source: String) {
        load(source)
    }

    // ------------------------------------------------------------ cache disk (hanya sampul jaringan)

    private val diskDir: File by lazy { File(context.cacheDir, "notif-covers").also { it.mkdirs() } }

    private fun isNetwork(source: String): Boolean =
        !source.startsWith("content://") && !source.startsWith("file://") && !source.startsWith("/")

    private fun diskFile(source: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest(source.toByteArray())
        return File(diskDir, digest.joinToString("") { "%02x".format(it) })
    }

    private fun readDisk(source: String): ByteArray? {
        if (!isNetwork(source)) return null
        return try {
            val file = diskFile(source)
            if (file.isFile && file.length() > 0L) {
                file.setLastModified(System.currentTimeMillis()) // LRU
                file.readBytes()
            } else {
                null
            }
        } catch (e: java.io.IOException) {
            null
        }
    }

    private fun writeDisk(
        source: String,
        data: ByteArray,
    ) {
        if (!isNetwork(source)) return
        try {
            val target = diskFile(source)
            val tmp = File(diskDir, target.name + ".tmp")
            tmp.writeBytes(data)
            if (!tmp.renameTo(target)) tmp.delete()
            pruneDisk()
        } catch (e: java.io.IOException) {
            // Cache hanya pemanis.
        }
    }

    private fun pruneDisk() {
        val files = diskDir.listFiles()?.filter { it.isFile } ?: return
        if (files.size <= DISK_MAX_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - DISK_MAX_FILES).forEach { it.delete() }
    }

    private fun download(source: String): Bitmap? =
        try {
            when {
                source.startsWith("content://") ->
                    context.contentResolver.openInputStream(Uri.parse(source))?.use { readCapped(it) }
                source.startsWith("file://") -> Uri.parse(source).path?.let { readFile(File(it)) }
                source.startsWith("/") -> readFile(File(source))
                else -> downloadHttpCached(source)
            }?.let { decode(it) }
        } catch (e: java.io.IOException) {
            null
        } catch (e: RuntimeException) {
            null
        }

    /** Jaringan: coba [HTTP_ATTEMPTS] kali (sinyal lag sering gagal sekali lalu lancar); berhasil = simpan ke disk. */
    private fun downloadHttpCached(url: String): ByteArray? {
        repeat(HTTP_ATTEMPTS) {
            val data =
                try {
                    downloadHttp(url)
                } catch (e: java.io.IOException) {
                    null
                }
            if (data != null) {
                writeDisk(url, data)
                return data
            }
        }
        return null
    }

    private fun readFile(file: File): ByteArray? = if (file.isFile) file.inputStream().use { readCapped(it) } else null

    /** Baca sampai habis; null bila melewati [MAX_BYTES]. */
    private fun readCapped(input: InputStream): ByteArray? {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(CHUNK_BYTES)
        while (true) {
            val n = input.read(chunk)
            if (n <= 0) break
            buffer.write(chunk, 0, n)
            if (buffer.size() > MAX_BYTES) return null
        }
        return buffer.toByteArray()
    }

    private fun downloadHttp(url: String): ByteArray? {
        var connection: HttpURLConnection? = null
        try {
            connection = URL(url).openConnection() as? HttpURLConnection ?: return null
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            return connection.inputStream.use { readCapped(it) }
        } finally {
            connection?.disconnect()
        }
    }

    private fun decode(data: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= TARGET_PX && bounds.outHeight / (sample * 2) >= TARGET_PX) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(data, 0, data.size, options)
    }

    private companion object {
        const val MEMO_SIZE = 16
        const val TIMEOUT_MS = 6_000
        const val HTTP_ATTEMPTS = 2
        const val DISK_MAX_FILES = 60
        const val CHUNK_BYTES = 16 * 1024
        const val MAX_BYTES = 4 * 1024 * 1024
        const val TARGET_PX = 512
    }
}
