package com.musicverse.shared.cover

import com.musicverse.shared.sync.remote.coverKeyText
import java.io.File
import java.security.MessageDigest

/**
 * Penyimpanan sampul offline (padanan `OfflineArtworkStore` Auralys): satu berkas per sampul di `filesDir/covers`
 * (bukan cacheDir, jadi tidak ikut terhapus saat "bersihkan cache"). Kunci = hash alamat TANPA ukuran
 * ([coverKeyText]); berkas dipakai ulang lintas ukuran. Pemangkasan LRU lewat `lastModified`.
 */
class OfflineCoverStore(
    private val dir: File,
    private val maxBytes: Long = 200L * 1024 * 1024,
) {
    private var savesSinceTrim = 0

    fun fileFor(url: String): File = File(dir, sha1Hex(coverKeyText(url)) + ".img")

    /** Berkas tersimpan (dan dianggap "baru dipakai"), atau null. */
    fun get(url: String): File? {
        val f = fileFor(url)
        if (!f.isFile || f.length() < MIN_BYTES) return null
        f.setLastModified(System.currentTimeMillis())
        return f
    }

    /** Simpan bila belum ada. Tulis ke berkas sementara lalu pindah, supaya tidak ada berkas setengah jadi. */
    @Synchronized
    fun saveIfMissing(
        url: String,
        bytes: ByteArray,
    ): File? {
        if (bytes.size < MIN_BYTES) return null
        dir.mkdirs()
        val dest = fileFor(url)
        if (dest.isFile && dest.length() >= MIN_BYTES) return dest
        val tmp = File(dest.path + ".tmp")
        var saved: File? = null
        try {
            tmp.writeBytes(bytes)
            if (tmp.renameTo(dest)) saved = dest
        } catch (e: java.io.IOException) {
            saved = null
        } finally {
            if (tmp.exists()) tmp.delete()
        }
        if (++savesSinceTrim >= TRIM_EVERY) trim()
        return saved
    }

    /** Hapus berkas paling lama dipakai sampai total <= [maxBytes]. */
    @Synchronized
    fun trim() {
        savesSinceTrim = 0
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".img") }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= maxBytes) break
            total -= f.length()
            f.delete()
        }
    }

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun sha1Hex(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val MIN_BYTES = 64
        const val TRIM_EVERY = 20
    }
}
