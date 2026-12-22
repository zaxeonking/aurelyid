package id.my.aurely.app.ui.downloads

import id.my.aurely.shared.domain.download.LocalMediaState
import id.my.aurely.shared.domain.download.LocalScanStatus
import id.my.aurely.shared.domain.download.local.LocalMusicLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class LocalFolderModel(
    private val scope: CoroutineScope,
    private val library: LocalMusicLibrary,
    private val openSettings: () -> Boolean,
) {
    val state: StateFlow<LocalMediaState> get() = library.state

    private val deniedAfterAsk = MutableStateFlow(false)

    val deniedAfterAskState: StateFlow<Boolean> get() = deniedAfterAsk

    fun onScreenOpened() {
        scope.launch { library.onScreenOpened() }
    }

    fun onAppResumed() {
        scope.launch {
            library.onAppResumed()
            if (library.state.value.status != LocalScanStatus.Denied) deniedAfterAsk.value = false
        }
    }

    fun rescan() = requestScan()

    fun requestAccess() = requestScan()

    private fun requestScan() {
        scope.launch {
            library.refresh(ask = true)
            deniedAfterAsk.value = library.state.value.status == LocalScanStatus.Denied
        }
    }

    fun openAppSettings(): Boolean = openSettings()

    suspend fun coverOf(id: String): String? = library.coverOf(id)
}
