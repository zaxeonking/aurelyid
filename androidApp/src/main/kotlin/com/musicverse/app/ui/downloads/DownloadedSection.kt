package com.musicverse.app.ui.downloads

import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import com.musicverse.app.designsystem.mvAnimatedFloat
import com.musicverse.app.designsystem.mvItem
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.shell.ShellIcons
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvConfirmDialog
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvEmptyState
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.MvTrackRow
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.app.ui.library.LibraryIcons
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.formatBytes
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.downloads.DownloadGroup
import com.musicverse.shared.downloads.DownloadGroups
import com.musicverse.shared.downloads.PODCAST_SINGLES_GROUP_ID
import com.musicverse.shared.downloads.DownloadsScreenState
import com.musicverse.shared.downloads.RemoveConfirm
import com.musicverse.shared.downloads.SINGLES_GROUP_ID
import com.musicverse.shared.downloads.removeConfirmFor
import com.musicverse.shared.home.RowActivity

/** Keadaan tampilan daftar terunduh: kelompok yang dilipat (tahan rotasi) dan konfirmasi hapus yang sedang terbuka. */
class DownloadedUi {
    var collapsed: Set<String> by mutableStateOf(emptySet())

    /** Tidak disimpan lintas proses: dialog konfirmasi tidak boleh muncul lagi sendiri setelah proses dibuat ulang. */
    var confirm: RemoveConfirm? by mutableStateOf(null)

    fun toggle(id: String) {
        collapsed = if (id in collapsed) collapsed - id else collapsed + id
    }
}

@Composable
fun rememberDownloadedUi(): DownloadedUi = rememberSaveable(saver = DownloadedUiSaver) { DownloadedUi() }

private val DownloadedUiSaver =
    Saver<DownloadedUi, List<String>>(
        save = { it.collapsed.toList() },
        restore = { DownloadedUi().apply { collapsed = it.toSet() } },
    )

/**
 * Daftar "sudah terunduh" layar Unduhan (Fase 24.3; legacy `DownloadsSection` bagian kelompok): satu kepala per playlist
 * (dilipat/dibuka, jumlah + ukuran, tombol hapus kelompok), lalu "Lagu satuan". Ketuk baris = putar kelompok itu mulai
 * dari baris tadi; tahan lama = [onRowMenu]. Hapus kelompok memakai dialog [MvConfirmDialog] (legacy: kartu di tempat,
 * **[I]** beda bentuk, isi kalimat sama).
 *
 * [coverOf] = lokasi sampul berkas lokal unduhan (null = sampul cadangan); diisi pemanggil karena folder unduhan milik
 * lapisan Android.
 */
fun LazyListScope.downloadedItems(
    state: DownloadsScreenState,
    ui: DownloadedUi,
    gutter: Dp,
    playTracks: (List<Track>, Int) -> Unit,
    onRowMenu: (Download) -> Unit,
    onRemoveGroup: (RemoveConfirm) -> Unit,
    coverOf: (Download) -> String? = { null },
    nowPlaying: DownloadsNowPlaying = DownloadsNowPlaying.None,
) {
    if (state.summary.count == 0) {
        // Antrean aktif tetap tampil di bagian lain layar; "Belum ada unduhan" hanya menggantikan daftar terunduh.
        item(key = "dl-empty") { Box(mvItem()) {
            // Legacy: `space-y-5` setelah folder Lokal (20 dp) dan ikon `Download`.
            MvEmptyState(
                icon = LibraryIcons.Download,
                title = stringResource(R.string.downloads_empty_title),
                modifier = Modifier.padding(start = gutter, end = gutter, top = 20.dp),
                compact = true,
            )
         }}
        return
    }
    // Dua bagian terpisah: unduhan playlist, lalu unduhan podcast (playlist bertanda podcast + episode satuan).
    val sections = state.sections
    sectionItems("pl", R.string.dl_section_playlists, sections.playlists, SINGLES_GROUP_ID, false, state, ui, gutter, playTracks, onRowMenu, coverOf, nowPlaying)
    sectionItems("pod", R.string.dl_section_podcasts, sections.podcasts, PODCAST_SINGLES_GROUP_ID, true, state, ui, gutter, playTracks, onRowMenu, coverOf, nowPlaying)
    val confirm = ui.confirm
    if (confirm != null) {
        item(key = "dl-confirm") { Box(mvItem()) {
            RemoveGroupDialog(confirm, onDismiss = { ui.confirm = null }) {
                ui.confirm = null
                onRemoveGroup(confirm)
            }
         }}
    }
}

/** Satu bagian layar Unduhan (Playlist atau Podcast): kepala bagian + kelompoknya + “satuan”. Kosong = tidak tampil. */
private fun LazyListScope.sectionItems(
    tag: String,
    titleRes: Int,
    section: DownloadGroups,
    singlesId: String,
    podcast: Boolean,
    state: DownloadsScreenState,
    ui: DownloadedUi,
    gutter: Dp,
    playTracks: (List<Track>, Int) -> Unit,
    onRowMenu: (Download) -> Unit,
    coverOf: (Download) -> String?,
    nowPlaying: DownloadsNowPlaying,
) {
    if (section.groups.isEmpty() && section.singles.isEmpty()) return
    // Lagu yang ada di dua kelompok dihitung sekali.
    val all = (section.groups.flatMap { it.rows } + section.singles).distinctBy { it.key }
    item(key = "dl-section-$tag") { Box(mvItem()) {
        SectionHeader(titleRes, all.size, all.sumOf { it.bytes }, gutter)
     }}
    for (group in section.groups) {
        groupItems(group.id, group.name, group.rows, state, ui, gutter, playTracks, onRowMenu, coverOf, nowPlaying, podcast)
    }
    if (section.singles.isNotEmpty()) {
        groupItems(singlesId, null, section.singles, state, ui, gutter, playTracks, onRowMenu, coverOf, nowPlaying, podcast)
    }
}

@Composable
private fun SectionHeader(
    titleRes: Int,
    count: Int,
    bytes: Long,
    gutter: Dp,
) {
    val c = MvTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(start = gutter, end = gutter, top = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        BasicText(
            stringResource(titleRes),
            style = MvTheme.type.sectionTitle.copy(color = c.ink, fontSize = 20.sp, letterSpacing = 0.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() },
        )
        BasicText(
            stringResource(R.string.dl_section_summary, count, formatBytes(bytes)),
            style = MvTheme.type.caption.copy(color = c.inkMuted),
            modifier = Modifier.padding(bottom = 3.dp),
        )
    }
}

private fun LazyListScope.groupItems(
    id: String,
    name: String?,
    rows: List<Download>,
    state: DownloadsScreenState,
    ui: DownloadedUi,
    gutter: Dp,
    playTracks: (List<Track>, Int) -> Unit,
    onRowMenu: (Download) -> Unit,
    coverOf: (Download) -> String?,
    nowPlaying: DownloadsNowPlaying,
    podcast: Boolean = false,
) {
    val open = id !in ui.collapsed
    item(key = "dl-head-$id") { Box(mvItem()) {
        GroupHeader(
            title = name ?: stringResource(if (podcast) R.string.dl_pod_singles_title else R.string.dl_singles_title),
            cover = {
                val first = rows.first()
                val local = remember(first.key, first.coverFileName) { coverOf(first) }
                MvCoverArt(size = 48.dp) { CoverImage(local ?: first.track.coverUrl, first.key, allowLocal = true) }
            },
            count = rows.size,
            bytes = rows.sumOf { it.bytes },
            open = open,
            gutter = gutter,
            countRes = if (podcast) R.string.dl_pod_group_count else R.string.dl_group_count,
            removeLabel =
                if (name == null) {
                    stringResource(if (podcast) R.string.dl_pod_singles_remove else R.string.dl_singles_remove)
                } else {
                    stringResource(if (podcast) R.string.dl_pod_group_remove else R.string.dl_group_remove, name)
                },
            onToggle = { ui.toggle(id) },
            onRemove = {
                // Tombol hapus yang sama menutup konfirmasi bila kelompok itu sedang dikonfirmasi (legacy).
                ui.confirm =
                    if (ui.confirm?.groupId == id) {
                        null
                    } else {
                        removeConfirmFor(id, name ?: if (podcast) POD_SINGLES_NAME else SINGLES_NAME, rows, state.groups.groups, podcast)
                    }
            },
        )
     }}
    if (!open) return
    // Antrean = SELURUH kelompok itu, bukan hanya baris yang diketuk (sama dengan `player.playList(list, index)` legacy).
    val queue = rows.map { it.track }
    val isPlayingRow = nowPlaying.matcher(queue)
    items(rows.size, contentType = { "DownloadedSection:items:231" }, key = { "dl-row-$id-${rows[it].key}" }) { index -> Box(mvItem()) {
        val item = rows[index]
        val active = isPlayingRow(item.track)
        // Lagu yang sedang diputar: ketuk baris/tombol = jeda atau lanjut (bukan mulai ulang); lainnya = putar kelompok dari baris ini.
        val onPlay = { if (active && nowPlaying.isLive) nowPlaying.toggle() else playTracks(queue, index) }
        // Episode podcast yang videonya ikut diunduh: tandai "Video" (berkasnya di folder offline-video, dipakai pil Audio | Video di pemutar).
        val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.musicverse.app.MusicVerseApp
        val videoChanges by app.offlineVideos.changes.collectAsState()
        val hasVideo = remember(item.key, videoChanges) { app.offlineVideos.videoIdFor(item.track)?.let(app.offlineVideos::has) == true }
        val videoTag = if (hasVideo) " · " + stringResource(R.string.dl_row_video_tag) else ""
        MvTrackRow(
            title = item.track.title,
            artist = "${item.track.artistText} · ${formatBytes(item.bytes)}$videoTag",
            onClick = onPlay,
            onLongClick = { onRowMenu(item) },
            active = active,
            savedIn = com.musicverse.app.ui.rememberTrackPlaylistLabel(item.track),
            modifier = Modifier.padding(horizontal = (gutter - 8.dp).coerceAtLeast(0.dp)),
            // Sampul berkas lokal dulu (`file://`, hanya bila berkasnya ada); tidak ada = sampul asli lagu dari jaringan; lalu gradien.
            cover = {
                val local = remember(item.key, item.coverFileName) { coverOf(item) }
                Box(Modifier.size(MvTheme.dims.coverRow)) {
                    MvCoverArt(size = MvTheme.dims.coverRow) { CoverImage(local ?: item.track.coverUrl, item.key, allowLocal = true) }
                    if (active) NowPlayingCoverOverlay(nowPlaying.activity, Modifier.matchParentSize())
                }
            },
            trailing = {
                MvIconButton(
                    MvIcons.MoreVertical,
                    stringResource(R.string.menu_options_for, item.track.title),
                    onClick = { onRowMenu(item) },
                    iconSize = MvTheme.dims.icon,
                )
            },
        )
     }}
}

/** Nama kelompok "Lagu satuan" untuk teks konfirmasi (di luar komposisi, jadi tidak bisa `stringResource`). */
private const val SINGLES_NAME = "Single songs"

/** Padanan [SINGLES_NAME] untuk bagian Podcast. */
private const val POD_SINGLES_NAME = "Single episodes"

@Composable
private fun GroupHeader(
    title: String,
    count: Int,
    bytes: Long,
    open: Boolean,
    gutter: Dp,
    countRes: Int,
    removeLabel: String,
    cover: @Composable () -> Unit,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
) {
    val c = MvTheme.colors
    // Legacy: `space-y-5` di atas kelompok (20 dp); `flex items-center gap-1` berisi tombol `gap-2 rounded-md px-1 py-1`
    // (ikon 20, judul text-lg bold 18/28 TANPA tracking, ringkasan text-xs 12/16, chevron 20) dan tombol hapus 44 dp (ikon 20).
    // Daftar baris menyusul `mt-1` (4 dp) hanya bila kelompok terbuka.
    val toggleSource = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().padding(start = gutter, end = gutter, top = 20.dp, bottom = if (open) 4.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .mvPressScale(toggleSource, pressedScale = 0.98f)
                .clip(MvTheme.shapes.row)
                .mvClickable(toggleSource, onClick = onToggle)
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            cover()
            Column(Modifier.weight(1f)) {
                BasicText(
                    title,
                    style = MvTheme.type.sectionTitle.copy(color = c.ink, fontSize = 16.sp, letterSpacing = 0.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                BasicText(
                    stringResource(countRes, count, formatBytes(bytes)),
                    style = MvTheme.type.caption.copy(color = c.inkMuted),
                )
            }
            MvIcon(
                MvIcons.ChevronRight,
                stringResource(if (open) R.string.dl_group_collapse else R.string.dl_group_expand, title),
                modifier = Modifier.rotate(mvAnimatedFloat(if (open) 90f else 0f, "group-chevron", durationMs = 240).value),
                tint = c.inkMuted,
                size = 20.dp,
            )
        }
        MvIconButton(MvIcons.Trash, removeLabel, onClick = onRemove, tint = c.inkMuted, iconSize = MvTheme.dims.icon)
    }
}

@Composable
private fun RemoveGroupDialog(
    confirm: RemoveConfirm,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val message =
        buildString {
            append(stringResource(if (confirm.podcast) R.string.dl_pod_confirm_body else R.string.dl_confirm_body, confirm.count, formatBytes(confirm.bytes)))
            if (!confirm.isSingles) append(stringResource(if (confirm.podcast) R.string.dl_pod_confirm_kept else R.string.dl_confirm_playlist_kept, confirm.name))
            if (confirm.sharedWithOthers > 0) append(stringResource(R.string.dl_confirm_shared, confirm.sharedWithOthers))
        }
    MvConfirmDialog(
        title = stringResource(R.string.dl_confirm_title, confirm.name),
        message = message,
        confirmText = stringResource(R.string.plmenu_confirm_delete),
        dismissText = stringResource(R.string.plmenu_cancel),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
