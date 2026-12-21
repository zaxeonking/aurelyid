package com.musicverse.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.playback.PlaybackHost
import com.musicverse.shared.boost.BOOST_MAX_DB
import com.musicverse.shared.boost.boostDbFromFraction
import com.musicverse.shared.boost.boostFractionOf
import com.musicverse.shared.boost.isHighBoost

/** Teks status boost: "Mati" atau "+6 dB". */
@Composable
fun boostStatusText(db: Int): String =
    if (db <= 0) stringResource(R.string.boost_status_off) else stringResource(R.string.boost_status_on, db)

/**
 * Penggeser volume boost bertahap 1 dB (0..[BOOST_MAX_DB]): ketuk = loncat, geser = ubah langsung. Dipakai bersama oleh
 * sheet pemutar penuh dan mode ambient; [tint] = warna isi/jempol, [trackColor] = alur kosong. Aksesibilitas lewat
 * `progressBarRangeInfo` + `setProgress` (TalkBack bisa menaikkan/menurunkan).
 */
@Composable
fun BoostSlider(
    db: Int,
    onChange: (Int) -> Unit,
    tint: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    onDragging: (Boolean) -> Unit = {},
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    var widthPx by remember { mutableIntStateOf(0) }
    val shown = drag ?: boostFractionOf(db)
    val label = stringResource(R.string.boost_title)
    val state = stringResource(R.string.boost_slider_state, boostDbFromFraction(shown))
    val thumb = 18.dp

    fun at(x: Float): Float = if (widthPx > 0) (x / widthPx).coerceIn(0f, 1f) else 0f

    Box(
        modifier
            .height(44.dp)
            .onSizeChanged { widthPx = it.width }
            .semantics {
                contentDescription = label
                stateDescription = state
                progressBarRangeInfo = ProgressBarRangeInfo(boostDbFromFraction(shown).toFloat(), 0f..BOOST_MAX_DB.toFloat(), BOOST_MAX_DB - 1)
                setProgress { target ->
                    onChange(target.toInt().coerceIn(0, BOOST_MAX_DB))
                    true
                }
            }
            .pointerInput(Unit) { detectTapGestures { onChange(boostDbFromFraction(at(it.x))) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        onDragging(true)
                        drag = at(it.x)
                        onChange(boostDbFromFraction(at(it.x)))
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val f = at(change.position.x)
                        drag = f
                        onChange(boostDbFromFraction(f))
                    },
                    onDragEnd = {
                        drag = null
                        onDragging(false)
                    },
                    onDragCancel = {
                        drag = null
                        onDragging(false)
                    },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val track = 6.dp
        Box(Modifier.fillMaxWidth().height(track).clip(CircleShape).background(trackColor))
        Box(Modifier.fillMaxWidth(shown).height(track).clip(CircleShape).background(tint))
        val travelPx = (widthPx - with(LocalDensity.current) { thumb.toPx() }).coerceAtLeast(0f)
        Box(
            Modifier
                .offset { IntOffset((travelPx * shown).toInt(), 0) }
                .size(thumb)
                .clip(CircleShape)
                .background(tint),
        )
    }
}

/**
 * Blok volume boost di sheet "Pengaturan suara" pemutar penuh: judul + nilai, penggeser, dan catatan/peringatan.
 * Nilai sama dengan mode ambient (satu `host.volumeBoost`).
 */
@Composable
fun VolumeBoostSection(host: PlaybackHost) {
    val c = MvTheme.colors
    val boost by host.volumeBoost.ui.collectAsState()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            BasicText(stringResource(R.string.boost_title), style = MvTheme.type.sectionTitle.copy(color = c.ink))
            BasicText(
                boostStatusText(boost.db),
                style = MvTheme.type.caption.copy(color = if (boost.active) c.accent else c.inkMuted),
            )
        }
        BoostSlider(
            db = boost.db,
            onChange = host.volumeBoost::setDb,
            tint = if (boost.active) c.accent else c.ink,
            trackColor = c.ink.copy(alpha = 0.18f),
        )
        val note =
            when {
                !boost.supported -> stringResource(R.string.boost_unsupported)
                isHighBoost(boost.db) -> stringResource(R.string.boost_warning)
                else -> stringResource(R.string.boost_hint)
            }
        BasicText(
            note,
            style = MvTheme.type.caption.copy(color = if (!boost.supported || isHighBoost(boost.db)) c.danger else c.inkMuted),
        )
    }
}

/** Volume output = volume media HP (sama dengan tombol fisik). */
@Composable
fun VolumeOutputSection() {
    val c = MvTheme.colors
    val volume = rememberSystemVolume()
    var drag by remember { mutableStateOf<Float?>(null) }
    // Ikuti tombol volume fisik selagi sheet terbuka.
    androidx.compose.runtime.LaunchedEffect(volume) {
        while (true) {
            if (drag == null) volume.refresh()
            kotlinx.coroutines.delay(300)
        }
    }
    val shown = drag ?: (volume.index.toFloat() / volume.max)
    val title = stringResource(R.string.output_volume_title)
    fun set(f: Float) {
        volume.setFraction(f.coerceIn(0f, 1f))
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            BasicText(title, style = MvTheme.type.sectionTitle.copy(color = c.ink))
            BasicText("${(shown * 100).toInt()}%", style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .semantics {
                    contentDescription = title
                    progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                    setProgress { set(it); true }
                }
                .pointerInput(volume) { detectTapGestures { set(it.x / size.width) } }
                .pointerInput(volume) {
                    detectHorizontalDragGestures(
                        onDragEnd = { drag = null },
                        onDragCancel = { drag = null },
                    ) { change, _ ->
                        change.consume()
                        val f = (change.position.x / size.width).coerceIn(0f, 1f)
                        drag = f
                        set(f)
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(c.ink.copy(alpha = 0.18f)))
            Box(Modifier.fillMaxWidth(shown).height(8.dp).clip(CircleShape).background(c.ink))
        }
    }
}
