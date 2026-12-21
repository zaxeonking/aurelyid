package com.musicverse.shared.domain.player

import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Kunci baru (fitur baru, tidak ada di legacy). Nilai teks `true` / `false`. */
const val SKIP_SILENCE_KEY: String = "mv2:skip-silence:v1"

/** Bawaan MATI; hanya teks `true` yang menyalakan. */
fun readSkipSilence(raw: String?): Boolean = raw?.trim() == "true"

fun skipSilenceText(enabled: Boolean): String = if (enabled) "true" else "false"

/**
 * Lewati bagian hening: dimuat sekali, ditulis tiap berubah, diteruskan ke mesin lewat [apply]. Pola sama dengan
 * [PlaybackSpeedController].
 */
class SkipSilenceController(
    private val store: KeyValueStore,
    private val apply: (Boolean) -> Unit,
) {
    private val mutableEnabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> get() = mutableEnabled

    suspend fun restore() {
        val value = readSkipSilence(store.get(SKIP_SILENCE_KEY))
        mutableEnabled.value = value
        apply(value)
    }

    suspend fun set(value: Boolean) {
        if (value == mutableEnabled.value) return
        mutableEnabled.value = value
        apply(value)
        store.set(SKIP_SILENCE_KEY, skipSilenceText(value))
    }
}
