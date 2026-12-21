@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.musicverse.app.ui.library

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.mvCombinedClickable
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.MvScrollProgressBar
import com.musicverse.app.designsystem.mvFadeUp
import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.mvParallax
import com.musicverse.app.designsystem.mvProgress
import com.musicverse.app.designsystem.mvScrollPx
import com.musicverse.app.ui.search.ArtistFollowButton
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.track.formatDuration
import com.musicverse.shared.library.SelectionState
import com.musicverse.shared.sync.RemoteTrack
import com.musicverse.shared.sync.formatTotalTime
import com.musicverse.shared.sync.summarize

/**
 * Detail playlist/album/artis/podcast remote (Spotify & YouTube Music). Urutan: bilah atas (kembali + layanan), sampul
 * 200 dp sebagai fokus, judul, "N lagu • durasi", sumber, status sinkron (lima keadaan + waktu terakhir), tombol
 * Sync again / Tambah ke Pustaka (+ Ikuti untuk artis), pemeriksaan audio ringkas, lalu daftar lagu.
 * Pemutaran dari layar ini belum ada (daftar untuk dilihat/ditambahkan ke Pustaka); lagu belum punya menu tindakan.
 */
@Composable
internal fun RemotePlaylistDetail(
    open: RemoteOpen,
    providerName: String,
    contentPadding: PaddingValues,
    gutter: Dp,
    message: String?,
    failDetail: String?,
    availability: (@Composable () -> Unit)?,
    onBack: () -> Unit,
    onConsumeMessage: () -> Unit,
    onConnect: () -> Unit,
    onRetry: () -> Unit,
    onAdd: () -> Unit,
    artist: Artist? = null,
    following: Boolean = false,
    onToggleFollow: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** True bila pemeriksaan audio menemukan lagu yang tidak ada / belum bisa diperiksa: status jadi "Perlu diperiksa". */
    needsAttention: Boolean = false,
    /** Mode pilih lagu (kunci = indeks lagu di daftar). */
    selection: SelectionState<Int> = SelectionState(),
    onSelectionChange: (SelectionState<Int>) -> Unit = {},
    /** Masukkan SEMUA lagu ke playlist yang sudah ada (membuka pemilih playlist). */
    onAddAllToPlaylist: () -> Unit = {},
    /** Masukkan lagu yang DIPILIH ke playlist yang sudah ada. */
    onAddSelectedToPlaylist: () -> Unit = {},
) {
    val c = MvTheme.colors
    val loaded = (open.tracks as? RemoteLoad.Ready)?.value
    val summary = loaded?.let(::summarize)
    val count = summary?.songCount ?: open.ref.trackCount
    val subtitle =
        when {
            loaded != null && loaded.isEmpty() -> stringResource(R.string.remote_tracks_empty)
            count != null ->
                listOfNotNull(
                    stringResource(R.string.remote_songs, count),
                    summary?.totalSeconds?.let(::formatTotalTime),
                ).joinToString(" \u2022 ")
            else -> ""
        }
    val mosaic =
        remember(loaded) {
            loaded.orEmpty().mapNotNull { it.track.coverUrl?.takeIf { u -> u.isNotBlank() } }.distinct().take(4)
        }
    val state = remoteSyncState(open, needsAttention)
    val lastSynced =
        remember(open.syncedAtMs) {
            open.syncedAtMs?.let {
                DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
            }
        }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    Box(modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding =
            PaddingValues(
                top = contentPadding.calculateTopPadding() + 4.dp,
                bottom = contentPadding.calculateBottomPadding() + 32.dp,
            ),
    ) {
        stickyHeader(key = "top") { RemoteTopBar(providerName, gutter, onBack) }
        item(key = "hero") {
            Column(Modifier.fillMaxWidth().padding(horizontal = gutter).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().mvParallax({ listState.mvScrollPx() }).mvIn(0), contentAlignment = Alignment.Center) {
                    RemoteArtwork(
                        url = open.ref.coverUrl,
                        seed = open.ref.id,
                        size = RemoteHeroArtwork,
                        shape = if (open.isArtist) androidx.compose.foundation.shape.CircleShape else MvTheme.shapes.rowLarge,
                        mosaic = mosaic,
                    )
                }
                Spacer(Modifier.height(14.dp))
                BasicText(
                    open.ref.name,
                    style = MvTheme.type.pageTitle.copy(color = c.ink),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.mvIn(1).semantics { heading() },
                )
                if (subtitle.isNotEmpty()) {
                    BasicText(subtitle, style = MvTheme.type.body.copy(color = c.inkMuted), modifier = Modifier.mvIn(2))
                }
                BasicText(
                    stringResource(R.string.remote_source_from, providerName),
                    style = MvTheme.type.caption.copy(color = c.inkFaint),
                    modifier = Modifier.mvIn(2),
                )
            }
        }
        if (open.tracks is RemoteLoad.Ready) {
            item(key = "status") {
                RemoteSyncStatus(state, lastSynced, Modifier.fillMaxWidth().padding(horizontal = gutter).padding(top = 18.dp))
            }
            item(key = "actions") {
                // Artis: selalu "Tambah ke Pustaka" (membuka pemilih playlist), tidak pernah "Sinkron ulang".
                val synced = open.inLibrary && !open.isArtist && !open.isAlbum
                val label =
                    when {
                        open.adding -> stringResource(R.string.remote_status_syncing)
                        synced -> stringResource(R.string.remote_sync_again)
                        else -> stringResource(R.string.remote_add_to_library)
                    }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = gutter).padding(top = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MvButton(
                        text = label,
                        onClick = onAdd,
                        enabled = !open.adding && (open.tracks as RemoteLoad.Ready).value.isNotEmpty(),
                        loading = open.adding,
                        modifier = Modifier.weight(1f),
                        leadingIcon = if (synced) LibraryIcons.Refresh else LibraryIcons.Plus,
                    )
                    // Seperti halaman artis Spotify: tombol Ikuti di baris aksi yang sama.
                    if (open.isArtist && artist != null) ArtistFollowButton(artist, following, onToggleFollow)
                }
            }
            item(key = "together-suggest") {
                // Tamu di room Dengar bareng: sarankan seluruh playlist ini ke antrean host (hanya tampil bagi tamu).
                val remoteTracks = (open.tracks as RemoteLoad.Ready).value.map { it.track }
                Box(Modifier.padding(horizontal = gutter)) {
                    com.musicverse.app.ui.together.TogetherSuggestAction(remoteTracks, open.ref.name) {}
                }
            }
            item(key = "pick-actions") {
                val total = (open.tracks as RemoteLoad.Ready).value.size
                if (selection.active) {
                    RemoteSelectionBar(
                        count = selection.count,
                        total = total,
                        onSelectAll = { onSelectionChange(selection.selectAll(List(total) { it })) },
                        onClear = { onSelectionChange(SelectionState<Int>().enter()) },
                        onCancel = { onSelectionChange(selection.exit()) },
                        onAdd = onAddSelectedToPlaylist,
                        modifier = Modifier.padding(horizontal = gutter).padding(top = 10.dp),
                    )
                } else if (total > 0) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = gutter).padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MvButton(
                            text = stringResource(R.string.mypl_select_tracks),
                            onClick = { onSelectionChange(selection.enter()) },
                            modifier = Modifier.weight(1f),
                            variant = MvButtonVariant.Secondary,
                            leadingIcon = LibraryIcons.ListChecks,
                            enabled = !open.adding,
                        )
                        // Artis & Album: tombol utama di atas sudah membuka pemilih playlist, jadi tidak diulang di sini.
                        if (!open.isArtist && !open.isAlbum) {
                            MvButton(
                                text = stringResource(R.string.remote_add_to_playlist),
                                onClick = onAddAllToPlaylist,
                                modifier = Modifier.weight(1f),
                                variant = MvButtonVariant.Secondary,
                                leadingIcon = MvIcons.ListMusic,
                                enabled = !open.adding,
                            )
                        }
                    }
                }
            }
        }
        message?.let { m ->
            item(key = "msg") { Box(Modifier.padding(top = 14.dp)) { RemoteNotice(m, gutter, onConsumeMessage, isError = open.syncFailed) } }
        }
        if (availability != null) item(key = "availability") { Box(Modifier.padding(top = 14.dp)) { availability() } }
        when (val t = open.tracks) {
            RemoteLoad.Loading -> item(key = "state") { RemoteSkeletonRows(gutter, round = false) }
            RemoteLoad.NeedsLogin ->
                item(key = "state") {
                    RemoteMessageBlock(MvIcons.Music, stringResource(R.string.remote_needs_login), gutter, actionLabel = stringResource(R.string.settings_account_connect), onAction = onConnect)
                }
            RemoteLoad.Network ->
                item(key = "state") {
                    RemoteMessageBlock(LibraryIcons.AlertCircle, stringResource(R.string.remote_msg_network), gutter, actionLabel = stringResource(R.string.remote_retry), onAction = onRetry, tint = c.danger)
                }
            RemoteLoad.Failed ->
                item(key = "state") {
                    RemoteMessageBlock(
                        LibraryIcons.AlertCircle,
                        stringResource(R.string.remote_msg_failed),
                        gutter,
                        detail = failDetail?.let { stringResource(R.string.remote_error_code, it) },
                        actionLabel = stringResource(R.string.remote_retry),
                        onAction = onRetry,
                        tint = c.danger,
                    )
                }
            is RemoteLoad.Ready -> {
                if (t.value.isNotEmpty()) {
                    item(key = "divider") { Box(Modifier.padding(top = 18.dp, bottom = 6.dp).fillMaxWidth().height(1.dp).background(c.line)) }
                }
                items(t.value.size, contentType = { "RemotePlaylistDetail:items:248" }, key = { "t-$it" }) { i ->
                    RemoteTrackLine(
                        item = t.value[i],
                        gutter = gutter,
                        index = i,
                        selecting = selection.active,
                        selected = selection.isSelected(i),
                        onClick = { if (selection.active) onSelectionChange(selection.toggle(i)) },
                        onLongClick = { onSelectionChange(selection.longPress(i)) },
                    )
                }
            }
        }
    }
    // Gaya 8 (progress bar): garis tipis sejauh mana daftar sudah digulir.
    MvScrollProgressBar(
        progress = { listState.mvProgress() },
        color = c.accent,
        modifier = Modifier.align(Alignment.TopStart).padding(top = contentPadding.calculateTopPadding()),
    )
    }
}

/** Baris lagu: sampul 48 dp (+ lencana bila sudah ada di MusicVerse), judul, "artis • durasi", dan nama playlist tempatnya tersimpan. */
@Composable
private fun RemoteTrackLine(
    item: RemoteTrack,
    gutter: Dp,
    index: Int,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val c = MvTheme.colors
    val t = item.track
    val info = listOfNotNull(t.artistText.takeIf { it.isNotBlank() }, t.durationSeconds?.let { formatDuration(it.toDouble()) }).joinToString(" \u2022 ")
    // "Sudah ada di <playlist>": lagu yang sudah tersimpan di Playlist saya, Koleksi, Lagu Disukai, atau Unduhan
    // (pencocokan lewat ID/tautan, cadangannya judul + artis). Nama playlist tetap tampil (satu baris kecil beraksen).
    val savedIn = com.musicverse.app.ui.rememberSavedAnywhereLabel(t)
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .mvFadeUp()
            .mvIn(index)
            .then(if (selecting && selected) Modifier.background(c.accent.copy(alpha = 0.10f)) else Modifier)
            .mvCombinedClickable(source, onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = gutter, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Box(
                Modifier
                    .size(24.dp)
                    .clip(MvTheme.shapes.control)
                    .then(if (selected) Modifier.background(c.accent, MvTheme.shapes.control) else Modifier.border(2.dp, c.inkMuted, MvTheme.shapes.control)),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) MvIcon(LibraryIcons.Check, contentDescription = null, tint = c.onAccent, size = 16.dp)
            }
        }
        RemoteArtwork(
            url = t.coverUrl,
            seed = item.providerId,
            size = MvTheme.dims.coverRow,
            shape = MvTheme.shapes.row,
            savedDescription = savedIn?.let { stringResource(R.string.remote_status_in_library) },
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            BasicText(t.title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(info, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (savedIn != null) com.musicverse.app.designsystem.MvSavedInLine(savedIn)
        }
    }
}

/** Bilah mode pilih lagu remote: ✕ keluar, "N dipilih", pilih semua / batal pilih, dan "Tambah ke playlist" (aktif bila ada yang dipilih). */
@Composable
private fun RemoteSelectionBar(
    count: Int,
    total: Int,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onCancel: () -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    val allSelected = total > 0 && count >= total
    SelectionBarRow(modifier) {
        MvIconButton(MvIcons.Close, stringResource(R.string.selbar_done), onCancel, boxSize = SelectionIconBox)
        BasicText(
            if (count == 0) stringResource(R.string.selbar_none) else stringResource(R.string.selbar_count, count),
            style = MvTheme.type.bodyMedium.copy(color = c.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 4.dp),
        )
        MvIconButton(
            LibraryIcons.ListChecks,
            stringResource(if (allSelected) R.string.selbar_clear else R.string.selbar_all),
            onClick = if (allSelected) onClear else onSelectAll,
            tint = if (allSelected) c.accent else c.inkMuted,
            boxSize = SelectionIconBox,
        )
        MvButton(
            text = stringResource(R.string.remote_add_to_playlist),
            onClick = onAdd,
            enabled = count > 0,
            leadingIcon = MvIcons.ListMusic,
            minHeight = SelectionIconBox,
            horizontalPadding = 14.dp,
        )
    }
}
