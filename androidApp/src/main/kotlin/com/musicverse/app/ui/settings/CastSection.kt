package com.musicverse.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.cast.CastSettingsModel
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvTheme

/**
 * Bagian "Putar di perangkat lain" di layar Pemutaran: cari pemutar DLNA/UPnP di Wi-Fi yang sama, pilih satu untuk
 * memindahkan pemutaran, atau kembali ke ponsel.
 */
@Composable
fun CastSection(
    model: CastSettingsModel,
    modifier: Modifier = Modifier,
) {
    val ui by model.ui.collectAsState()
    val c = MvTheme.colors
    val active = ui.cast.device
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(
            stringResource(R.string.cast_title),
            style = MvTheme.type.sectionTitle.copy(color = c.ink),
            modifier = Modifier.padding(top = 12.dp).semantics { heading() },
        )
        BasicText(stringResource(R.string.cast_hint), style = MvTheme.type.caption.copy(color = c.inkMuted))

        ui.cast.fellBackFrom?.let {
            BasicText(stringResource(R.string.cast_fell_back, it), style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
        if (active != null) {
            BasicText(
                stringResource(R.string.cast_playing_on, active.name),
                style = MvTheme.type.bodyMedium.copy(color = c.ink),
            )
            if (!ui.cast.trackOnDevice) {
                BasicText(stringResource(R.string.cast_track_local), style = MvTheme.type.caption.copy(color = c.inkMuted))
            }
            MvButton(
                text = stringResource(R.string.cast_disconnect),
                onClick = model::disconnect,
                variant = MvButtonVariant.Secondary,
            )
        }

        MvButton(
            text = stringResource(if (ui.scanning) R.string.cast_scanning else R.string.cast_search),
            onClick = model::search,
            enabled = !ui.scanning,
            loading = ui.scanning,
            variant = if (active == null) MvButtonVariant.Primary else MvButtonVariant.Secondary,
        )
        if (ui.scannedOnce && ui.devices.isEmpty() && !ui.scanning) {
            BasicText(stringResource(R.string.cast_none), style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
        for (device in ui.devices) {
            if (device.id == active?.id) continue
            MvButton(
                text = device.name,
                onClick = { model.select(device) },
                variant = MvButtonVariant.Secondary,
            )
        }
    }
}
