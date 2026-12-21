package com.musicverse.app.ui.downloads

import com.musicverse.app.designsystem.mvTap
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.animation.animateContentSize
import com.musicverse.app.designsystem.mvAnimatedFloat
import com.musicverse.app.designsystem.mvAnimatedColor
import com.musicverse.app.designsystem.mvItem
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvPill
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.ui.library.LibraryIcons
import com.musicverse.shared.domain.download.formatBytes
import com.musicverse.shared.downloads.DownloadsScreenState
import com.musicverse.shared.downloads.ToolbarNote
import com.musicverse.shared.downloads.TransferLabel
import com.musicverse.shared.downloads.TransferLeading
import com.musicverse.shared.downloads.TransferRow

/**
 * Antrean aktif layar Unduhan (Fase 24.4; legacy `DownloadsSection` blok toolbar + `pending`). Dua bagian: baris tombol
 * ("Jeda/Lanjutkan unduhan", "Coba ulang yang gagal (N)", keterangan) dan satu kartu per lagu di antrean (ikon kiri =
 * tombol tahan/lanjut, teks status, progres, "Cari manual", "Coba lagi", "Tutup"). Semua keputusan datang dari
 * [DownloadsScreenState] (`shared/downloads`); di sini hanya menggambar.
 *
 * Tidak menampilkan apa pun bila antrean kosong. [onManualSearch] membuka pemilihan sumber manual (`PlaylistToolSheets`).
 */
fun LazyListScope.transferItems(
    state: DownloadsScreenState,
    model: DownloadsModel,
    gutter: Dp,
    onManualSearch: (TransferRow) -> Unit,
) {
    if (state.toolbar.visible) {
        item(key = "dl-toolbar") { Box(mvItem()) { QueueToolbar(state, model, gutter)  }}
    }
    items(state.rows.size, contentType = { "TransferQueueSection:items:69" }, key = { "dl-q-${state.rows[it].key}" }) { index -> Box(mvItem()) {
        TransferCard(state.rows[index], model, gutter, last = index == state.rows.lastIndex, onManualSearch = onManualSearch)
     }}
}

@Composable
private fun QueueToolbar(
    state: DownloadsScreenState,
    model: DownloadsModel,
    gutter: Dp,
) {
    val c = MvTheme.colors
    val toolbar = state.toolbar
    // Legacy `mv-drop mb-2 flex flex-wrap gap-2`: pil `bg-card px-3 py-1.5 text-xs font-semibold` (28 dp, ikon 14), bukan tombol 44 dp.
    Column(Modifier.fillMaxWidth().padding(start = gutter, end = gutter, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (toolbar.showPauseResume) {
                MvPill(
                    text = stringResource(if (state.paused) R.string.dl_resume_all else R.string.dl_pause_all),
                    onClick = { if (state.paused) model.resumeAll() else model.pauseAll() },
                    leadingIcon = if (state.paused) MvIcons.Play else MvIcons.Pause,
                )
            }
            if (toolbar.showRetryAll) {
                MvPill(
                    text = stringResource(R.string.dl_retry_failed, toolbar.failed),
                    onClick = model::retryAllFailed,
                    leadingIcon = LibraryIcons.Refresh,
                )
            }
        }
        val note =
            when (val n = state.note) {
                is ToolbarNote.Restored -> stringResource(R.string.dl_note_restored, n.count)
                ToolbarNote.PausedAfterCurrent -> stringResource(R.string.dl_note_paused_after)
                ToolbarNote.Paused -> stringResource(R.string.dl_note_paused)
                is ToolbarNote.WaitingFor -> stringResource(R.string.dl_note_waiting, n.what)
                ToolbarNote.None -> null
            }
        if (note != null) BasicText(note, style = MvTheme.type.caption.copy(color = c.inkMuted))
    }
}

@Composable
private fun TransferCard(
    row: TransferRow,
    model: DownloadsModel,
    gutter: Dp,
    last: Boolean,
    onManualSearch: (TransferRow) -> Unit,
) {
    val c = MvTheme.colors
    val a = row.affordances
    val failed = row.leading == TransferLeading.Error
    val labelColor = if (failed) c.danger else c.inkMuted
    // Legacy `<li class="flex items-center gap-3 rounded-lg bg-card px-4 py-3 text-sm">`; antar kartu `space-y-2` (8), setelah
    // kartu terakhir `mb-3` (12). Tombol 44 dp legacy memakai margin negatif (`-ml-2`, `-mr-2`, `-my-2`); di sini: padding sisi itu
    // 8 dp (bukan 16) dan padding atas-bawah dipindah ke kolom teks, sehingga tinggi kartu tetap ditentukan teks (60 dp).
    Row(
        Modifier
            .fillMaxWidth()
            .animateContentSize(androidx.compose.animation.core.tween(MvTheme.motion.ms(240), easing = MvTheme.motion.standard))
            .padding(start = gutter, end = gutter, bottom = if (last) 12.dp else 8.dp)
            .mvSurface(MvSurfaceRole.Card, MvTheme.shapes.surface)
            .padding(start = if (row.leading.hasBox()) 8.dp else 16.dp, end = if (a.showClose) 8.dp else 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Leading(row, model)
        Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
            BasicText(
                row.name ?: stringResource(R.string.dl_q_song),
                // Legacy: `block truncate` mewarisi `text-sm` (14/20, bobot normal).
                style = MvTheme.type.body.copy(color = c.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                labelText(row.label),
                style = MvTheme.type.caption.copy(color = labelColor),
                // Galat boleh panjang dan bisa disalin (legacy `select-text break-words`); selain itu satu baris.
                maxLines = if (failed) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (a.showProgress) Progress(row.transfer.percent)
            if (a.showManualSearch) {
                Box(Modifier.padding(top = 8.dp)) {
                    MvPill(
                        text = stringResource(R.string.dl_q_manual),
                        onClick = { onManualSearch(row) },
                        container = c.raised,
                        weight = FontWeight.Medium,
                        leadingIcon = MvIcons.Search,
                    )
                }
            }
        }
        // Legacy: `icon-btn -my-2` dengan ikon `h-4 w-4` (16 dp).
        if (a.showRetry) {
            MvIconButton(LibraryIcons.Refresh, stringResource(R.string.dl_q_retry), onClick = { model.retry(row.key) }, iconSize = 16.dp)
        }
        if (a.showClose) {
            MvIconButton(
                MvIcons.Close,
                stringResource(if (failed) R.string.dl_q_close else R.string.dl_q_cancel),
                // Menunggu atau sedang berjalan = batalkan (yang berjalan dihentikan, `.part` dihapus); gagal = buang dari daftar.
                onClick = { if (failed) model.dismissError(row.key) else model.cancel(row.key) },
                iconSize = 16.dp,
            )
        }
    }
}

/** Ikon kiri yang berupa tombol 44 dp (legacy `icon-btn`); galat dan putar polos hanya ikon 16 dp tanpa kotak. */
private fun TransferLeading.hasBox(): Boolean = this != TransferLeading.Error && this != TransferLeading.Spinner

/** Ikon kiri; pada keadaan yang bisa ditahan ikon ini sekaligus tombol tahan/lanjut lagu itu (yang lain jalan terus). */
@Composable
private fun Leading(
    row: TransferRow,
    model: DownloadsModel,
) {
    val c = MvTheme.colors
    val held = row.leading == TransferLeading.Resume
    val toggle = row.affordances.canToggleHold
    val label = stringResource(if (held) R.string.dl_q_unhold else R.string.dl_q_hold)
    val clickable =
        if (toggle) {
            Modifier.mvTap(onClickLabel = label) {
                if (held) model.resumeHeld(row.key) else model.hold(row.key)
            }
        } else {
            Modifier
        }
    when (row.leading) {
        // Legacy: `AlertCircle h-4 w-4` dan `Loader2 h-4 w-4`, tanpa kotak tombol.
        TransferLeading.Error -> MvIcon(LibraryIcons.AlertCircle, null, tint = c.danger, size = 16.dp)
        TransferLeading.Spinner -> MvSpinner(color = c.accent, size = 16.dp)
        else ->
            Box(Modifier.size(44.dp).clip(CircleShape).then(clickable), contentAlignment = Alignment.Center) {
                when (row.leading) {
                    TransferLeading.Resume -> MvIcon(MvIcons.Play, label, tint = c.ink, size = 20.dp)
                    TransferLeading.Paused -> MvIcon(MvIcons.Pause, label, tint = c.inkMuted, size = 20.dp)
                    TransferLeading.NoWifi -> MvIcon(LibraryIcons.WifiOff, label, tint = c.inkMuted, size = 20.dp)
                    TransferLeading.NoCharge -> MvIcon(LibraryIcons.Battery, label, tint = c.inkMuted, size = 20.dp)
                    TransferLeading.Working -> {
                        MvSpinner(color = c.accent, size = 24.dp)
                        MvIcon(MvIcons.Pause, label, tint = c.ink, size = 12.dp)
                    }
                    else -> Unit
                }
            }
    }
}

/**
 * Batang progres 4 dp. [percent] null = belum diketahui: batang sepertiga lebar, TANPA denyut (legacy `animate-pulse`
 * **[I]** belum ditiru; ikon putar di kiri sudah menandakan aktif).
 */
@Composable
private fun Progress(percent: Int?) {
    val c = MvTheme.colors
    val value = (percent ?: 0).coerceIn(0, 100)
    val fraction by mvAnimatedFloat(if (percent != null) value / 100f else 1f / 3f, "dl-progress", durationMs = 400)
    Box(
        Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .height(4.dp)
            .clip(CircleShape)
            .background(c.veilBase.copy(alpha = 0.10f))
            .then(
                if (percent != null) {
                    Modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(value / 100f, 0f..1f) }
                } else {
                    Modifier
                },
            ),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(4.dp)
                .clip(CircleShape)
                .background(c.accent),
        )
    }
}

@Composable
private fun labelText(label: TransferLabel): String =
    when (label) {
        TransferLabel.Held -> stringResource(R.string.dl_q_held)
        TransferLabel.HeldPreparing -> stringResource(R.string.dl_q_held_preparing)
        TransferLabel.Paused -> stringResource(R.string.dl_q_paused)
        is TransferLabel.WaitingFor -> stringResource(R.string.dl_q_waiting_for, label.what)
        TransferLabel.WaitingQueue -> stringResource(R.string.dl_q_waiting_queue)
        TransferLabel.PreparingThenPaused -> stringResource(R.string.dl_q_preparing_paused)
        is TransferLabel.Preparing -> {
            val msg = label.message
            if (msg == null) {
                stringResource(R.string.dl_q_preparing)
            } else {
                stringResource(R.string.dl_q_preparing_msg, msg)
            }
        }
        is TransferLabel.Downloading ->
            stringResource(R.string.dl_q_downloading, label.percent) + pausedNote(label.pausedAfterThis)
        is TransferLabel.DownloadingBytes ->
            stringResource(R.string.dl_q_downloading_bytes, formatBytes(label.bytes)) + pausedNote(label.pausedAfterThis)
        is TransferLabel.DownloadingPlain ->
            stringResource(R.string.dl_q_downloading_plain) + pausedNote(label.pausedAfterThis)
        // Pesan galat kosong tetap kosong (`??` legacy); hanya null yang jadi teks bawaan.
        is TransferLabel.Failed -> label.message ?: stringResource(R.string.dl_q_failed)
    }

@Composable
private fun pausedNote(after: Boolean): String = if (after) stringResource(R.string.dl_q_after_this) else ""
