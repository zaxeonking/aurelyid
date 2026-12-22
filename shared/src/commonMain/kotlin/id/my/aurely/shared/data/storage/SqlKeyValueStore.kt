package id.my.aurely.shared.data.storage

import id.my.aurely.shared.core.coroutines.guarded
import id.my.aurely.shared.core.dispatch.AppDispatchers
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.db.AurelyDb
import kotlinx.coroutines.withContext

class SqlKeyValueStore(
    private val db: AurelyDb,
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

private fun String.codePointLength(): Long = count { !it.isLowSurrogate() }.toLong()
