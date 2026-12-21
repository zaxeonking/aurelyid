package com.musicverse.app.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvChip
import com.musicverse.app.designsystem.MvReveal
import com.musicverse.app.designsystem.MvSettingSwitchRow
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvAnimatedFloat
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.ui.home.HomeIcons
import com.musicverse.shared.equalizer.EQ_BUILT_IN
import com.musicverse.shared.equalizer.EQ_FREQS_HZ
import com.musicverse.shared.equalizer.EQ_MAX_NAME
import com.musicverse.shared.equalizer.EQ_RANGE_DB
import kotlin.math.abs
import kotlin.math.roundToInt

/** Warna tetap tiap node (urutan = 10 pita dari 32 Hz ke 16 kHz). */
private val NodeColors =
    listOf(
        Color(0xFFF472B6), Color(0xFFFB923C), Color(0xFFFACC15), Color(0xFF86EFAC), Color(0xFF5EEAD4),
        Color(0xFF60A5FA), Color(0xFF818CF8), Color(0xFFA78BFA), Color(0xFFE879F9), Color(0xFFF87171),
    )

private const val BANDS = 10
private const val DEFAULT_SELECTED = 5 // 1 kHz

/** Lebar lonceng tiap node, dalam oktaf. 10 pita berjarak sekitar satu oktaf, jadi 1 satuan pita = 1 oktaf. */
private const val BELL_OCTAVES = 0.6

private val NODE_INSET = 18.dp
private val NODE_HIT = 34.dp

private fun bell(octaves: Double): Double {
    val r = octaves / BELL_OCTAVES
    return 1.0 / (1.0 + r * r)
}

/** Tampilan saja: jumlah lonceng semua node di posisi [pos] (satuan pita, 0..9). Bukan respons audio perangkat. */
private fun response(
    pos: Double,
    gains: List<Double>,
): Double = gains.indices.sumOf { gains[it] * bell(pos - it) }

private fun bandLabel(hz: Int): String = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz"

private fun signedDb(v: Double): String = (if (v > 0) "+" else "") + (if (v == kotlin.math.floor(v)) v.toInt().toString() else v.toString())

/**
 * Layar `/settings/equalizer-graph`: editor grafik untuk 10 pita yang sama dengan [EqualizerScreen]. Satu model, jadi
 * perubahan di sini langsung terlihat di layar pita (dan sebaliknya). Tiap node digeser naik-turun; nilainya dijepit
 * dan dibulatkan 0,5 dB oleh [EqualizerModel.setGain]. Kurva putih = jumlah lonceng tiap node (gambaran saja).
 */
@Composable
fun EqualizerGraphScreen(
    model: EqualizerModel,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui by model.ui.collectAsState()
    val c = MvTheme.colors
    var name by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(DEFAULT_SELECTED) }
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
        SettingsHeader(stringResource(R.string.settings_section_equalizer), onUp, stringResource(R.string.settings_section_equalizer_graph), scroll = scroll)
        MvSettingSwitchRow(
            checked = ui.enabled,
            onCheckedChange = model::setEnabled,
            icon = HomeIcons.AudioLines,
            label = stringResource(R.string.settings_eq_enable),
            hint = stringResource(R.string.settings_eq_enable_hint),
        )
        MvReveal(visible = !ui.supported) {
            BasicText(stringResource(R.string.settings_eq_unsupported), style = MvTheme.type.caption.copy(color = c.danger))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MvChip(stringResource(R.string.settings_eq_tab_graph), true, {}, height = 36.dp)
            MvChip(stringResource(R.string.settings_eq_tab_bands), false, onUp, height = 36.dp)
        }

        Box {
            Column(
                Modifier.alpha(mvAnimatedFloat(if (ui.enabled) 1f else 0.5f).value).semantics { if (!ui.enabled) disabled() },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    BasicText(stringResource(R.string.settings_eq_preset_group), style = MvTheme.type.caption.copy(color = c.inkMuted))
                    MvButton(
                        text = stringResource(R.string.settings_eq_reset),
                        onClick = { model.applyPreset("Flat") },
                        variant = MvButtonVariant.Secondary,
                        minHeight = 36.dp,
                    )
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (ui.isCustom) MvChip(stringResource(R.string.settings_eq_custom), true, {}, height = 36.dp)
                    EQ_BUILT_IN.forEach { MvChip(it.name, ui.preset == it.name, { model.applyPreset(it.name) }, height = 36.dp) }
                    ui.userPresets.forEach { MvChip(it.name, ui.preset == it.name, { model.applyPreset(it.name) }, height = 36.dp) }
                }

                Column(
                    Modifier.fillMaxWidth().mvSurface(MvSurfaceRole.Card, MvTheme.shapes.surface).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val node = selected.coerceIn(0, BANDS - 1)
                    val gain = ui.gains.getOrElse(node) { 0.0 }
                    val readout = "${bandLabel(EQ_FREQS_HZ[node])} ${signedDb(gain)} dB"
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        BasicText(stringResource(R.string.settings_eq_response), style = MvTheme.type.caption.copy(color = c.inkMuted))
                        BasicText(readout, style = MvTheme.type.tabular.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NodeColors[node]))
                    }
                    EqGraph(
                        gains = ui.gains,
                        selected = node,
                        description = stringResource(R.string.settings_eq_graph_desc, readout),
                        onSelect = { selected = it },
                        onGain = model::setGain,
                    )
                    BasicText(stringResource(R.string.settings_eq_graph_hint), style = MvTheme.type.caption.copy(color = c.inkMuted))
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
            }
            if (!ui.enabled) {
                // Sama seperti layar pita: blokir sentuhan tanpa mengonsumsi event, supaya halaman tetap bisa digulir.
                Box(
                    Modifier.matchParentSize().pointerInput(Unit) {
                        awaitPointerEventScope { while (true) awaitPointerEvent() }
                    },
                )
            }
        }
        BasicText(stringResource(R.string.settings_eq_footer), style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun EqGraph(
    gains: List<Double>,
    selected: Int,
    description: String,
    onSelect: (Int) -> Unit,
    onGain: (Int, Double) -> Unit,
) {
    val c = MvTheme.colors
    val latestGains by rememberUpdatedState(gains)
    val latestSelect by rememberUpdatedState(onSelect)
    val latestGain by rememberUpdatedState(onGain)
    val latestSelected by rememberUpdatedState(selected)
    val span = (2 * EQ_RANGE_DB).toDouble()
    val labels = listOf("+12", "+6", "0", "-6", "-12")
    Row(Modifier.fillMaxWidth().height(260.dp)) {
        Column(Modifier.width(32.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            labels.forEach { BasicText(it, style = MvTheme.type.caption.copy(color = c.inkMuted, fontSize = 11.sp)) }
        }
        Canvas(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(c.bg)
                .semantics {
                    contentDescription = description
                    progressBarRangeInfo = ProgressBarRangeInfo(((gains.getOrElse(selected) { 0.0 } + EQ_RANGE_DB) / span).toFloat().coerceIn(0f, 1f), 0f..1f)
                    setProgress { target ->
                        latestGain(latestSelected, target.coerceIn(0f, 1f) * span - EQ_RANGE_DB)
                        true
                    }
                }.pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val inset = NODE_INSET.toPx()
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val step = ((size.width.toFloat() - 2 * inset) / (BANDS - 1)).coerceAtLeast(1f)
                        val idx = ((down.position.x - inset) / step).roundToInt().coerceIn(0, BANDS - 1)
                        // Sentuhan jauh dari node dilepas ke halaman supaya tetap bisa digulir.
                        if (abs(down.position.x - (inset + idx * step)) > NODE_HIT.toPx()) return@awaitEachGesture
                        down.consume()
                        latestSelect(idx)
                        val startGain = latestGains.getOrElse(idx) { 0.0 }
                        val startY = down.position.y
                        // Relatif terhadap titik sentuh awal: node tidak melompat ke jari.
                        drag(down.id) { change ->
                            latestGain(idx, startGain - (change.position.y - startY) / h * span)
                            change.consume()
                        }
                    }
                },
        ) {
            val w = size.width
            val h = size.height
            val inset = NODE_INSET.toPx()
            val step = (w - 2 * inset) / (BANDS - 1)

            fun xAt(pos: Float) = inset + pos * step

            fun yAt(db: Double) = h * (1f - ((db.coerceIn(-EQ_RANGE_DB.toDouble(), EQ_RANGE_DB.toDouble()) + EQ_RANGE_DB) / span).toFloat())
            val zeroY = yAt(0.0)
            val grid = c.inkMuted.copy(alpha = 0.18f)
            val hair = 1.dp.toPx()
            for (k in 0..4) drawLine(grid, Offset(0f, h * k / 4f), Offset(w, h * k / 4f), hair)
            for (i in 0 until BANDS) drawLine(grid, Offset(xAt(i.toFloat()), 0f), Offset(xAt(i.toFloat()), h), hair)

            val samples = 120
            for (i in 0 until BANDS) {
                val path = Path()
                path.moveTo(xAt(0f), zeroY)
                for (s in 0..samples) {
                    val pos = s * (BANDS - 1) / samples.toFloat()
                    path.lineTo(xAt(pos), yAt(gains[i] * bell((pos - i).toDouble())))
                }
                path.lineTo(xAt(BANDS - 1f), zeroY)
                path.close()
                drawPath(path, NodeColors[i].copy(alpha = 0.10f))
                drawPath(path, NodeColors[i].copy(alpha = 0.45f), style = Stroke(hair))
            }

            val curve = Path()
            for (s in 0..samples) {
                val pos = s * (BANDS - 1) / samples.toFloat()
                val y = yAt(response(pos.toDouble(), gains))
                if (s == 0) curve.moveTo(xAt(pos), y) else curve.lineTo(xAt(pos), y)
            }
            drawPath(curve, c.ink, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            for (i in 0 until BANDS) {
                val center = Offset(xAt(i.toFloat()), yAt(gains[i]))
                if (i == selected) drawCircle(NodeColors[i].copy(alpha = 0.28f), 20.dp.toPx(), center)
                drawCircle(c.bg, 11.dp.toPx(), center)
                drawCircle(NodeColors[i], 8.dp.toPx(), center)
            }
        }
    }
}
