package com.musicverse.shared.home

import com.musicverse.shared.core.coroutines.launchGuarded
import com.musicverse.shared.core.log.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Penampung status semua deretan Beranda (legacy `hooks/useHomeShelf.ts`, satu salinan per deretan). Disimpan di luar
 * komposisi supaya gulir `LazyColumn` (item keluar lalu masuk lagi) tidak memuat ulang atau mengosongkan deretan.
 *
 * [ensure] dipanggil saat deretan masuk komposisi (padanan "dekat layar" 800 px, D21-14): hanya yang BELUM pernah
 * dimulai yang dimuat; sesudahnya status tetap (`Ready`/`Empty`) sampai [reset]. Gagal atau kosong = [ShelfState.Empty]
 * (deretan tidak tampil), seperti legacy. Panggil dari satu thread (UI).
 */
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

    /** Batalkan pemuatan yang berjalan dan lupakan semua status (Beranda dibuka ulang / tarik-segarkan). */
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
