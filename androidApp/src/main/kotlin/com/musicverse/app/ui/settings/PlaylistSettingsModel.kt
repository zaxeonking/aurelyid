package com.musicverse.app.ui.settings

import com.musicverse.shared.library.PlaylistPrefs
import com.musicverse.shared.library.PlaylistPrefsStore
import com.musicverse.shared.library.toggleConfirmMove
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Pengaturan > Playlist (legacy `PlaylistSettingsPage` + `usePlaylistPrefs`). Tambah-otomatis saat dibuka sudah
 * dihapus: menambah ke Pustaka selalu lewat konfirmasi/ketukan pengguna.
 *
 * Setelah setiap tulis, nilai DIBACA ULANG dari penyimpanan, jadi saklar selalu menunjukkan yang benar-benar
 * tersimpan (tulis gagal = saklar kembali). Legacy tidak menampilkan galat untuk kasus ini **[?]**.
 */
class PlaylistSettingsModel(
    private val scope: CoroutineScope,
    private val store: PlaylistPrefsStore,
) {
    private val state = MutableStateFlow(PlaylistPrefs())
    val prefs: StateFlow<PlaylistPrefs> = state

    init {
        scope.launch { state.value = store.read() }
    }

    fun toggleConfirmMove() = change { it.toggleConfirmMove() }

    private fun change(edit: (PlaylistPrefs) -> PlaylistPrefs) {
        scope.launch {
            store.update(edit)
            state.value = store.read()
        }
    }
}
