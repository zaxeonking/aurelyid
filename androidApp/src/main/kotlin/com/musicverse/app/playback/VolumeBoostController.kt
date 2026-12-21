package com.musicverse.app.playback

import com.musicverse.shared.boost.BOOST_KEY
import com.musicverse.shared.boost.boostGainMb
import com.musicverse.shared.boost.boostText
import com.musicverse.shared.boost.clampBoostDb
import com.musicverse.shared.boost.readBoostDb
import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

data class VolumeBoostUi(
    val db: Int = 0,
    val supported: Boolean = true,
) {
    val active: Boolean get() = db > 0
}

/**
 * Volume boost global. Dipakai pemutar penuh (sheet Pengaturan suara) dan mode ambient lewat `PlaybackHost.volumeBoost`,
 * jadi keduanya selalu menunjukkan nilai yang sama. Efek dipasang saat penggeser digeser, dipasang ulang saat sesi audio
 * berganti, dan dilepas saat nilai 0. Tulis ke penyimpanan ditunda 300 ms dan digabung. Thread utama.
 */
class VolumeBoostController(
    private val scope: CoroutineScope,
    private val store: KeyValueStore,
    private val engine: VolumeBoostEngine,
    private val sessionId: () -> Int?,
) {
    private val state = MutableStateFlow(VolumeBoostUi())
    val ui: StateFlow<VolumeBoostUi> = state
    private var started = false
    private var touched = false
    private var persistJob: Job? = null

    /** Idempoten. [changes] = snapshot pemutar (dipakai untuk mendeteksi sesi audio baru). */
    fun start(changes: Flow<Any?>) {
        if (started) return
        started = true
        scope.launch {
            val saved = readBoostDb(store.get(BOOST_KEY))
            if (!touched) state.value = state.value.copy(db = saved)
            reapply()
        }
        changes.map { sessionId() }.distinctUntilChanged().onEach { reapply() }.launchIn(scope)
    }

    fun setDb(db: Int) {
        val next = clampBoostDb(db)
        touched = true
        if (next == state.value.db) return
        state.value = state.value.copy(db = next)
        reapply()
        persist()
    }

    fun reset() = setDb(0)

    private fun reapply() {
        engine.apply(sessionId(), boostGainMb(state.value.db))
        if (state.value.supported != engine.supported) state.value = state.value.copy(supported = engine.supported)
    }

    private fun persist() {
        persistJob?.cancel()
        persistJob =
            scope.launch {
                delay(300)
                store.set(BOOST_KEY, boostText(state.value.db))
            }
    }
}
