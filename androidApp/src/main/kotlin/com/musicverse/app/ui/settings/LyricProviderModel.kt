package com.musicverse.app.ui.settings

import com.musicverse.shared.data.storage.KvLyricSettings
import com.musicverse.shared.domain.lyrics.LyricOrigin
import com.musicverse.shared.domain.lyrics.LyricPrefsEdit
import com.musicverse.shared.domain.lyrics.LyricPriority
import com.musicverse.shared.domain.lyrics.LyricProviderPrefs
import com.musicverse.shared.domain.lyrics.WordProviderId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Pengaturan > Pemutaran > Lirik (legacy `LyricProviderSettings`). Memakai [KvLyricSettings] milik `LyricsHost`
 * (instans yang sama), jadi `savePrefs` ikut mengumumkan perubahan dan pemuat lirik membuang sesinya. Setelah tulis,
 * nilai DIBACA ULANG dari penyimpanan: tulis gagal = tampilan kembali ke yang tersimpan.
 */
class LyricProviderModel(
    private val scope: CoroutineScope,
    private val settings: KvLyricSettings,
) {
    private val state = MutableStateFlow(LyricPrefsEdit.AppDefault)
    val prefs: StateFlow<LyricProviderPrefs> = state

    init {
        scope.launch { state.value = settings.providerPrefs() }
    }

    fun setPriority(priority: LyricPriority) = change { it.copy(priority = priority) }

    fun setWordSync(on: Boolean) = change { it.copy(wordSync = on) }

    fun move(
        index: Int,
        delta: Int,
    ) = change { LyricPrefsEdit.move(it, index, delta) }

    fun toggle(id: WordProviderId) = change { LyricPrefsEdit.toggle(it, id) }

    /** Mode "cari di semua sumber dulu": semua sumber dicari, yang persis dipilih, per kata diutamakan. */
    fun setBestMatch(on: Boolean) = change { LyricPrefsEdit.setBestMatch(it, on) }

    fun setWordFirst(on: Boolean) = change { LyricPrefsEdit.setWordFirst(it, on) }

    /** Geser sumber pada daftar prioritas semua sumber. */
    fun moveSource(
        index: Int,
        delta: Int,
    ) = change { LyricPrefsEdit.moveSource(it, index, delta) }

    fun toggleSource(origin: LyricOrigin) = change { LyricPrefsEdit.toggleSource(it, origin) }

    fun reset() = change { LyricPrefsEdit.AppDefault }

    private fun change(edit: (LyricProviderPrefs) -> LyricProviderPrefs) {
        scope.launch {
            val current = settings.providerPrefs()
            settings.savePrefs(edit(current))
            state.value = settings.providerPrefs()
        }
    }
}
