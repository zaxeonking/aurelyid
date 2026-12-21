package com.musicverse.app.ui.settings

import com.musicverse.app.designsystem.MvReveal
import com.musicverse.app.designsystem.mvAnimatedFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvChip
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSettingSwitchRow
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.ui.home.HomeIcons
import com.musicverse.app.ui.search.BackPill
import com.musicverse.shared.equalizer.EQ_BUILT_IN
import com.musicverse.shared.equalizer.EQ_FREQS_HZ
import com.musicverse.shared.equalizer.EQ_MAX_NAME
import com.musicverse.shared.equalizer.EQ_RANGE_DB


/** `label()` legacy: `1 kHz`, `32 Hz`. */
private fun hzLabel(hz: Int): String = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz"

/** 3.0 -> "3", 2.5 -> "2.5" (JS `String(number)`), tanpa bergantung pada locale. */
private fun dbText(v: Double): String = if (v == kotlin.math.floor(v)) v.toInt().toString() else v.toString()

/**
 * Layar `/settings/equalizer` (legacy `EqualizerPage`): saklar, chip preset (bawaan, pengguna, "Custom"), kartu simpan
 * (hanya saat "Custom"), hapus preset pengguna yang terpilih, dan 10 slider 0,5 dB. EQ mati = isi redup dan tak bisa disentuh.
 */
@Composable
fun EqualizerScreen(
    model: EqualizerModel,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
    /** Membuka editor grafik (rute sendiri). null = tombol tidak ditampilkan. */
    onOpenGraph: (() -> Unit)? = null,
) {
    val ui by model.ui.collectAsState()
    val c = MvTheme.colors
    var name by remember { mutableStateOf("") }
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
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsHeader(stringResource(R.string.nav_settings), onUp, stringResource(R.string.settings_section_equalizer), scroll = scroll)
        MvSettingSwitchRow(
            checked = ui.enabled,
            onCheckedChange = model::setEnabled,
            icon = HomeIcons.AudioLines,
            label = stringResource(R.string.settings_eq_enable),
            hint = stringResource(R.string.settings_eq_enable_hint),
        )
        if (onOpenGraph != null) {
            MvButton(text = stringResource(R.string.settings_eq_graph_open), onClick = onOpenGraph, variant = MvButtonVariant.Secondary)
        }
        MvReveal(visible = !ui.supported) {
            BasicText(stringResource(R.string.settings_eq_unsupported), style = MvTheme.type.caption.copy(color = c.danger))
        }

        Box {
            Column(
                Modifier.padding(top = 4.dp).alpha(mvAnimatedFloat(if (ui.enabled) 1f else 0.5f).value).semantics { if (!ui.enabled) disabled() }, // legacy mt-4 (16) = 12 + 4
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val groupDesc = stringResource(R.string.settings_eq_preset_group)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 4.dp).semantics { contentDescription = groupDesc }, // legacy pb-1
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EQ_BUILT_IN.forEach { MvChip(it.name, ui.preset == it.name, { model.applyPreset(it.name) }, height = 36.dp) }
                    ui.userPresets.forEach { MvChip(it.name, ui.preset == it.name, { model.applyPreset(it.name) }, height = 36.dp) }
                    if (ui.isCustom) {
                        Box(
                            Modifier.height(36.dp).clip(CircleShape).background(c.raised).padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(stringResource(R.string.settings_eq_custom), style = MvTheme.type.body.copy(color = c.inkMuted))
                        }
                    }
                }

                MvReveal(visible = ui.isCustom) {
                    SaveCard(ui, name, onName = { name = it.take(EQ_MAX_NAME); model.clearSaveError() }) {
                        model.saveCurrentAs(name)
                        if (model.ui.value.saveError == null) name = ""
                    }
                }

                MvReveal(visible = ui.userPresetSelected) {
                    DeletePresetButton(stringResource(R.string.settings_eq_delete, ui.preset)) { model.deletePreset(ui.preset) }
                }

                Column(
                    Modifier.padding(top = 4.dp).fillMaxWidth().mvSurface(MvSurfaceRole.Card, MvTheme.shapes.surface).padding(horizontal = 16.dp, vertical = 12.dp), // legacy mt-4 + rounded-lg
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    EQ_FREQS_HZ.forEachIndexed { i, hz ->
                        GainRow(
                            label = hzLabel(hz),
                            description = stringResource(R.string.settings_eq_gain, hzLabel(hz)),
                            gain = ui.gains[i],
                            onChange = { model.setGain(i, it) },
                        )
                    }
                }
            }
            if (!ui.enabled) {
                // Pemblokir slider/chip saat EQ mati. JANGAN consume event: consume (apa pun pass-nya) membuat
                // verticalScroll induk menganggap gestur sudah dipakai, sehingga halaman tak bisa digulir.
                // Cukup ada node pointerInput di atas anak-anaknya: Compose tidak meneruskan hit-test ke sibling
                // di bawahnya (slider/chip tak tersentuh), sedangkan induk (scroll) tetap menerima gestur.
                Box(
                    Modifier.matchParentSize().pointerInput(Unit) {
                        awaitPointerEventScope { while (true) awaitPointerEvent() }
                    },
                )
            }
        }
        BasicText(stringResource(R.string.settings_eq_footer), style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.padding(top = 4.dp)) // legacy mt-4
    }
}

@Composable
internal fun SaveCard(
    ui: EqUiState,
    name: String,
    onName: (String) -> Unit,
    onSave: () -> Unit,
) {
    val c = MvTheme.colors
    Column(
        Modifier.fillMaxWidth().mvSurface(MvSurfaceRole.Card, MvTheme.shapes.surface).padding(12.dp), // legacy rounded-lg p-3
        verticalArrangement = Arrangement.spacedBy(6.dp), // legacy mt-1.5
    ) {
        BasicText(stringResource(R.string.settings_eq_save_label), style = MvTheme.type.caption.copy(color = c.inkMuted))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = name,
                onValueChange = onName,
                singleLine = true,
                textStyle = MvTheme.type.body.copy(color = c.ink),
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier.weight(1f).height(40.dp).mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.thumb).padding(horizontal = 12.dp), // legacy rounded-md
                decorationBox = { inner ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                        if (name.isEmpty()) BasicText(stringResource(R.string.settings_eq_name_hint), style = MvTheme.type.body.copy(color = c.inkMuted))
                        inner()
                    }
                },
            )
            MvButton(text = stringResource(R.string.settings_eq_save), onClick = onSave, variant = MvButtonVariant.Secondary, minHeight = 40.dp)
        }
        ui.saveError?.let {
            BasicText(
                when (it) {
                    EqSaveError.Empty -> stringResource(R.string.settings_eq_error_empty)
                    EqSaveError.BuiltIn -> stringResource(R.string.settings_eq_error_builtin)
                    EqSaveError.Full -> stringResource(R.string.settings_eq_error_full, ui.maxPresets)
                },
                style = MvTheme.type.caption.copy(color = c.danger),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
    }
}

/** Satu baris: label frekuensi, slider −12..+12 dB langkah 0,5 (hijau tetap), nilai. */
@Composable
private fun GainRow(
    label: String,
    description: String,
    gain: Double,
    onChange: (Double) -> Unit,
) {
    val c = MvTheme.colors
    val latest by rememberUpdatedState(onChange)
    val span = 2.0 * EQ_RANGE_DB
    val fraction = ((gain + EQ_RANGE_DB) / span).coerceIn(0.0, 1.0).toFloat()
    val valueText = (if (gain > 0) "+" else "") + dbText(gain)
    val valueLabel = stringResource(R.string.settings_eq_db, valueText)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(label, style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.width(56.dp))
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .height(40.dp)
                .semantics {
                    contentDescription = description
                    role = Role.Button
                    stateDescription = valueLabel
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    setProgress { target ->
                        latest(target.coerceIn(0f, 1f) * span - EQ_RANGE_DB)
                        true
                    }
                }.pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        fun at(x: Float) = (x / w).coerceIn(0f, 1f) * span - EQ_RANGE_DB
                        latest(at(down.position.x))
                        drag(down.id) { change ->
                            latest(at(change.position.x))
                            change.consume()
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val thumb = 16.dp // [I] bawaan Chromium untuk input range (legacy tanpa gaya khusus); cek di HP
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(c.raised))
            Box(Modifier.width(maxWidth * fraction).height(4.dp).clip(CircleShape).background(c.accent))
            Box(
                Modifier
                    .offset { IntOffset(((maxWidth - thumb).toPx() * fraction).toInt(), 0) }
                    .size(thumb)
                    .background(c.accent, CircleShape),
            )
        }
        BasicText(
            valueLabel,
            style = MvTheme.type.tabular.copy(fontSize = 12.sp, lineHeight = 16.sp, color = c.ink, textAlign = TextAlign.End), // legacy text-xs tabular-nums
            modifier = Modifier.width(48.dp), // legacy w-12
        )
    }
}

/** Legacy: `rounded-md px-2 py-1.5 text-xs font-semibold text-danger` + ikon sampah 14 dp (bukan tombol pil). */
@Composable
internal fun DeletePresetButton(
    text: String,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    Row(
        modifier =
            Modifier
                .mvPressScale(source)
                .clip(MvTheme.shapes.thumb)
                .mvClickable(source, true, onClick)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIcon(MvIcons.Trash, contentDescription = null, tint = c.danger, size = 14.dp)
        BasicText(text, style = MvTheme.type.caption.copy(fontWeight = FontWeight.SemiBold, color = c.danger))
    }
}
