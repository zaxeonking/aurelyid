package id.my.aurely.app.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach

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

fun clearCachedFlows() = FlowCache.clear()

@Composable
fun <T> Flow<T>.collectAsStateCached(key: String, fallback: T): State<T> {
    val start = remember(key) { FlowCache.get<T>(key) ?: fallback }
    val tapped = remember(this, key) { this.onEach { FlowCache.put(key, it) } }
    return tapped.collectAsState(initial = start)
}

@Composable
fun <T> rememberLoaded(key: String, source: Flow<T>): State<Boolean> =
    produceState(initialValue = FlowCache.has(key), key, source) {
        if (!value) {
            source.first()
            value = true
        }
    }
