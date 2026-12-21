package com.musicverse.app.ui.library

import com.musicverse.app.designsystem.mvSwap
import com.musicverse.app.designsystem.mvAnimatedColor
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme

/**
 * Bilah mode pilih banyak untuk lagu di satu playlist: SATU baris polos tanpa kartu/kotak —
 * `✕` (keluar), `N dipilih`, `Pilih semua/Batal pilih` (ikon), Salin, Pindahkan, Hapus (nonaktif bila tak ada
 * yang dipilih). Hapus meminta konfirmasi di baris yang sama: `Hapus N lagu?` + `Batal` / `Hapus`.
 * Dirender hanya selama mode aktif; tombol Kembali keluar dari mode (pemanggil).
 */
@Composable
fun TrackSelectionBar(
    count: Int,
    total: Int,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onCancel: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    /** Di dalam podcast: kata "episode"/"podcast" menggantikan "lagu"/"playlist". */
    podcast: Boolean = false,
) {
    val c = MvTheme.colors
    var confirming by remember { mutableStateOf(false) }
    val allSelected = total > 0 && count >= total
    val region = stringResource(R.string.selbar_region)
    val regionMod = modifier.semantics { contentDescription = region }
    val swap = mvSwap()
    androidx.activity.compose.BackHandler(enabled = confirming) { confirming = false }
    androidx.compose.animation.AnimatedContent(confirming, transitionSpec = { swap }, label = "selbar") { isConfirming ->
    if (isConfirming) {
        SelectionBarRow(regionMod) {
            BasicText(
                stringResource(if (podcast) R.string.selbar_pod_confirm_short else R.string.selbar_confirm_short, count),
                style = MvTheme.type.bodyMedium.copy(color = c.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
            SelectionTextAction(stringResource(R.string.selbar_cancel), onClick = { confirming = false }, color = c.inkMuted)
            SelectionTextAction(
                stringResource(R.string.plselbar_delete),
                onClick = {
                    confirming = false
                    onDelete()
                },
                color = c.danger,
            )
        }
    } else {
        SelectionBarRow(regionMod) {
            MvIconButton(MvIcons.Close, stringResource(R.string.selbar_done), onCancel, boxSize = SelectionIconBox)
            BasicText(
                if (count == 0) stringResource(if (podcast) R.string.selbar_pod_none else R.string.selbar_none) else stringResource(R.string.selbar_count, count),
                style = MvTheme.type.bodyMedium.copy(color = c.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
            MvIconButton(
                LibraryIcons.ListChecks,
                stringResource(if (allSelected) R.string.selbar_clear else R.string.selbar_all),
                onClick = if (allSelected) onClear else onSelectAll,
                tint = mvAnimatedColor(if (allSelected) c.accent else c.inkMuted).value,
                boxSize = SelectionIconBox,
            )
            MvIconButton(LibraryIcons.Copy, stringResource(if (podcast) R.string.selbar_pod_copy else R.string.selbar_copy), onCopy, enabled = count > 0, boxSize = SelectionIconBox)
            MvIconButton(LibraryIcons.Transfer, stringResource(if (podcast) R.string.selbar_pod_move else R.string.selbar_move), onMove, enabled = count > 0, boxSize = SelectionIconBox)
            MvIconButton(
                MvIcons.Trash,
                stringResource(if (podcast) R.string.selbar_pod_delete else R.string.selbar_delete),
                onClick = { confirming = true },
                enabled = count > 0,
                tint = c.danger,
                boxSize = SelectionIconBox,
            )
        }
    }
    }
}
