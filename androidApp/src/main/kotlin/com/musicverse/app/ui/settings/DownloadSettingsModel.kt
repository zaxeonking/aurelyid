package com.musicverse.app.ui.settings

import com.musicverse.shared.domain.download.DownloadQuality
import com.musicverse.shared.domain.download.DownloadSettings
import com.musicverse.shared.domain.download.run.DownloadQueueController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Pengaturan > Unduhan (legacy `DownloadSettingsPage`). Satu-satunya sumber nilai = state `DownloadQueueController`;
 * perubahan lewat `updateSettings`, yang langsung berlaku pada antrean, disimpan, dan (bila "Salin ke folder Musik"
 * baru dinyalakan) menyalin unduhan yang sudah ada.
 *
 * Belum ada di sini: "Rapikan unduhan lama" (belum dipindahkan) dan "Cadangan server" (resolver unduhan KMP tidak
 * memakai sumber pihak ketiga, jadi saklarnya tidak berfungsi).
 */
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
