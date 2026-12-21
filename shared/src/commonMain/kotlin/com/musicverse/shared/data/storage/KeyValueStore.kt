package com.musicverse.shared.data.storage

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Port penyimpanan kunci-nilai teks (pengaturan, penanda, data mentah yang belum punya tipe domain). Sengaja
 * TIDAK bergantung pada mesin (DataStore, SQLDelight, berkas): pilihan mesin = D10-1 (`10-storage.md` §4).
 * Kontrak: tidak melempar untuk galat yang diharapkan; tulis gagal dikembalikan sebagai `MvError.Storage`.
 */
interface KeyValueStore {
    suspend fun get(key: String): String?

    suspend fun set(
        key: String,
        value: String,
    ): AppResult<Unit>

    suspend fun remove(key: String): AppResult<Unit>

    /** Semua kunci berawalan [prefix] (kosong = semua), urut abjad. */
    suspend fun keys(prefix: String = ""): List<String>
}

/** Implementasi memori untuk tes dan pengembangan. Aman dipakai bersamaan. */
class InMemoryKeyValueStore : KeyValueStore {
    private val lock = Mutex()
    private val map = HashMap<String, String>()

    override suspend fun get(key: String): String? = lock.withLock { map[key] }

    override suspend fun set(
        key: String,
        value: String,
    ): AppResult<Unit> {
        lock.withLock { map[key] = value }
        return Outcome.Ok(Unit)
    }

    override suspend fun remove(key: String): AppResult<Unit> {
        lock.withLock { map.remove(key) }
        return Outcome.Ok(Unit)
    }

    override suspend fun keys(prefix: String): List<String> =
        lock.withLock { map.keys.filter { it.startsWith(prefix) }.sorted() }
}
