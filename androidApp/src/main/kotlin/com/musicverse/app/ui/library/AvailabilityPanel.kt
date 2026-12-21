package com.musicverse.app.ui.library

import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.mvSwap
import com.musicverse.app.designsystem.MvReveal
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.library.AvailabilitySummary

/**
 * `AvailabilityPanel` (PAR-LIB-07; teks dan urutan keadaan dari `AvailabilityPanel.tsx` legacy): offline, memeriksa
 * (n/total + bilah), semua ditemukan, atau ringkasan masalah dengan daftar "Lihat" dan tombol Cari manual per lagu.
 * Legacy memakainya di `PlaylistView` (playlist Spotify dari Cari), BUKAN di "Playlist saya"; dipasang di
 * `trackResultsItems` (layar Cari).
 */
@Composable
fun AvailabilityPanel(
    summary: AvailabilitySummary,
    offline: Boolean,
    missing: List<Track>,
    onRerun: () -> Unit,
    onManual: (Track) -> Unit,
    modifier: Modifier = Modifier,
    /** Bentuk ringkas (detail playlist remote): sudut 8 dp, bantalan kecil, tanpa teks petunjuk. */
    compact: Boolean = false,
) {
    if (summary.total == 0) return
    val c = MvTheme.colors
    var open by remember { mutableStateOf(false) }
    // Bentuk kartu (bukan pil): panel berisi teks multi-baris + tombol, sudut pil memotong teks.
    val shape = if (compact) MvTheme.shapes.surface else MvTheme.shapes.card
    val px = if (compact) 14.dp else 20.dp
    val py = if (compact) 12.dp else 16.dp
    val box = modifier.fillMaxWidth().clip(shape).mvSurface(MvSurfaceRole.Card, shape)
    // Keadaan panel berganti (memeriksa -> selesai -> masalah) dengan memudar + naik tipis, tinggi kartu ikut berubah mulus.
    val kind =
        when {
            offline -> 0
            !summary.finished -> 1
            summary.unavailable == 0 && summary.unknown == 0 -> 2
            else -> 3
        }
    val swap = mvSwap()
    AnimatedContent(targetState = kind, transitionSpec = { swap }, label = "availability") { shownKind ->
    when (shownKind) {
        0 ->
            BasicText(
                stringResource(R.string.avail_offline),
                style = MvTheme.type.body.copy(color = c.inkMuted),
                modifier = box.padding(horizontal = px, vertical = py),
            )
        1 ->
            Column(box.padding(horizontal = px, vertical = py), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BasicText(stringResource(R.string.avail_progress, summary.done, summary.total), style = MvTheme.type.bodyMedium.copy(color = c.ink))
                // Isi bilah mengalir ke nilai baru tiap satu lagu selesai diperiksa (tidak melompat).
                val motion = MvTheme.motion
                val filled by animateFloatAsState(
                    targetValue = (summary.done.toFloat() / summary.total).coerceIn(0f, 1f),
                    animationSpec = tween(motion.ms(320), easing = motion.standard),
                    label = "availability-progress",
                )
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(c.veil(0.10f))) {
                    Box(
                        Modifier
                            .fillMaxWidth(filled)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(c.accent),
                    )
                }
                if (!compact) BasicText(stringResource(R.string.avail_progress_hint), style = MvTheme.type.caption.copy(color = c.inkMuted))
            }
        2 ->
            Row(
                box.padding(start = px, end = 12.dp, top = if (compact) 8.dp else 12.dp, bottom = if (compact) 8.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    stringResource(R.string.avail_all_ok, summary.total),
                    style = MvTheme.type.body.copy(color = c.inkMuted),
                    modifier = Modifier.weight(1f),
                )
                PanelButton(stringResource(R.string.avail_rerun), onRerun)
            }
        else ->
            Column(box) {
                Column(Modifier.padding(horizontal = px, vertical = py), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (summary.unavailable > 0) {
                        BasicText(
                            stringResource(R.string.avail_unavailable_count, summary.unavailable),
                            style = MvTheme.type.bodyMedium.copy(color = c.ink),
                        )
                    }
                    if (summary.unknown > 0) {
                        BasicText(
                            stringResource(R.string.avail_unknown_count, summary.unknown),
                            style = MvTheme.type.caption.copy(color = c.inkMuted),
                        )
                    }
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (missing.isNotEmpty()) {
                            PanelButton(stringResource(if (open) R.string.avail_close else R.string.avail_view), { open = !open })
                        }
                        PanelButton(stringResource(R.string.avail_rerun), onRerun)
                    }
                }
                // Daftar lagu bermasalah membuka/menutup dengan memudar + tinggi, bukan muncul mendadak.
                MvReveal(visible = open) {
                    Column {
                        missing.forEachIndexed { i, t ->
                            Box(Modifier.fillMaxWidth().height(1.dp).background(c.veil(0.08f)))
                            Row(
                                Modifier.mvIn(i).padding(start = px, end = 12.dp, top = 8.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    BasicText(t.title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    BasicText(t.artistText, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                PanelButton(stringResource(R.string.manual_action), { onManual(t) })
                            }
                        }
                    }
                }
            }
    }
    }
}

/** Tombol kecil seragam di panel (40 dp, padding 16 dp) supaya tidak menjulang dan tidak berdesakan. */
@Composable
private fun PanelButton(
    text: String,
    onClick: () -> Unit,
) {
    MvButton(text, onClick = onClick, variant = MvButtonVariant.Secondary, minHeight = 40.dp, horizontalPadding = 16.dp)
}
