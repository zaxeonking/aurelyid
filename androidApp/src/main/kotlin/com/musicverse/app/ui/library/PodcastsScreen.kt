@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.musicverse.app.ui.library

import com.musicverse.app.designsystem.collectAsStateCached
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.LocalMvOverlays
import com.musicverse.app.shell.MvBackGlass
import com.musicverse.app.designsystem.MvEmptyState
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSheetAction
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.MvTopNotice
import com.musicverse.app.designsystem.mvItem
import com.musicverse.app.designsystem.mvPlace
import com.musicverse.shared.domain.playlist.TransferMode
import com.musicverse.shared.domain.playlist.withTracks
import com.musicverse.shared.domain.playlist.isBuiltInPlaylistId
import com.musicverse.shared.library.podcastSummariesOnly
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.app.shell.titleRes

/**
 * Podcasts: tempat khusus podcast, terpisah dari daftar Playlist di Pustaka (chip "Podcasts" di sebelah "Artists & Albums").
 * Isinya playlist buatan yang ditandai podcast: lewat menu kartu playlist > "Pindahkan ke Podcast", atau otomatis saat
 * podcast dari akun YouTube Music ditambah ke Pustaka. Ketuk = buka (halaman playlist yang sama: putar, acak, unduh, dst.);
 * tahan lama = menu seperti kartu playlist (kata playlist jadi podcast), tanpa pindah balik ke Playlist. Podcast tidak berubah menjadi apa pun selain letaknya.
 */
@Composable
fun PodcastsScreen(
    model: LibraryModel,
    picker: PlaylistPickerModel,
    contentPadding: PaddingValues,
    navigate: (AppRoute) -> Unit,
    up: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gutter = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    LaunchedEffect(Unit) { model.start() }
    val mine by model.mineSummaries.collectAsStateCached("podcasts.mine", emptyList())
    val ids by model.podcastIds.collectAsState()
    val posted by model.notice.collectAsState()
    // "Liked Podcasts" (bawaan, selalu paling atas, terkunci) + podcast yang ditandai pengguna.
    val podcasts = remember(mine, ids) { mine.podcastSummariesOnly(ids) }
    val userPodcasts = remember(podcasts) { podcasts.filterNot { isBuiltInPlaylistId(it.id) } }

    val overlays = LocalMvOverlays.current
    val context = LocalContext.current
    val sheets = rememberPlaylistSheets(picker, model::notify)
    val openMenu: (com.musicverse.shared.domain.playlist.UserPlaylistSummary) -> Unit = { p ->
        overlays.showSheet(context.getString(R.string.pcmenu_options_for, p.name)) { dismiss ->
            PodcastMenu(p, model, sheets, navigate, dismiss)
        }
    }

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 72.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Tombol kembali ke Pustaka, menempel di atas saat daftar digulir (sama seperti Riwayat).
            stickyHeader(key = "back") {
                MvBackGlass(
                    label = stringResource(AppRoute.Library.titleRes()),
                    onClick = up,
                    modifier = Modifier.padding(horizontal = gutter).padding(top = 8.dp, bottom = 4.dp),
                )
            }
            item(key = "h-podcasts") {
                Box(mvItem()) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = gutter).padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        BasicText(
                            stringResource(R.string.nav_podcasts),
                            style = MvTheme.type.pageTitle.copy(color = MvTheme.colors.ink),
                            modifier = Modifier.semantics { heading() },
                        )
                        BasicText(
                            if (userPodcasts.isEmpty()) {
                                stringResource(R.string.podcasts_sub_none)
                            } else {
                                stringResource(R.string.podcasts_sub_count, userPodcasts.size)
                            },
                            style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                        )
                    }
                }
            }
            items(podcasts, contentType = { "PodcastsScreen:items:121" }, key = { "p-" + it.id }) { p ->
                Box(mvPlace()) {
                    ListItem(
                        title = p.name,
                        subtitle = trackCountText(p.trackCount),
                        cover = com.musicverse.app.ui.image.firstSafeCover(p.covers),
                        seed = p.id,
                        selected = false,
                        gutter = gutter,
                        transformKey = "playlist-${p.id}",
                        onClick = { navigate(AppRoute.MyPlaylist(p.id)) },
                        onLongClick = { openMenu(p) },
                    )
                }
            }
            if (userPodcasts.isEmpty()) {
                item(key = "e-podcasts") {
                    Box(mvItem()) {
                        MvEmptyState(
                            MvIcons.Music,
                            stringResource(R.string.podcasts_empty_title),
                            Modifier.padding(horizontal = gutter),
                            description = stringResource(R.string.podcasts_empty_hint),
                        )
                    }
                }
            }
        }

        MvTopNotice(posted, onDismiss = model::dismissNotice) { n ->
            NoticeBar(
                posted = n,
                onUndo = {},
                onDismiss = model::dismissNotice,
            )
        }
    }
}

@Composable
private fun trackCountText(n: Int): String =
    if (n == 0) stringResource(R.string.library_count_empty) else stringResource(R.string.podcasts_episode_count, n)

/**
 * Menu tahan-lama kartu podcast: sama dengan menu kartu playlist ([rememberPlaylistCardMenu]) tetapi semua kata "playlist"
 * jadi "podcast" dan TANPA "Pindahkan ke/kembali ke Playlist". "Liked Podcasts" (bawaan) hanya punya buka, salin, dan pindahkan.
 */
@Composable
private fun PodcastMenu(
    playlist: com.musicverse.shared.domain.playlist.UserPlaylistSummary,
    model: LibraryModel,
    sheets: PlaylistSheets,
    navigate: (AppRoute) -> Unit,
    dismiss: () -> Unit,
) {
    val builtIn = isBuiltInPlaylistId(playlist.id)
    val count = playlist.trackCount
    // Isi lagu hanya dimuat saat menu dibuka (untuk salin/pindah semua), bukan ikut daftar.
    val tracks by androidx.compose.runtime.produceState(emptyList<com.musicverse.shared.domain.track.Track>(), playlist.id) { value = model.playlistTracks(playlist.id) }
    var mode by remember { mutableStateOf(MenuMode.Menu) }
    androidx.activity.compose.BackHandler(enabled = mode != MenuMode.Menu) { mode = MenuMode.Menu }
    Column(Modifier.fillMaxWidth()) {
        MenuHeader(
            title = playlist.name,
            subtitle = if (count == 0) stringResource(R.string.plmenu_count_empty) else trackCountText(count),
            cover = com.musicverse.app.ui.image.firstSafeCover(playlist.covers),
            seed = playlist.id,
        )
        when (mode) {
            MenuMode.Rename ->
                RenameField(
                    initial = playlist.name,
                    onCancel = { mode = MenuMode.Menu },
                    onSave = { name, onError ->
                        model.rename(playlist.id, name) { notice -> if (notice == null) dismiss() else onError(notice) }
                    },
                )
            MenuMode.Delete ->
                Confirm(
                    question = stringResource(R.string.pcmenu_delete_q),
                    body =
                        if (count == 0) {
                            stringResource(R.string.pcmenu_delete_body_empty)
                        } else {
                            stringResource(R.string.pcmenu_delete_body, count)
                        },
                    confirmLabel = stringResource(R.string.plmenu_confirm_delete),
                    onCancel = { mode = MenuMode.Menu },
                    onConfirm = {
                        model.deleteEntries(emptyList(), listOf(playlist.id))
                        dismiss()
                    },
                )
            MenuMode.Menu -> {
                MvSheetAction(
                    label = stringResource(R.string.pcmenu_open),
                    icon = MvIcons.Play,
                    onClick = {
                        dismiss()
                        navigate(AppRoute.MyPlaylist(playlist.id))
                    },
                )
                if (!builtIn) {
                    val pin =
                        com.musicverse.app.ui.rememberLinkPin(
                            com.musicverse.shared.home.PinnedLink(
                                com.musicverse.shared.home.LinkKind.Mine,
                                playlist.id,
                                playlist.name,
                                null,
                                com.musicverse.app.ui.image.firstSafeCover(playlist.covers),
                            ),
                        )
                    if (pin != null) {
                        MvSheetAction(
                            label = stringResource(if (pin.pinned) R.string.menu_speed_dial_unpin else R.string.menu_speed_dial_pin),
                            icon = MvIcons.Pin,
                            onClick = {
                                pin.toggle()
                                dismiss()
                            },
                        )
                    }
                    MvSheetAction(label = stringResource(R.string.plmenu_rename), icon = LibraryIcons.Pencil, onClick = { mode = MenuMode.Rename })
                    MvSheetAction(
                        label = stringResource(if (playlist.pinned) R.string.plmenu_unpin else R.string.plmenu_pin),
                        hint = stringResource(R.string.pcmenu_pin_hint),
                        icon = LibraryIcons.Pin,
                        onClick = {
                            model.setPinned(playlist.id, !playlist.pinned)
                            dismiss()
                        },
                    )
                }
                MvSheetAction(
                    label = stringResource(R.string.pcmenu_copy_all),
                    hint = stringResource(R.string.pcmenu_copy_all_hint),
                    icon = LibraryIcons.Copy,
                    enabled = count > 0,
                    onClick = {
                        dismiss()
                        sheets.transfer(playlist.withTracks(tracks), null, TransferMode.Copy)
                    },
                )
                MvSheetAction(
                    label = stringResource(R.string.pcmenu_move_all),
                    hint = stringResource(R.string.pcmenu_move_all_hint),
                    icon = LibraryIcons.Transfer,
                    enabled = count > 0,
                    onClick = {
                        dismiss()
                        sheets.transfer(playlist.withTracks(tracks), null, TransferMode.Move)
                    },
                )
                if (!builtIn) {
                    MvSheetAction(
                        label = stringResource(R.string.pcmenu_delete),
                        hint = stringResource(R.string.pcmenu_delete_hint),
                        icon = MvIcons.Trash,
                        danger = true,
                        onClick = { mode = MenuMode.Delete },
                    )
                }
            }
        }
    }
}
