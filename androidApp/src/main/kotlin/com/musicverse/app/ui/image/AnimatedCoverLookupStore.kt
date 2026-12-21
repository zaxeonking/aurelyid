package com.musicverse.app.ui.image

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.musicverse.shared.animatedcover.AnimatedCover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Sampul yang sudah ketemu dipercaya selama ini sebelum sumber ditanya lagi (tautan CDN bisa kedaluwarsa). */
private const val FOUND_FOR_MS = 7L * 24 * 60 * 60 * 1000

/**
 * Lagu tanpa sampul bergerak ditanya lagi setelah ini. Sengaja pendek: [AnimatedCoverRepository] mengembalikan null juga
 * saat sumber hanya sedang gagal, dan itu tidak boleh menempel lama sebagai "lagu ini tidak punya".
 */
private const val MISSING_FOR_MS = 2L * 60 * 60 * 1000

private const val MAX_SONGS = 2_000

/** Rentetan lagu yang mulai berturut-turut hanya ditulis ke HP sekali. */
private const val SAVE_DELAY_MS = 3_000L

private const val FILE_NAME = "animated_cover_lookups.json"

/**
 * Sampul bergerak yang didapat tiap lagu, disimpan di HP (cara Mochy: `CanvasLookupStore`) supaya lagu yang pernah
 * dilihat tidak menanyai Apple Music / Spotify lagi setiap aplikasi dibuka. [AnimatedCoverRepository] sendiri hanya
 * memo di memori selama proses hidup.
 */
internal object AnimatedCoverLookupStore {
    /** Jawaban yang sudah diketahui: sampulnya, atau null bila lagu ini diketahui tidak punya. */
    class Known(val cover: AnimatedCover?)

    private class Entry(val cover: AnimatedCover?, val at: Long)

    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var entries: LinkedHashMap<String, Entry>? = null
    private var saveJob: Job? = null
    private var dirty = false

    fun keyFor(
        title: String,
        artist: String,
        album: String,
        durationSec: Int?,
    ): String = listOf(title.trim().lowercase(), artist.trim().lowercase(), album.trim().lowercase(), durationSec?.toString().orEmpty()).joinToString("|")

    suspend fun find(
        context: Context,
        key: String,
    ): Known? =
        lock.withLock {
            val map = load(context)
            val entry = map[key] ?: return@withLock null
            val life = if (entry.cover != null) FOUND_FOR_MS else MISSING_FOR_MS
            if (System.currentTimeMillis() - entry.at > life) {
                map.remove(key)
                scheduleSave(context)
                return@withLock null
            }
            Known(entry.cover)
        }

    suspend fun keep(
        context: Context,
        key: String,
        cover: AnimatedCover?,
    ) {
        // Tanpa internet semua sumber menjawab kosong, dan itu tidak boleh menempel sebagai "lagu ini tidak punya".
        if (cover == null && !online(context)) return
        lock.withLock {
            val map = load(context)
            map[key] = Entry(cover, System.currentTimeMillis())
            while (map.size > MAX_SONGS) map.remove(map.keys.first())
            scheduleSave(context)
        }
    }

    /** Buang satu lagu (mis. tautannya ditolak semua), supaya pemutaran berikutnya mencari ulang. */
    suspend fun forget(
        context: Context,
        key: String,
    ) {
        lock.withLock {
            if (load(context).remove(key) != null) scheduleSave(context)
        }
    }

    suspend fun clear(context: Context) =
        lock.withLock {
            saveJob?.cancel()
            saveJob = null
            dirty = false
            entries = null
            withContext(Dispatchers.IO) { file(context).delete() }
        }

    fun bytes(context: Context): Long = file(context).length()

    // Dipanggil sambil memegang kunci.
    private suspend fun load(context: Context): LinkedHashMap<String, Entry> {
        entries?.let { return it }
        val read = withContext(Dispatchers.IO) { runCatching { parse(file(context).readText()) }.getOrNull() }
        // Urut menurut pemakaian terakhir, jadi yang paling lama tak dipakai yang dibuang saat penuh.
        val map = LinkedHashMap<String, Entry>(maxOf(16, read?.size ?: 0), 0.75f, true)
        read?.let(map::putAll)
        entries = map
        return map
    }

    // Dipanggil sambil memegang kunci.
    private fun scheduleSave(context: Context) {
        dirty = true
        if (saveJob?.isActive == true) return
        val app = context.applicationContext
        saveJob =
            scope.launch {
                delay(SAVE_DELAY_MS)
                lock.withLock {
                    saveJob = null
                    val map = entries ?: return@withLock
                    dirty = false
                    // Berkas samping lalu ditukar, supaya macet di tengah tulis tidak meninggalkan daftar separuh.
                    runCatching {
                        val target = file(app)
                        val temp = File(target.parentFile, "$FILE_NAME.tmp")
                        temp.writeText(serialize(map))
                        if (!temp.renameTo(target)) {
                            temp.copyTo(target, overwrite = true)
                            temp.delete()
                        }
                    }
                }
            }
    }

    private fun serialize(map: Map<String, Entry>): String {
        val root = JSONObject()
        for ((key, e) in map) {
            val o = JSONObject().put("at", e.at)
            e.cover?.let { c ->
                o.put("u", c.videoUrl).put("s", c.source)
                c.fallbackUrl?.let { o.put("f", it) }
            }
            root.put(key, o)
        }
        return root.toString()
    }

    private fun parse(text: String): Map<String, Entry> {
        val root = JSONObject(text)
        val out = LinkedHashMap<String, Entry>()
        for (key in root.keys()) {
            val o = root.optJSONObject(key) ?: continue
            // Klip video musik Apple bukan canvas (sumbernya sudah dicabut): entri lama dibuang supaya dicari ulang.
            if (o.optString("s") == "apple-video") continue
            val url = o.optString("u").takeIf { it.isNotBlank() }
            val cover = url?.let { AnimatedCover(it, o.optString("s"), o.optString("f").takeIf { f -> f.isNotBlank() }) }
            out[key] = Entry(cover, o.optLong("at", 0L))
        }
        return out
    }

    private fun file(context: Context) = File(context.applicationContext.cacheDir, FILE_NAME)

    /** Jaringan yang benar-benar sampai internet, bukan Wi-Fi yang masih di balik halaman login. */
    private fun online(context: Context): Boolean =
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(false)
}

/** Lupakan semua sampul bergerak yang tersimpan: daftar lagu dan video loop-nya (untuk tombol bersihkan penyimpanan). */
internal suspend fun forgetKeptAnimatedCovers(context: Context) =
    withContext(Dispatchers.IO) {
        AnimatedCoverLookupStore.clear(context)
        runCatching { CanvasVideoCache.clear(context.applicationContext) }
    }

/** Ruang yang dipakai sampul bergerak tersimpan (daftar + video), untuk layar penyimpanan. */
internal suspend fun keptAnimatedCoverBytes(context: Context): Long =
    withContext(Dispatchers.IO) { AnimatedCoverLookupStore.bytes(context) + CanvasVideoCache.bytes(context.applicationContext) }
