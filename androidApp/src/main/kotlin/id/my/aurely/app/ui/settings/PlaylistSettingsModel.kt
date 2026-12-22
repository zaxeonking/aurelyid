package id.my.aurely.app.ui.settings

import id.my.aurely.shared.library.PlaylistPrefs
import id.my.aurely.shared.library.PlaylistPrefsStore
import id.my.aurely.shared.library.toggleConfirmMove
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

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
