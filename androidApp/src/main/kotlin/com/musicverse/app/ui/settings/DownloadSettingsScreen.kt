package com.musicverse.app.ui.settings

import com.musicverse.app.designsystem.MvSettingsGroup
import androidx.compose.foundation.background
import com.musicverse.app.designsystem.mvAnimatedColor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSettingSwitchRow
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.ui.library.LibraryIcons
import com.musicverse.app.ui.player.PlayerIcons
import com.musicverse.app.ui.search.BackPill
import com.musicverse.shared.domain.download.DownloadQuality

/**
 * Layar `/settings/downloads` (legacy `DownloadSettingsPage`): kualitas unduhan (Tinggi/Sedang/Hemat), Wi-Fi saja,
 * saat dicas saja, salin ke folder Musik. Ikon Wi-Fi dan baterai berganti menurut keadaan saklar, seperti legacy.
 */
@Composable
fun DownloadSettingsScreen(
    model: DownloadSettingsModel,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings by model.settings.collectAsState()
    val c = MvTheme.colors
    val scroll = rememberScrollState()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(
                    start = contentPadding.calculateStartPadding(LayoutDirection.Ltr),
                    end = contentPadding.calculateEndPadding(LayoutDirection.Ltr),
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 32.dp,
                ),
        verticalArrangement = Arrangement.spacedBy(8.dp), // legacy mb-2 / space-y-2
    ) {
        SettingsHeader(stringResource(R.string.nav_settings), onUp, stringResource(R.string.settings_section_downloads), titleGap = 8.dp, scroll = scroll)
        QualityCard(selected = settings.quality, onSelect = model::setQuality)
        MvSettingsGroup() {
            MvSettingSwitchRow(
                checked = settings.wifiOnly,
                onCheckedChange = model::setWifiOnly,
                icon = if (settings.wifiOnly) SettingsIcons.Wifi else LibraryIcons.WifiOff,
                label = stringResource(R.string.settings_dl_wifi),
                hint = stringResource(R.string.settings_dl_wifi_hint),
            )
            MvSettingSwitchRow(
                checked = settings.chargingOnly,
                onCheckedChange = model::setChargingOnly,
                icon = if (settings.chargingOnly) SettingsIcons.BatteryCharging else LibraryIcons.Battery,
                label = stringResource(R.string.settings_dl_charging),
                hint = stringResource(R.string.settings_dl_charging_hint),
            )
            MvSettingSwitchRow(
                checked = settings.exportMusic,
                onCheckedChange = model::setExportMusic,
                icon = MvIcons.Music,
                label = stringResource(R.string.settings_dl_export),
                hint = stringResource(R.string.settings_dl_export_hint),
            )
        }
        BasicText(
            stringResource(R.string.settings_dl_footer),
            style = MvTheme.type.caption.copy(color = c.inkMuted),
            modifier = Modifier.padding(top = 8.dp), // legacy mt-4 (16) = 8 + spacedBy 8
        )
    }
}

@Composable
private fun QualityCard(
    selected: DownloadQuality,
    onSelect: (DownloadQuality) -> Unit,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.surface // legacy rounded-lg
    Column(
        modifier = Modifier.fillMaxWidth().clip(shape).mvSurface(MvSurfaceRole.Card, shape).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            MvIcon(PlayerIcons.Gauge, contentDescription = null, tint = c.accent, size = MvTheme.dims.icon)
            Column(Modifier.weight(1f)) {
                BasicText(stringResource(R.string.settings_dl_quality), style = MvTheme.type.body.copy(color = c.ink))
                BasicText(
                    stringResource(R.string.settings_dl_quality_hint),
                    style = MvTheme.type.caption.copy(color = c.inkMuted),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DownloadQuality.entries.forEach { option ->
                val active = option == selected
                val itemShape = MvTheme.shapes.surface
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = MvTheme.dims.touch)
                            .clip(itemShape)
                            .background(mvAnimatedColor(if (active) c.accent else c.veil(0.10f)).value, itemShape)
                            .selectable(selected = active, role = Role.RadioButton, onClick = { onSelect(option) })
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    BasicText(
                        stringResource(option.labelRes()),
                        style = MvTheme.type.button.copy(color = mvAnimatedColor(if (active) c.onAccent else c.ink).value, textAlign = TextAlign.Center),
                    )
                    BasicText(
                        stringResource(option.hintRes()),
                        style = MvTheme.type.caption.copy(fontSize = 11.sp, color = mvAnimatedColor(if (active) c.onAccent.copy(alpha = 0.7f) else c.inkMuted).value, textAlign = TextAlign.Center), // legacy text-[11px]
                    )
                }
            }
        }
    }
}

private fun DownloadQuality.labelRes(): Int =
    when (this) {
        DownloadQuality.High -> R.string.settings_dl_quality_high
        DownloadQuality.Normal -> R.string.settings_dl_quality_normal
        DownloadQuality.Low -> R.string.settings_dl_quality_low
    }

private fun DownloadQuality.hintRes(): Int =
    when (this) {
        DownloadQuality.High -> R.string.settings_dl_quality_high_hint
        DownloadQuality.Normal -> R.string.settings_dl_quality_normal_hint
        DownloadQuality.Low -> R.string.settings_dl_quality_low_hint
    }
