package com.musicverse.shared.data.storage

import com.musicverse.shared.core.coroutines.guarded
import com.musicverse.shared.core.dispatch.AppDispatchers
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.db.MusicVerseDb
import kotlinx.coroutines.withContext

/**
 * [KeyValueStore] di atas tabel `kv` SQLDelight (D10-1/D10-2). Semua akses di dispatcher I/O. Galat tulis menjadi
 * `Err(Unexpected(kind))` lewat [guarded] (tanpa pesan exception, D7-2); pembatalan korutin tetap dilempar.
 *
 * Kunci berawalan `mv2:` dicadangkan untuk penanda internal aplikasi baru (mis. [LEGACY_IMPORT_MARKER_KEY]); kunci
 * legacy (`musicverse:*`, `mv:*`) disimpan apa adanya.
 */
class SqlKeyValueStore(
    private val db: MusicVerseDb,
    private val dispatchers: AppDispatchers,
) : KeyValueStore {
    override suspend fun get(key: String): String? =
        withContext(dispatchers.io) { db.kvQueries.selectValue(key).executeAsOneOrNull() }

    override suspend fun set(
        key: String,
        value: String,
    ): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) { db.kvQueries.upsert(key, value) }
            Outcome.Ok(Unit)
        }

    override suspend fun remove(key: String): AppResult<Unit> =
        guarded {
            withContext(dispatchers.io) { db.kvQueries.deleteKey(key) }
            Outcome.Ok(Unit)
        }

    override suspend fun keys(prefix: String): List<String> =
        withContext(dispatchers.io) { db.kvQueries.selectKeys(prefix = prefix, prefixLength = prefix.codePointLength().toString()).executeAsList() }
}

/** Jumlah code point (bukan unit UTF-16): `substr` SQLite menghitung karakter. SQLDelight menebak parameternya `String`; SQLite mengubahnya jadi bilangan bulat. */
private fun String.codePointLength(): Long = count { !it.isLowSurrogate() }.toLong()
