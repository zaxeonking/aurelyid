package com.musicverse.app.session

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Catatan keadaan aplikasi di folder internal HP (`files/session/`): halaman terakhir (tumpukan navigasi) dan isi
 * kolom/tab penting. Dibaca sekali saat start ("Memuat konfigurasi"), ditulis ulang tiap ada perubahan (debounce),
 * lalu DIPAKSA tulis saat app ke latar belakang / ditutup / sistem butuh memori. Tulis atomik (tmp -> fsync -> rename)
 * dengan dua slot (`session.json` + `session.bak`), jadi proses dimatikan di tengah menulis tidak merusak catatan.
 *
 * Tetap terpakai setelah pembaruan APK (folder `files/` ikut bertahan); berkas tak terbaca = mulai bersih, tidak crash.
 */
class SessionSnapshotStore(
    context: Context,
    private val versionCode: Long,
) {
    private val dir = File(context.filesDir, "session").apply { mkdirs() }
    private val main = File(dir, "session.json")
    private val backup = File(dir, "session.bak")
    private val tmp = File(dir, "session.tmp")

    /** Manifest hasil pemuatan konfigurasi pemasangan/pembaruan (lihat [writePrepared]). */
    private val prepared = File(dir, "prepared.json")

    private val io = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "mv-session-io").apply { isDaemon = true } }
    private val lock = Any()
    private val writeLock = Any()
    private val dirty = AtomicBoolean(false)
    private val scheduled = AtomicBoolean(false)
    private var nav: String? = null
    private val ui = LinkedHashMap<String, String>()
    @Volatile private var loaded = false

    /** Muat catatan ke memori (aman dipanggil berkali-kali; tak melempar). */
    fun preload() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val json = readFile(main) ?: readFile(backup)
            if (json != null) {
                nav = json.optString("nav").takeIf { it.isNotEmpty() }
                json.optJSONObject("ui")?.let { o -> o.keys().forEach { k -> ui[k] = o.optString(k) } }
            }
            loaded = true
        }
    }

    /** Tumpukan navigasi terakhir (teks `NavState.encode`), atau null bila belum ada catatan. */
    fun navText(): String? {
        preload()
        return synchronized(lock) { nav }
    }

    fun ui(key: String): String? {
        preload()
        return synchronized(lock) { ui[key] }
    }

    fun putNav(text: String) {
        preload()
        synchronized(lock) { if (nav == text) return; nav = text }
        markDirty()
    }

    fun putUi(key: String, value: String) {
        preload()
        synchronized(lock) { if (ui[key] == value) return; ui[key] = value }
        markDirty()
    }

    /** Tulis tertunda (debounce 400 ms) supaya ketikan/gulir cepat tidak menulis berkali-kali. */
    private fun markDirty() {
        dirty.set(true)
        if (scheduled.compareAndSet(false, true)) {
            io.schedule({
                scheduled.set(false)
                if (dirty.getAndSet(false)) writeNow()
            }, DEBOUNCE_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
    }

    /** Tulis SEKARANG dan tunggu selesai. Dipanggil saat ke latar belakang, ditutup, atau memori menipis. */
    fun flushNow() {
        if (!loaded) return
        if (dirty.getAndSet(false)) writeNow()
    }

    private fun writeNow() = synchronized(writeLock) {
        val body =
            synchronized(lock) {
                JSONObject()
                    .put("schema", SCHEMA)
                    .put("versionCode", versionCode)
                    .put("savedAt", System.currentTimeMillis())
                    .put("nav", nav ?: "")
                    .put("ui", JSONObject(ui as Map<*, *>))
                    .toString()
            }
        runCatching {
            FileOutputStream(tmp).use { out ->
                out.write(body.toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            // Slot lama jadi cadangan, baru yang baru dipasang (rename atomik di partisi yang sama).
            if (main.exists()) main.copyTo(backup, overwrite = true)
            if (!tmp.renameTo(main)) {
                main.delete()
                tmp.renameTo(main)
            }
        }
    }

    /**
     * Catatan pemasangan baru / pembaruan: versi, waktu, dan ringkasan apa saja yang sudah dimuat. Dipanggil dari
     * langkah "Konfigurasi" di layar Menyiapkan setelah pemuatan selesai.
     */
    fun writePrepared(summary: Map<String, Long>) {
        runCatching {
            val o = JSONObject().put("schema", SCHEMA).put("versionCode", versionCode).put("preparedAt", System.currentTimeMillis())
            o.put("loaded", JSONObject(summary as Map<*, *>))
            FileOutputStream(prepared).use { it.write(o.toString().toByteArray(Charsets.UTF_8)); it.fd.sync() }
        }
    }

    private fun readFile(f: File): JSONObject? =
        runCatching { if (f.isFile && f.length() > 0) JSONObject(f.readText(Charsets.UTF_8)) else null }.getOrNull()
            ?.takeIf { it.optInt("schema", 0) in 1..SCHEMA }

    private companion object {
        const val SCHEMA = 1
        const val DEBOUNCE_MS = 400L
    }
}
