package com.musicverse.app.ui.downloads

import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvClickable
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.core.LinearEasing
import com.musicverse.app.designsystem.mvItem
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTrackRow
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.app.ui.library.LibraryIcons
import com.musicverse.shared.domain.download.LocalMediaState
import com.musicverse.shared.domain.download.LocalScanStatus
import com.musicverse.shared.domain.download.LocalTrack
import com.musicverse.shared.domain.download.formatBytes
import com.musicverse.shared.domain.download.toTrack
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.formatDuration
import com.musicverse.shared.downloads.LOCAL_PAGE_SIZE
import com.musicverse.shared.downloads.LocalSummary
import com.musicverse.shared.downloads.localBodyOf
import com.musicverse.shared.downloads.localMoreOf
import com.musicverse.shared.downloads.localRescanEnabled
import com.musicverse.shared.downloads.localSummaryOf

/** Keadaan tampilan folder Lokal yang hidup selama layar Unduhan: terbuka/tutup dan jumlah baris yang tampil. */
class LocalFolderUi {
    var expanded by mutableStateOf(false)
    var shown by mutableIntStateOf(LOCAL_PAGE_SIZE)
}

@Composable
fun rememberLocalFolderUi(): LocalFolderUi = rememberSaveable(saver = LocalFolderUiSaver) { LocalFolderUi() }

private val LocalFolderUiSaver =
    androidx.compose.runtime.saveable.Saver<LocalFolderUi, List<Int>>(
        save = { listOf(if (it.expanded) 1 else 0, it.shown) },
        restore = { LocalFolderUi().apply { expanded = it[0] == 1; shown = it[1] } },
    )

/**
 * Folder "Lokal" sebagai item `LazyColumn` layar Unduhan (legacy `LocalFolder`): kepala yang bisa dibuka, lalu tubuh
 * menurut [localBodyOf] (izin / tidak didukung / gagal / memindai / kosong / daftar). Daftar dibuka bertahap
 * ([LOCAL_PAGE_SIZE] baris) karena bisa ribuan lagu. Tombol "Pindai ulang" ada di semua keadaan, nonaktif saat izin
 * ditolak atau tidak didukung (PAR-LOC-03).
 *
 * [playTracks] memutar daftar lokal LENGKAP mulai dari baris yang diketuk (lagu lokal tidak dicari di YouTube, PAR-LOC-04);
 * [onRowMenu] membuka menu tahan-lama baris.
 */
fun LazyListScope.localFolderItems(
    state: LocalMediaState,
    ui: LocalFolderUi,
    model: LocalFolderModel,
    deniedAfterAsk: Boolean,
    gutter: Dp,
    playTracks: (List<Track>, Int) -> Unit,
    onRowMenu: (LocalTrack) -> Unit,
    nowPlaying: DownloadsNowPlaying = DownloadsNowPlaying.None,
) {
    item(key = "local-header") { Box(mvItem()) {
        LocalFolderHeader(
            state,
            expanded = ui.expanded,
            gutter = gutter,
            onRescan = model::rescan,
            onToggle = { ui.expanded = !ui.expanded },
        )
     }}
    if (!ui.expanded) return
    val body = localBodyOf(state)
    if (body.permission || body.unsupported || body.failed || body.scanningEmpty || body.readyEmpty) {
        item(key = "local-status") { Box(mvItem()) {
            Column(Modifier.padding(horizontal = gutter), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (body.permission) PermissionBlock(deniedAfterAsk, model)
                if (body.unsupported) StatusCard { StatusText(R.string.local_unsupported_body, MvTheme.colors.inkMuted) }
                if (body.failed) StatusCard { StatusText(R.string.local_failed_body, MvTheme.colors.ink) }
                if (body.scanningEmpty) ScanningText()
                if (body.readyEmpty) PlainStatus(R.string.local_empty_body)
            }
         }}
    }
    if (body.list) {
        val all = state.tracks
        val visible = all.take(ui.shown)
        // Antrean = SELURUH daftar lokal, bukan hanya yang tampil: ketuk baris ke-5 lalu "Berikutnya" tetap jalan.
        val queue = all.map { it.toTrack() }
        val isPlayingRow = nowPlaying.matcher(queue)
        items(visible.size, contentType = { "LocalFolderSection:items:135" }, key = { "local-${visible[it].id}" }) { index -> Box(mvItem()) {
            val item = visible[index]
            val cover by produceState<String?>(null, item.id) { value = model.coverOf(item.id) }
            val active = isPlayingRow(queue[index])
            MvTrackRow(
                title = item.title,
                artist = item.artistText,
                durationText = item.durationSeconds?.let { formatDuration(it.toDouble()) },
                onClick = { if (active && nowPlaying.isLive) nowPlaying.toggle() else playTracks(queue, index) },
                onLongClick = { onRowMenu(item) },
                active = active,
                savedIn = com.musicverse.app.ui.rememberTrackPlaylistLabel(remember(item) { item.toTrack() }),
                modifier = Modifier.padding(horizontal = (gutter - 8.dp).coerceAtLeast(0.dp)),
                cover = {
                    androidx.compose.foundation.layout.Box(Modifier.size(MvTheme.dims.coverRow)) {
                        MvCoverArt(size = MvTheme.dims.coverRow) { CoverImage(cover, item.id, allowLocal = true) }
                        if (active) NowPlayingCoverOverlay(nowPlaying.activity, Modifier.matchParentSize())
                    }
                },
            )
         }}
        val more = localMoreOf(all.size, ui.shown)
        if (more != null) {
            item(key = "local-more") { Box(mvItem()) {
                // Legacy: `btn-secondary mt-2 h-9 w-full px-4 text-sm` (36 dp, selebar penuh).
                Column(Modifier.padding(start = gutter, end = gutter, top = 8.dp)) {
                    MvButton(
                        stringResource(R.string.local_more, more.next, more.remaining),
                        onClick = { ui.shown += LOCAL_PAGE_SIZE },
                        modifier = Modifier.fillMaxWidth(),
                        variant = MvButtonVariant.Secondary,
                        minHeight = 36.dp,
                        horizontalPadding = 16.dp,
                    )
                }
             }}
        }
    }
}

@Composable
private fun LocalFolderHeader(
    state: LocalMediaState,
    expanded: Boolean,
    gutter: Dp,
    onRescan: () -> Unit,
    onToggle: () -> Unit,
) {
    val c = MvTheme.colors
    val summary =
        when (val s = localSummaryOf(state)) {
            is LocalSummary.Tracks ->
                stringResource(
                    if (s.updating) R.string.local_summary_tracks_updating else R.string.local_summary_tracks,
                    s.count,
                    formatBytes(s.bytes),
                )
            LocalSummary.NeedsPermission -> stringResource(R.string.local_summary_permission)
            LocalSummary.Unsupported -> stringResource(R.string.local_summary_unsupported)
            LocalSummary.Failed -> stringResource(R.string.local_summary_failed)
            LocalSummary.Scanning -> stringResource(R.string.local_summary_scanning)
            LocalSummary.Default -> stringResource(R.string.local_summary_default)
        }
    // Legacy: folder Lokal selalu pertama di `space-y-5` (tanpa jarak atas); `flex items-center gap-1` berisi tombol
    // `gap-2 rounded-md px-1 py-1` (ikon 20, judul text-lg bold 18/28 tanpa tracking, ringkasan text-xs, chevron 20) dan
    // tombol pindai ulang 44 dp (ikon 20, ink-muted). Isi menyusul `mt-1` (4 dp) hanya saat terbuka.
    val toggleSource = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().padding(start = gutter, end = gutter, bottom = if (expanded) 4.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .mvPressScale(toggleSource, pressedScale = 0.98f)
                .clip(MvTheme.shapes.row)
                .mvClickable(toggleSource, onClick = onToggle)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MvIcon(LibraryIcons.Smartphone, null, tint = c.accent, size = 20.dp)
            Column(Modifier.weight(1f)) {
                BasicText(
                    stringResource(R.string.local_title),
                    style = MvTheme.type.sectionTitle.copy(color = c.ink, fontSize = 18.sp, letterSpacing = 0.sp),
                    modifier = Modifier.semantics { heading() },
                )
                BasicText(summary, style = MvTheme.type.caption.copy(color = c.inkMuted))
            }
            MvIcon(
                MvIcons.ChevronRight,
                stringResource(if (expanded) R.string.local_collapse else R.string.local_expand),
                modifier = Modifier.rotate(com.musicverse.app.designsystem.mvAnimatedFloat(if (expanded) 90f else 0f, "local-chevron", durationMs = 240).value),
                tint = c.inkMuted,
                size = 20.dp,
            )
        }
        RescanButton(state.status, onClick = onRescan)
    }
}

/** Kartu status legacy: `rounded-lg bg-card px-4 py-3 text-sm`. */
@Composable
private fun StatusCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .mvSurface(MvSurfaceRole.Card, MvTheme.shapes.surface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        content = content,
    )
}

@Composable
private fun PermissionBlock(
    deniedAfterAsk: Boolean,
    model: LocalFolderModel,
) {
    StatusCard {
        StatusText(if (deniedAfterAsk) R.string.local_permission_denied_body else R.string.local_permission_body, MvTheme.colors.ink)
        Spacer(Modifier.height(8.dp))
        // Legacy: `btn-secondary mt-2 h-9 px-4` (36 dp, bukan 44).
        if (deniedAfterAsk) {
            MvButton(
                stringResource(R.string.local_open_settings),
                onClick = { model.openAppSettings() },
                variant = MvButtonVariant.Secondary,
                minHeight = 36.dp,
                horizontalPadding = 16.dp,
            )
        } else {
            MvButton(
                stringResource(R.string.local_permission_button),
                onClick = model::requestAccess,
                variant = MvButtonVariant.Secondary,
                minHeight = 36.dp,
                horizontalPadding = 16.dp,
            )
        }
    }
}

/** Teks status `text-sm` bobot normal (legacy tidak memakai medium di sini). */
@Composable
private fun StatusText(
    res: Int,
    color: androidx.compose.ui.graphics.Color,
) {
    BasicText(stringResource(res), style = MvTheme.type.body.copy(color = color))
}

/** Legacy `px-1 py-2 text-sm text-ink-muted` tanpa kartu. */
@Composable
private fun PlainStatus(res: Int) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        com.musicverse.app.designsystem.Bloub(com.musicverse.app.designsystem.BloubMood.Idle, size = 56.dp, body = MvTheme.colors.accent, eye = MvTheme.colors.bg, playful = true)
        StatusText(res, MvTheme.colors.inkMuted)
    }
}

/** Legacy: `flex items-center gap-2 px-1 py-2 text-sm text-ink-muted` dengan `Loader2 h-4 w-4`. */
@Composable
private fun ScanningText() {
    Row(
        Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvSpinner(color = MvTheme.colors.inkMuted, size = 16.dp)
        StatusText(R.string.local_scanning_body, MvTheme.colors.inkMuted)
    }
}

@Composable
private fun RescanButton(
    status: LocalScanStatus,
    onClick: () -> Unit,
) {
    val spinning = status == LocalScanStatus.Scanning
    val angle =
        if (spinning) {
            val transition = rememberInfiniteTransition(label = "local-rescan")
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart),
                label = "local-rescan-angle",
            ).value
        } else {
            0f
        }
    com.musicverse.app.designsystem.MvIconButton(
        LibraryIcons.Refresh,
        stringResource(R.string.local_rescan),
        onClick,
        modifier = Modifier.rotate(angle),
        enabled = localRescanEnabled(status),
        // Legacy: `icon-btn ... text-ink-muted` dengan `h-5 w-5`.
        iconSize = MvTheme.dims.icon,
    )
}
