package id.my.aurely.app.ui.settings

import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.player.service.NOTIFICATION_EXTRAS_KEY
import id.my.aurely.shared.domain.player.service.NotificationExtra
import id.my.aurely.shared.domain.player.service.extrasText
import id.my.aurely.shared.domain.player.service.readExtras
import id.my.aurely.shared.domain.player.service.toggledExtras
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class NotificationExtrasModel(
    private val scope: CoroutineScope,
    private val store: KeyValueStore,
) {
    private val state = MutableStateFlow<List<NotificationExtra>>(emptyList())
    val extras: StateFlow<List<NotificationExtra>> = state

    init {
        scope.launch { state.value = readExtras(store.get(NOTIFICATION_EXTRAS_KEY)) }
    }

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
