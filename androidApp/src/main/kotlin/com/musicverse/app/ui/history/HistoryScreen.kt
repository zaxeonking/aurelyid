@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.musicverse.app.ui.history

import com.musicverse.app.designsystem.collectAsStateCached
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import com.musicverse.app.designsystem.MvPresence
import com.musicverse.app.designsystem.MvTopNotice
import com.musicverse.app.designsystem.mvItem
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.LocalMvOverlays
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvEmptyState
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSectionHeader
import com.musicverse.app.designsystem.MvSheetAction
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.MvTrackRow
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.shell.MvBackGlass
import com.musicverse.app.shell.titleRes
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.app.ui.library.LibraryIcons
import com.musicverse.app.ui.library.NoticeBar
import com.musicverse.app.ui.library.PlaylistPickerModel
import com.musicverse.app.ui.library.rememberPlaylistSheets
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.history.HistoryDay
import com.musicverse.shared.history.HistoryStats
import com.musicverse.app.ui.image.ListenerTitleChip
import com.musicverse.app.MusicVerseApp
import kotlinx.coroutines.flow.flowOf
import com.musicverse.shared.history.computeHistoryStats
import com.musicverse.shared.history.groupHistoryByDay
import com.musicverse.shared.library.LibraryNotice
import com.musicverse.shared.navigation.AppRoute
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Aksi yang dibutuhkan halaman Riwayat dari shell/pemutar. */
class HistoryActions(
    val up: () -> Unit,
    val navigate: (AppRoute) -> Unit,
    val playTracks: (List<Track>, Int) -> Unit,
    val startRadio: (Track) -> Unit,
)

private sealed interface HistoryItem {
    data object Header : HistoryItem

    data object Stats : HistoryItem

    data class DayHeader(val day: HistoryDay) : HistoryItem

    data class Row(val entry: PlayLogEntry) : HistoryItem
}

/**
 * Riwayat (legacy `HistoryPage`; PAR-HIS-02/03): judul + jumlah putaran, tombol "Rangkuman", kartu Statistik (lagu dan
 * artis terbanyak), lalu daftar dikelompokkan per label tanggal. Ketuk baris atau tombol putar = putar lagu itu; TAHAN
 * LAMA = menu lagu (termasuk "Hapus dari riwayat"). "Hapus seluruh riwayat" langsung tanpa konfirmasi/Urungkan (D3).
 */
@Composable
fun HistoryScreen(
    model: HistoryModel,
    picker: PlaylistPickerModel,
    contentPadding: PaddingValues,
    actions: HistoryActions,
    modifier: Modifier = Modifier,
) {
    val gutter = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val listState = remember { LazyListState() }
    val log by model.entries.collectAsStateCached("history.entries", emptyList())
    val posted by model.notice.collectAsState()

    val stats = remember(log) { computeHistoryStats(log) }
    // Gelar sama persis dengan kartu identitas: jumlah lagu unik di semua playlist.
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as? MusicVerseApp
    val listsFlow = remember(app) { app?.userPlaylistRepository?.playlistsShared ?: flowOf(emptyList()) }
    val lists by listsFlow.collectAsState(emptyList())
    val songCount = remember(lists) { lists.flatMap { it.tracks }.distinctBy { it.id }.size }
    val days =
        remember(log) {
            val zone = TimeZone.getDefault()
            groupHistoryByDay(log, System.currentTimeMillis()) { t -> zone.getOffset(t).toLong() }
        }
    val items =
        remember(log, days) {
            buildList<HistoryItem> {
                add(HistoryItem.Header)
                if (log.isNotEmpty()) add(HistoryItem.Stats)
                for (d in days) {
                    add(HistoryItem.DayHeader(d))
                    d.entries.forEach { add(HistoryItem.Row(it)) }
                }
            }
        }

    val sheets = rememberPlaylistSheets(picker, model::notify)
    val overlays = LocalMvOverlays.current
    val menuTitle = stringResource(R.string.menu_options_for, "").trim()
    val openMenu: (PlayLogEntry) -> Unit =
        remember(overlays, menuTitle, model, sheets, actions) {
            { entry ->
                overlays.showSheet(menuTitle) { dismiss ->
                    HistoryMenuContent(entry, model, sheets, actions, dismiss)
                }
            }
        }
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFormat =
        remember {
            // dayIndex * 86.400.000 = tengah malam lokal bila diformat di UTC.
            SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("UTC") }
        }
    val dayLabel: @Composable (HistoryDay) -> String = { d ->
        when (d.daysAgo) {
            null -> stringResource(R.string.history_day_undated)
            0 -> stringResource(R.string.history_day_today)
            1 -> stringResource(R.string.history_day_yesterday)
            else -> dateFormat.format(Date(d.dayIndex * 86_400_000L))
        }
    }

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 72.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Tombol kembali menempel di atas saat daftar digulir (+4 dp = jarak 12 dp antar anak kepala yang dulu).
            stickyHeader(key = "back") {
                MvBackGlass(
                    label = stringResource(AppRoute.Library.titleRes()),
                    onClick = actions.up,
                    modifier = Modifier.padding(horizontal = gutter).padding(top = 8.dp, bottom = 4.dp),
                )
            }
            itemsIndexed(
                items,
                contentType = { _, item -> item::class },
                key = { i, item ->
                    when (item) {
                        HistoryItem.Header -> "header"
                        HistoryItem.Stats -> "stats"
                        is HistoryItem.DayHeader -> "d-" + item.day.dayIndex + "-" + item.day.daysAgo
                        is HistoryItem.Row -> "r-$i-" + item.entry.at + "-" + item.entry.track.id.value
                    }
                },
            ) { _, item -> Box(mvItem()) {
                when (item) {
                    HistoryItem.Header ->
                        HistoryHeader(
                            gutter = gutter,
                            total = log.size,
                            songs = songCount,
                            plays = log.size,
                            onUp = actions.up,
                            onRecap = { actions.navigate(AppRoute.Recap) },
                            onClear = model::clearAll,
                        )
                    HistoryItem.Stats -> StatsSection(stats, gutter)
                    is HistoryItem.DayHeader ->
                        MvSectionHeader(
                            dayLabel(item.day),
                            Modifier.padding(horizontal = gutter).padding(top = 12.dp),
                        )
                    is HistoryItem.Row ->
                        MvTrackRow(
                            title = item.entry.track.title,
                            artist = item.entry.track.artistText,
                            onClick = { actions.playTracks(listOf(item.entry.track), 0) },
                            onLongClick = { openMenu(item.entry) },
                            savedIn = com.musicverse.app.ui.rememberTrackPlaylistLabel(item.entry.track),
                            modifier = Modifier.padding(horizontal = gutter),
                            cover = {
                                MvCoverArt(size = MvTheme.dims.coverRow) {
                                    CoverImage(item.entry.track.coverUrl, item.entry.track.id.value, title = item.entry.track.title, artist = item.entry.track.artistText)
                                }
                            },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (item.entry.at > 0L) {
                                        BasicText(
                                            timeFormat.format(Date(item.entry.at)),
                                            style = MvTheme.type.caption.copy(color = MvTheme.colors.inkMuted),
                                        )
                                    }
                                    MvIconButton(
                                        icon = LibraryIcons.PlayFilled,
                                        contentDescription = stringResource(R.string.history_play, item.entry.track.title),
                                        onClick = { actions.playTracks(listOf(item.entry.track), 0) },
                                        iconSize = 20.dp,
                                    )
                                }
                            },
                        )
                }
             }}
            if (log.isEmpty()) {
                item(key = "empty") { Box(mvItem()) {
                    MvEmptyState(
                        MvIcons.Music,
                        stringResource(R.string.history_empty),
                        Modifier.padding(horizontal = gutter),
                        description = stringResource(R.string.history_empty_hint),
                    )
                 }}
            }
        }

        MvTopNotice(posted, onDismiss = model::dismissNotice) { p ->
            NoticeBar(
                posted = p,
                onUndo = {},
                onDismiss = model::dismissNotice,
            )
        }
    }
}

@Composable
private fun HistoryHeader(
    gutter: androidx.compose.ui.unit.Dp,
    total: Int,
    songs: Int,
    plays: Int,
    onUp: () -> Unit,
    onRecap: () -> Unit,
    onClear: () -> Unit,
) {
    val c = MvTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = gutter),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BasicText(
                stringResource(R.string.nav_history),
                style = MvTheme.type.pageTitle.copy(color = c.ink),
                modifier = Modifier.semantics { heading() },
            )
            BasicText(
                if (total == 0) stringResource(R.string.history_sub_none) else stringResource(R.string.history_sub_count, total),
                style = MvTheme.type.body.copy(color = c.inkMuted),
            )
        }
        com.musicverse.app.ui.image.TitleHistoryCard(songs, plays)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            MvButton(
                text = stringResource(R.string.history_recap),
                onClick = onRecap,
                variant = MvButtonVariant.Secondary,
            )
            if (total > 0) {
                // D3: tanpa konfirmasi dan tanpa Urungkan (sama dengan legacy).
                val clearSource = remember { MutableInteractionSource() }
                BasicText(
                    stringResource(R.string.history_clear_all),
                    style = MvTheme.type.bodyMedium.copy(color = c.danger),
                    modifier =
                        Modifier
                            .mvPressScale(clearSource, pressedScale = 0.94f)
                            .clip(MvTheme.shapes.control)
                            .mvClickable(clearSource, onClick = onClear)
                            .defaultMinSize(minHeight = 40.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun StatsSection(
    stats: HistoryStats,
    gutter: androidx.compose.ui.unit.Dp,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = gutter),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MvSectionHeader(stringResource(R.string.history_stats))
        StatCard(
            title = stringResource(R.string.history_top_tracks),
            rows = stats.topTracks.map { it.track.title to it.count },
        )
        StatCard(
            title = stringResource(R.string.history_top_artists),
            rows = stats.topArtists.map { it.name to it.count },
        )
    }
}

@Composable
private fun StatCard(
    title: String,
    rows: List<Pair<String, Int>>,
) {
    val c = MvTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MvTheme.shapes.card)
            .mvSurface(MvSurfaceRole.Card, MvTheme.shapes.card)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BasicText(title, style = MvTheme.type.bodyMedium.copy(color = c.ink), modifier = Modifier.semantics { heading() })
        rows.forEachIndexed { i, (name, count) ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("${i + 1}", style = MvTheme.type.caption.copy(color = c.inkFaint), modifier = Modifier.defaultMinSize(minWidth = 16.dp))
                BasicText(
                    name,
                    style = MvTheme.type.body.copy(color = c.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                BasicText(stringResource(R.string.history_times, count), style = MvTheme.type.caption.copy(color = c.inkMuted))
            }
        }
    }
}

@Composable
private fun HistoryMenuContent(
    entry: PlayLogEntry,
    model: HistoryModel,
    sheets: com.musicverse.app.ui.library.PlaylistSheets,
    actions: HistoryActions,
    dismiss: () -> Unit,
) {
    val c = MvTheme.colors
    val track = entry.track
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
        MvSheetAction(
            label = stringResource(R.string.menu_play_now),
            icon = MvIcons.Play,
            onClick = {
                actions.playTracks(listOf(track), 0)
                dismiss()
            },
        )
        MvSheetAction(
            label = stringResource(R.string.menu_save_to_mine),
            icon = LibraryIcons.FolderPlus,
            onClick = {
                dismiss()
                sheets.addTo(listOf(track))
            },
        )
        MvSheetAction(
            label = stringResource(R.string.menu_radio),
            hint = stringResource(R.string.menu_radio_hint),
            icon = com.musicverse.app.ui.player.PlayerIcons.Radio,
            onClick = {
                actions.startRadio(track)
                model.notify(LibraryNotice.RadioStarted)
                dismiss()
            },
        )
        MvSheetAction(
            label = stringResource(R.string.history_menu_remove),
            hint = stringResource(R.string.history_menu_remove_hint),
            icon = MvIcons.Trash,
            danger = true,
            onClick = {
                model.remove(entry)
                dismiss()
            },
        )
    }
}
