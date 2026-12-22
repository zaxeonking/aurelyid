package id.my.aurely.app.ui.settings

import id.my.aurely.app.push.PushRegistrar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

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
