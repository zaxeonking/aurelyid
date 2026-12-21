package com.musicverse.shared.data.storage

import kotlinx.coroutines.CancellationException

/**
 * Saklar on/off sederhana di [KeyValueStore] (fitur baru). Nilai tersimpan "1"/"0"; kunci belum ada atau tak dikenal
 * = [default]. Galat baca/tulis tidak dilempar: baca gagal = [default], tulis gagal = false.
 */
class StoredFlag(
    private val store: KeyValueStore,
    private val key: String,
    private val default: Boolean,
) {
    suspend fun get(): Boolean =
        try {
            when (store.get(key)) {
                "1" -> true
                "0" -> false
                else -> default
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            default
        }

    /** True bila tersimpan. */
    suspend fun set(value: Boolean): Boolean =
        try {
            store.set(key, if (value) "1" else "0") is com.musicverse.shared.core.result.Outcome.Ok
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            false
        }
}

/** Kunci saklar fitur baru. */
object FeatureFlagKeys {
    /** Pengisian indeks lirik otomatis di latar belakang. */
    const val LYRIC_INDEX_AUTO: String = "mv2:lyric-index-auto:v1"

    /** Playlist "Baru kutemukan" bulan lalu dibuat otomatis tiap awal bulan. */
    const val DISCOVERY_AUTO: String = "mv2:discovery-auto:v1"
}
