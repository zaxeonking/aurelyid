package com.musicverse.app.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach

/**
 * Cache nilai terakhir tiap daftar (per kunci, selama proses hidup).
 *
 * Masalah yang diperbaiki: `collectAsState(initial = emptyList())` pada Flow dingin selalu mulai dari KOSONG setiap
 * layar masuk komposisi lagi (mis. saat kembali dari halaman detail). Beberapa frame itu dianggap "daftar kosong",
 * jadi empty state ("Load playlist") dan baris akun muncul sekilas menimpa daftar yang sedang memudar masuk.
 * Dengan cache, layar langsung mulai dari data terakhir lalu diperbarui oleh emisi asli.
 */
private object FlowCache {
    private val map = ConcurrentHashMap<String, Any>()

    fun has(key: String): Boolean = map.containsKey(key)

    fun put(key: String, value: Any?) {
        if (value == null) map.remove(key) else map[key] = value
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> get(key: String): T? = map[key] as? T

    fun clear() = map.clear()
}

/** Kosongkan semua cache (panggil saat data dihapus/ganti akun supaya tidak ada sisa daftar lama). */
fun clearCachedFlows() = FlowCache.clear()

/** Seperti `collectAsState(initial)`, tapi nilai awalnya = emisi terakhir untuk [key] (jatuh ke [fallback] bila belum ada). */
@Composable
fun <T> Flow<T>.collectAsStateCached(key: String, fallback: T): State<T> {
    val start = remember(key) { FlowCache.get<T>(key) ?: fallback }
    val tapped = remember(this, key) { this.onEach { FlowCache.put(key, it) } }
    return tapped.collectAsState(initial = start)
}

/**
 * true bila [key] pernah terisi (cache ada) ATAU emisi pertama [source] sudah tiba. Dipakai menahan empty state sampai
 * data benar-benar dimuat, supaya "daftar kosong" tidak berkedip pada pembukaan pertama.
 */
@Composable
fun <T> rememberLoaded(key: String, source: Flow<T>): State<Boolean> =
    produceState(initialValue = FlowCache.has(key), key, source) {
        if (!value) {
            source.first()
            value = true
        }
    }
