package id.my.aurely.shared.library

import id.my.aurely.shared.data.storage.KeyValueStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

const val REMOTE_AUTO_CHECKED_KEY = "aurely:remote-auto-checked:v1"

private const val MAX_REMEMBERED = 1000

class RemoteAutoCheckStore(
    private val store: KeyValueStore,
) {
    private val lock = Mutex()

    suspend fun markIfNew(id: String): Boolean =
        lock.withLock {
            val seen = store.get(REMOTE_AUTO_CHECKED_KEY)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()
            if (id in seen) return@withLock false
            store.set(REMOTE_AUTO_CHECKED_KEY, (seen + id).takeLast(MAX_REMEMBERED).joinToString("\n"))
            true
        }
}
