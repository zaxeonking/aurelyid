package com.musicverse.app.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.LocalMvOverlays
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvOverlayController
import com.musicverse.app.designsystem.MvSheetAction
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.app.ui.library.LibraryIcons
import com.musicverse.app.ui.library.PlaylistSheets
import com.musicverse.app.ui.library.PlaylistToolSheets
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.LocalTrack
import com.musicverse.shared.domain.download.toTrack
import com.musicverse.shared.domain.track.Track

/**
 * Menu tahan-lama baris layar Unduhan (Fase 24.4; PAR-DL-04). Tahan lama membuka menu ini; mengetuk baris tetap memutar.
 *
 * Unduhan: Putar sekarang · Pindahkan ke playlist (memakai ulang `PlaylistSheets.moveDownload`, 22.4) · Cari sumber
 * manual (memakai ulang `PlaylistToolSheets.manualSearch`, 22.5) · Hapus unduhan (merah). Lagu lokal hanya-baca:
 * Putar sekarang · Simpan ke playlist saya (`PlaylistSheets.addTo`); tidak ada hapus, berkasnya bukan milik aplikasi.
 * Urutan dan isi menu legacy belum dibaca **[?]**; yang pasti dari parity: pindah ke playlist dan hapus unduhan.
 */
class DownloadRowMenu internal constructor(
    private val overlays: MvOverlayController,
    private val sheets: PlaylistSheets,
    private val tools: PlaylistToolSheets,
    private val playTracks: (List<Track>, Int) -> Unit,
    private val remove: (Download) -> Unit,
    private val title: String,
) {
    fun show(download: Download) {
        overlays.showSheet(title) { dismiss ->
            DownloadMenuContent(
                track = download.track,
                actions =
                    listOf(
                        RowAction(R.string.menu_play_now, MvIcons.Play) { playTracks(listOf(download.track), 0) },
                        RowAction(R.string.dl_move_title, LibraryIcons.FolderInput) { sheets.moveDownload(download) },
                        RowAction(R.string.dl_manual_pick, LibraryIcons.Refresh) { tools.manualSearch(download.track) },
                        RowAction(R.string.dl_remove, MvIcons.Trash, danger = true) { remove(download) },
                    ),
                dismiss = dismiss,
            )
        }
    }

    fun showLocal(item: LocalTrack) {
        val track = item.toTrack()
        overlays.showSheet(title) { dismiss ->
            DownloadMenuContent(
                track = track,
                actions =
                    listOf(
                        RowAction(R.string.menu_play_now, MvIcons.Play) { playTracks(listOf(track), 0) },
                        RowAction(R.string.menu_save_to_mine, LibraryIcons.FolderPlus) { sheets.addTo(listOf(track)) },
                    ),
                dismiss = dismiss,
            )
        }
    }
}

private class RowAction(
    val label: Int,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val danger: Boolean = false,
    val run: () -> Unit,
)

@Composable
fun rememberDownloadRowMenu(
    sheets: PlaylistSheets,
    tools: PlaylistToolSheets,
    playTracks: (List<Track>, Int) -> Unit,
    remove: (Download) -> Unit,
): DownloadRowMenu {
    val overlays = LocalMvOverlays.current
    val title = stringResource(R.string.menu_options_for, "").trim()
    return remember(overlays, sheets, tools, playTracks, remove, title) {
        DownloadRowMenu(overlays, sheets, tools, playTracks, remove, title)
    }
}

@Composable
private fun DownloadMenuContent(
    track: Track,
    actions: List<RowAction>,
    dismiss: () -> Unit,
) {
    val c = MvTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MvCoverArt(size = MvTheme.dims.coverRow) { CoverImage(track.coverUrl, track.id.value, title = track.title, artist = track.artistText) }
            Column(Modifier.weight(1f)) {
                BasicText(track.title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(track.artistText, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        actions.forEach { action ->
            MvSheetAction(
                label = stringResource(action.label),
                icon = action.icon,
                danger = action.danger,
                onClick = {
                    // Tutup dulu: sheet pilih-playlist/cari manual membuka lapisan baru di atas host yang sama.
                    dismiss()
                    action.run()
                },
            )
        }
    }
}
