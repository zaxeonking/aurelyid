package com.musicverse.app.ui.settings

import com.musicverse.app.push.PushRegistrar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Saklar notifikasi dorongan (FCM) di Pengaturan. Mati = token dihapus dan semua langganan topik dilepas; hidup = didaftarkan lagi. */
class PushSettingsModel(
    private val registrar: PushRegistrar,
) {
    private val state = MutableStateFlow(registrar.enabled)
    val enabled: StateFlow<Boolean> = state

    fun setEnabled(on: Boolean) {
        registrar.setPushEnabled(on)
        state.value = registrar.enabled
    }
}
