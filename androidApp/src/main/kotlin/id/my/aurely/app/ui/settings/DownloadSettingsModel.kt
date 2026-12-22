package id.my.aurely.app.ui.settings

import id.my.aurely.shared.domain.download.DownloadQuality
import id.my.aurely.shared.domain.download.DownloadSettings
import id.my.aurely.shared.domain.download.run.DownloadQueueController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class DownloadSettingsModel(
    scope: CoroutineScope,
    private val controller: DownloadQueueController,
) {
    val settings: StateFlow<DownloadSettings> =
        controller.state
            .map { it.settings }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, controller.state.value.settings)

    fun setWifiOnly(enabled: Boolean) = change { it.copy(wifiOnly = enabled) }

    fun setChargingOnly(enabled: Boolean) = change { it.copy(chargingOnly = enabled) }

    fun setExportMusic(enabled: Boolean) = change { it.copy(exportMusic = enabled) }

    fun setQuality(quality: DownloadQuality) = change { it.copy(quality = quality) }

    private fun change(edit: (DownloadSettings) -> DownloadSettings) {
        controller.updateSettings(edit(controller.state.value.settings))
    }
}
