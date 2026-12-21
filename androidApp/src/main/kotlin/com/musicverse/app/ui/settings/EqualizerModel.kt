package com.musicverse.app.ui.settings

import com.musicverse.app.playback.EqualizerEngine
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.equalizer.EQ_BUILT_IN
import com.musicverse.shared.equalizer.EQ_CUSTOM
import com.musicverse.shared.equalizer.EQ_FLAT
import com.musicverse.shared.equalizer.EQ_KEY
import com.musicverse.shared.equalizer.EQ_MAX_USER_PRESETS
import com.musicverse.shared.equalizer.EQ_PRESETS_KEY
import com.musicverse.shared.equalizer.EqPreset
import com.musicverse.shared.equalizer.EqState
import com.musicverse.shared.equalizer.SaveResult
import com.musicverse.shared.equalizer.clampGain
import com.musicverse.shared.equalizer.eqText
import com.musicverse.shared.equalizer.matchBuiltinPreset
import com.musicverse.shared.equalizer.readEq
import com.musicverse.shared.equalizer.readUserPresets
import com.musicverse.shared.equalizer.savePreset
import com.musicverse.shared.equalizer.userPresetsText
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

enum class EqSaveError { Empty, BuiltIn, Full }

data class EqUiState(
    val enabled: Boolean = false,
    /** Nama preset aktif atau "Custom" (sama dengan `EqState.preset` legacy). */
    val preset: String = "Flat",
    val gains: List<Double> = EQ_FLAT,
    val userPresets: List<EqPreset> = emptyList(),
    val supported: Boolean = true,
    val saveError: EqSaveError? = null,
    val maxPresets: Int = EQ_MAX_USER_PRESETS,
) {
    val isCustom: Boolean get() = preset == EQ_CUSTOM
    val userPresetSelected: Boolean get() = userPresets.any { it.name == preset }
}

/**
 * Pengaturan > Equalizer (padanan `services/equalizer.ts`). Layar berubah SEGERA saat slider digeser dan efek audio
 * dipasang saat itu juga; tulis ke penyimpanan ditunda 300 ms dan digabung. Efek dipasang ulang bila sesi audio
 * berganti ([changes] = snapshot pemutar) dan dilepas saat EQ mati.
 */
class EqualizerModel(
    private val scope: CoroutineScope,
    private val store: KeyValueStore,
    private val engine: EqualizerEngine,
    private val sessionId: () -> Int?,
    private val changes: Flow<Any?>,
) {
    private val state = MutableStateFlow(EqUiState())
    val ui: StateFlow<EqUiState> = state
    private var started = false
    private var persistJob: Job? = null

    /** Idempoten. Dipanggil sekali dari AppRoot supaya EQ yang menyala berlaku sejak lagu pertama. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            val eq = readEq(store.get(EQ_KEY))
            val presets = readUserPresets(store.get(EQ_PRESETS_KEY))
            state.value = state.value.copy(enabled = eq.enabled, preset = eq.preset, gains = eq.gains, userPresets = presets)
            reapply()
        }
        changes.map { sessionId() }.distinctUntilChanged().onEach { reapply() }.launchIn(scope)
    }

    fun setEnabled(on: Boolean) = update { it.copy(enabled = on) }

    /** `setEqPreset`: nama tak dikenal diabaikan. */
    fun applyPreset(name: String) {
        val p = (EQ_BUILT_IN + state.value.userPresets).firstOrNull { it.name == name } ?: return
        update { it.copy(preset = name, gains = p.gains) }
    }

    /** `setEqGain`: jepit + bulatkan 0,5; preset jadi nama preset BAWAAN yang persis sama atau "Custom". */
    fun setGain(
        band: Int,
        db: Double,
    ) = update { s ->
        if (band !in s.gains.indices) return@update s
        val g = s.gains.toMutableList().also { it[band] = clampGain(db) }
        s.copy(gains = g, preset = matchBuiltinPreset(g))
    }

    fun saveCurrentAs(name: String) {
        val s = state.value
        when (val r = savePreset(s.userPresets, name, s.gains)) {
            SaveResult.EmptyName -> state.value = s.copy(saveError = EqSaveError.Empty)
            SaveResult.BuiltInName -> state.value = s.copy(saveError = EqSaveError.BuiltIn)
            SaveResult.Full -> state.value = s.copy(saveError = EqSaveError.Full)
            is SaveResult.Saved -> {
                state.value = s.copy(userPresets = r.presets, preset = r.name, saveError = null)
                persistPresets()
                persistEq()
            }
        }
    }

    /** `deleteUserPreset`: bila sedang dipakai, pengaturan tetap tetapi namanya jadi "Custom". */
    fun deletePreset(name: String) {
        val s = state.value
        state.value =
            s.copy(
                userPresets = s.userPresets.filterNot { it.name == name },
                preset = if (s.preset == name) EQ_CUSTOM else s.preset,
                saveError = null,
            )
        persistPresets()
        persistEq()
    }

    fun clearSaveError() {
        if (state.value.saveError != null) state.value = state.value.copy(saveError = null)
    }

    private fun update(change: (EqUiState) -> EqUiState) {
        state.value = change(state.value)
        reapply()
        persistEq()
    }

    private fun reapply() {
        val s = state.value
        engine.apply(sessionId(), s.enabled, s.gains)
        if (state.value.supported != engine.supported) state.value = state.value.copy(supported = engine.supported)
    }

    private fun persistEq() {
        persistJob?.cancel()
        persistJob =
            scope.launch {
                delay(300)
                val s = state.value
                store.set(EQ_KEY, eqText(EqState(s.enabled, s.preset, s.gains)))
            }
    }

    private fun persistPresets() {
        val list = state.value.userPresets
        scope.launch { store.set(EQ_PRESETS_KEY, userPresetsText(list)) }
    }
}
