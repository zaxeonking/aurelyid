package id.my.aurely.shared.data.storage

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface KeyValueStore {
    suspend fun get(key: String): String?

    suspend fun set(
        key: String,
        value: String,
    ): AppResult<Unit>

    suspend fun remove(key: String): AppResult<Unit>

    suspend fun keys(prefix: String = ""): List<String>
}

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
