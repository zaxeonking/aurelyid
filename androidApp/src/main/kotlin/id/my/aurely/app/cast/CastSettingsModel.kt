package id.my.aurely.app.cast

import id.my.aurely.shared.cast.CastState
import id.my.aurely.shared.cast.RendererDevice
import id.my.aurely.shared.cast.SavedRendererStore
import id.my.aurely.shared.cast.SwitchablePlaybackEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class CastUi(
    val scanning: Boolean = false,
    val scannedOnce: Boolean = false,
    val devices: List<RendererDevice> = emptyList(),
    val cast: CastState = CastState(),
)

class CastSettingsModel(
    private val scope: CoroutineScope,
    private val engine: SwitchablePlaybackEngine,
    private val saved: SavedRendererStore,
    private val scan: suspend () -> List<RendererDevice>,
) {
    private val state = MutableStateFlow(CastUi())
    val ui: StateFlow<CastUi> = state
    private var scanJob: Job? = null

    init {
        scope.launch { engine.castState.collect { cast -> state.value = state.value.copy(cast = cast) } }
        scope.launch {
            val device = saved.load() ?: return@launch
            if (engine.castState.value.device == null && !choiceMade) {
                engine.selectRenderer(device)
                state.value = state.value.copy(devices = (listOf(device) + state.value.devices).distinctBy { it.id })
            }
        }
    }

    private var choiceMade = false

    fun search() {
        if (scanJob?.isActive == true) return
        scanJob =
            scope.launch {
                state.value = state.value.copy(scanning = true)
                val found = scan()
                val active = engine.castState.value.device
                val merged = if (active != null && found.none { it.id == active.id }) listOf(active) + found else found
                state.value = state.value.copy(scanning = false, scannedOnce = true, devices = merged)
            }
    }

    fun select(device: RendererDevice) {
        choiceMade = true
        engine.selectRenderer(device)
        scope.launch { saved.save(device) }
    }

    fun disconnect() {
        choiceMade = true
        engine.selectRenderer(null)
        scope.launch { saved.save(null) }
    }
}
