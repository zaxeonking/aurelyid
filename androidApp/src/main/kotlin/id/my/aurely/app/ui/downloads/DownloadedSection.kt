package id.my.aurely.app.ui.downloads

import id.my.aurely.app.ui.rememberTrackPlaylistLabel
import id.my.aurely.app.designsystem.mvPressScale
import id.my.aurely.app.designsystem.mvClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import id.my.aurely.app.designsystem.mvAnimatedFloat
import id.my.aurely.app.designsystem.mvItem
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
import id.my.aurely.app.shell.ShellIcons
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvConfirmDialog
import id.my.aurely.app.designsystem.MvCoverArt
import id.my.aurely.app.designsystem.MvEmptyState
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvIconButton
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.MvTrackRow
import id.my.aurely.app.ui.image.CoverImage
import id.my.aurely.app.ui.library.LibraryIcons
import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.download.formatBytes
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.downloads.DownloadGroup
import id.my.aurely.shared.downloads.DownloadGroups
import id.my.aurely.shared.downloads.PODCAST_SINGLES_GROUP_ID
import id.my.aurely.shared.downloads.DownloadsScreenState
import id.my.aurely.shared.downloads.RemoveConfirm
import id.my.aurely.shared.downloads.SINGLES_GROUP_ID
import id.my.aurely.shared.downloads.removeConfirmFor
import id.my.aurely.shared.home.RowActivity

class DownloadedUi {
    var collapsed: Set<String> by mutableStateOf(emptySet())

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
        item(key = "dl-empty") { Box(mvItem()) {
            MvEmptyState(
                icon = LibraryIcons.Download,
                title = stringResource(R.string.downloads_empty_title),
                modifier = Modifier.padding(start = gutter, end = gutter, top = 20.dp),
                compact = true,
            )
         }}
        return
    }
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
    val queue = rows.map { it.track }
    val isPlayingRow = nowPlaying.matcher(queue)
    items(rows.size, contentType = { "DownloadedSection:items:231" }, key = { "dl-row-$id-${rows[it].key}" }) { index -> Box(mvItem()) {
        val item = rows[index]
        val active = isPlayingRow(item.track)
        val onPlay = { if (active && nowPlaying.isLive) nowPlaying.toggle() else playTracks(queue, index) }
        val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as id.my.aurely.app.AurelyApp
        val videoChanges by app.offlineVideos.changes.collectAsState()
        val hasVideo = remember(item.key, videoChanges) { app.offlineVideos.videoIdFor(item.track)?.let(app.offlineVideos::has) == true }
        val videoTag = if (hasVideo) " · " + stringResource(R.string.dl_row_video_tag) else ""
        MvTrackRow(
            title = item.track.title,
            artist = "${item.track.artistText} · ${formatBytes(item.bytes)}$videoTag",
            onClick = onPlay,
            onLongClick = { onRowMenu(item) },
            active = active,
            savedIn = rememberTrackPlaylistLabel(item.track),
            modifier = Modifier.padding(horizontal = (gutter - 8.dp).coerceAtLeast(0.dp)),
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

private const val SINGLES_NAME = "Single songs"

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
