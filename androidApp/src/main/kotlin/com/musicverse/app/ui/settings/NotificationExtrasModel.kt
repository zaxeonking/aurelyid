package com.musicverse.app.ui.settings

import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.player.service.NOTIFICATION_EXTRAS_KEY
import com.musicverse.shared.domain.player.service.NotificationExtra
import com.musicverse.shared.domain.player.service.extrasText
import com.musicverse.shared.domain.player.service.readExtras
import com.musicverse.shared.domain.player.service.toggledExtras
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Pengaturan > Pemutaran > Tombol notifikasi: tombol tambahan (Ulang, Suka) di notifikasi pemutar dan layar kunci,
 * maksimal [com.musicverse.shared.domain.player.service.MAX_NOTIFICATION_EXTRAS]. Dipakai layar pengaturan DAN
 * `PlaybackService` (satu instans di `MusicVerseApp`), jadi perubahan langsung terlihat di notifikasi yang sedang tampil.
 * Setelah setiap tulis nilai DIBACA ULANG dari penyimpanan: tulis gagal = saklar kembali.
 */
class NotificationExtrasModel(
    private val scope: CoroutineScope,
    private val store: KeyValueStore,
) {
    private val state = MutableStateFlow<List<NotificationExtra>>(emptyList())
    val extras: StateFlow<List<NotificationExtra>> = state

    init {
        scope.launch { state.value = readExtras(store.get(NOTIFICATION_EXTRAS_KEY)) }
    }

    /** False = ditolak karena batas penuh (pemanggil menampilkan petunjuk); true = diterapkan / tidak ada perubahan. */
    fun setExtra(
        extra: NotificationExtra,
        enabled: Boolean,
    ): Boolean {
        val next = toggledExtras(state.value, extra, enabled) ?: return false
        scope.launch {
            store.set(NOTIFICATION_EXTRAS_KEY, extrasText(next))
            state.value = readExtras(store.get(NOTIFICATION_EXTRAS_KEY))
        }
        return true
    }
}
