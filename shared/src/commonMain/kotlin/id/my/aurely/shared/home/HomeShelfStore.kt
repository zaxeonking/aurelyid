package id.my.aurely.shared.home

import id.my.aurely.shared.core.coroutines.launchGuarded
import id.my.aurely.shared.core.log.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class HomeShelfStore(
    private val scope: CoroutineScope,
    private val service: HomeFeedService,
    private val logger: Logger,
) {
    private val mutable = MutableStateFlow<Map<String, ShelfState>>(emptyMap())
    private val jobs = ArrayList<Job>()

    val states: StateFlow<Map<String, ShelfState>> = mutable.asStateFlow()

    fun stateOf(id: String): ShelfState = mutable.value[id] ?: ShelfState.Idle

    fun ensure(def: ShelfDef) {
        var start = false
        mutable.update { map ->
            start = !map.containsKey(def.id)
            if (start) map + (def.id to ShelfState.Loading) else map
        }
        if (!start) return
        jobs +=
            scope.launchGuarded(logger, onError = { set(def.id, ShelfState.Empty) }) {
                val data = service.loadShelf(def)
                set(def.id, if (data == null) ShelfState.Empty else ShelfState.Ready(data))
            }
    }

    fun reset() {
        jobs.forEach { it.cancel() }
        jobs.clear()
        mutable.value = emptyMap()
    }

    private fun set(
        id: String,
        state: ShelfState,
    ) {
        mutable.update { it + (id to state) }
    }
}
