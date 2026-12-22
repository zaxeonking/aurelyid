package id.my.aurely.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.LocalMvOverlays
import id.my.aurely.app.designsystem.MvButton
import id.my.aurely.app.designsystem.MvButtonVariant
import id.my.aurely.app.designsystem.MvCoverArt
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvSheetAction
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.app.ui.image.CoverImage
import id.my.aurely.shared.domain.playlist.MAX_USER_PLAYLIST_NAME
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.TransferMode
import id.my.aurely.shared.domain.playlist.withTracks
import id.my.aurely.shared.library.LibraryEntry
import id.my.aurely.shared.library.LibraryNotice
import id.my.aurely.shared.navigation.AppRoute

/**
 * Menu kecil satu kartu di daftar Playlist Pustaka (legacy `PlaylistMenuSheet` / `SavedPlaylistMenuSheet`), dibuka
 * dengan TAHAN LAMA pada kartu. Playlist buatan: buka, ganti nama, sematkan, salin/pindahkan semua lagu, hapus
 * (dengan konfirmasi). Playlist tersimpan: buka, hapus dari Koleksi (dengan konfirmasi). "Lagu Disukai" hanya
 * punya buka dan salin/pindahkan semua. Ganti nama memakai kolom di dalam sheet; galatnya tampil di sheet.
 */
@Composable
fun rememberPlaylistCardMenu(
    model: LibraryModel,
    sheets: PlaylistSheets,
    actions: LibraryActions,
): (LibraryEntry) -> Unit {
    val overlays = LocalMvOverlays.current
    val context = LocalContext.current
    return remember(overlays, model, sheets, actions, context) {
        { entry ->
            overlays.showSheet(context.getString(R.string.plmenu_options_for, entry.title)) { dismiss ->
                when (entry) {
                    is LibraryEntry.Mine -> MineMenu(entry.playlist, model, sheets, actions, dismiss)
                    is LibraryEntry.Saved -> SavedMenu(entry.saved, model, actions, dismiss)
                }
            }
        }
    }
}

internal enum class MenuMode { Menu, Rename, Delete }

@Composable
internal fun MenuHeader(
    title: String,
    subtitle: String,
    cover: String?,
    seed: String,
) {
    val c = MvTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvCoverArt(size = MvTheme.dims.coverRow) { CoverImage(cover, seed) }
        Column(Modifier.weight(1f)) {
            BasicText(title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(subtitle, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun Confirm(
    question: String,
    body: String,
    confirmLabel: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val c = MvTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(question, style = MvTheme.type.bodyMedium.copy(color = c.ink))
        BasicText(body, style = MvTheme.type.caption.copy(color = c.inkMuted))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MvButton(stringResource(R.string.plmenu_cancel), onClick = onCancel, variant = MvButtonVariant.Secondary)
            MvButton(confirmLabel, onClick = onConfirm, variant = MvButtonVariant.Danger)
        }
    }
}

@Composable
private fun MineMenu(
    playlist: id.my.aurely.shared.domain.playlist.UserPlaylistSummary,
    model: LibraryModel,
    sheets: PlaylistSheets,
    actions: LibraryActions,
    dismiss: () -> Unit,
) {
    val liked = playlist.id == id.my.aurely.shared.domain.playlist.LIKED_ID
    val count = playlist.trackCount
    // Isi lagu hanya dimuat saat menu dibuka (untuk Together/bagikan), bukan ikut daftar Pustaka.
    val tracks by androidx.compose.runtime.produceState(emptyList<id.my.aurely.shared.domain.track.Track>(), playlist.id) { value = model.playlistTracks(playlist.id) }
    val overlays = LocalMvOverlays.current
    var mode by remember { mutableStateOf(MenuMode.Menu) }
    androidx.activity.compose.BackHandler(enabled = mode != MenuMode.Menu) { mode = MenuMode.Menu }
    Column(Modifier.fillMaxWidth()) {
        MenuHeader(
            title = playlist.name,
            subtitle = if (count == 0) stringResource(R.string.plmenu_count_empty) else stringResource(R.string.library_track_count, count),
            cover = if (liked) null else id.my.aurely.app.ui.image.firstSafeCover(playlist.covers),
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
                    question = stringResource(R.string.plmenu_delete_q),
                    body =
                        if (count == 0) {
                            stringResource(R.string.plmenu_delete_body_empty)
                        } else {
                            stringResource(R.string.plmenu_delete_body, count)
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
                    label = stringResource(R.string.plmenu_open),
                    icon = MvIcons.Play,
                    onClick = {
                        dismiss()
                        actions.navigate(AppRoute.MyPlaylist(playlist.id))
                    },
                )
                if (!liked) {
                    val pin =
                        id.my.aurely.app.ui.rememberLinkPin(
                            id.my.aurely.shared.home.PinnedLink(
                                id.my.aurely.shared.home.LinkKind.Mine,
                                playlist.id,
                                playlist.name,
                                null,
                                id.my.aurely.app.ui.image.firstSafeCover(playlist.covers),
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
                }
                if (!liked) {
                    MvSheetAction(label = stringResource(R.string.plmenu_rename), icon = LibraryIcons.Pencil, onClick = { mode = MenuMode.Rename })
                    MvSheetAction(
                        label = stringResource(R.string.plmenu_to_podcasts),
                        hint = stringResource(R.string.plmenu_to_podcasts_hint),
                        icon = MvIcons.Music,
                        onClick = {
                            model.setPodcast(playlist.id, playlist.name, true)
                            dismiss()
                        },
                    )
                    MvSheetAction(
                        label = stringResource(if (playlist.pinned) R.string.plmenu_unpin else R.string.plmenu_pin),
                        hint = stringResource(R.string.plmenu_pin_hint),
                        icon = LibraryIcons.Pin,
                        onClick = {
                            model.setPinned(playlist.id, !playlist.pinned)
                            dismiss()
                        },
                    )
                }
                id.my.aurely.app.ui.together.TogetherSuggestAction(tracks, playlist.name, dismiss)
                actions.shareLinks?.let { share ->
                    val shareTitle = stringResource(R.string.sharelink_sheet_title)
                    MvSheetAction(
                        label = stringResource(R.string.sharelink_menu),
                        hint = stringResource(R.string.sharelink_menu_hint),
                        icon = ShareLinkIcons.Link,
                        enabled = count > 0 && tracks.isNotEmpty(),
                        onClick = {
                            dismiss()
                            overlays.showSheet(shareTitle) { close ->
                                ShareChoiceSheet(
                                    playlistId = playlist.id,
                                    name = playlist.name,
                                    onCopy = {
                                        close()
                                        share.open(playlist.name, tracks, playlist.id)
                                        overlays.showSheet(shareTitle) { done -> ShareLinkSheet(share, done) }
                                    },
                                    onTogether = close,
                                )
                            }
                        },
                    )
                }
                MvSheetAction(
                    label = stringResource(R.string.plmenu_copy_all),
                    hint = stringResource(R.string.plmenu_copy_all_hint),
                    icon = LibraryIcons.Copy,
                    enabled = count > 0,
                    onClick = {
                        dismiss()
                        sheets.transfer(playlist.withTracks(tracks), null, TransferMode.Copy)
                    },
                )
                MvSheetAction(
                    label = stringResource(R.string.plmenu_move_all),
                    hint = stringResource(R.string.plmenu_move_all_hint),
                    icon = LibraryIcons.Transfer,
                    enabled = count > 0,
                    onClick = {
                        dismiss()
                        sheets.transfer(playlist.withTracks(tracks), null, TransferMode.Move)
                    },
                )
                if (!liked) {
                    MvSheetAction(
                        label = stringResource(R.string.plmenu_delete),
                        hint = stringResource(R.string.plmenu_delete_hint),
                        icon = MvIcons.Trash,
                        danger = true,
                        onClick = { mode = MenuMode.Delete },
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedMenu(
    saved: SavedPlaylist,
    model: LibraryModel,
    actions: LibraryActions,
    dismiss: () -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = confirming) { confirming = false }
    Column(Modifier.fillMaxWidth()) {
        MenuHeader(
            title = saved.playlist.title,
            subtitle =
                stringResource(
                    R.string.library_subtitle,
                    stringResource(R.string.library_kind_saved),
                    stringResource(R.string.library_track_count, saved.playlist.tracks.size),
                ),
            cover = saved.playlist.coverUrl,
            seed = saved.playlist.id,
        )
        if (confirming) {
            Confirm(
                question = stringResource(R.string.plmenu_remove_saved_q),
                body = stringResource(R.string.plmenu_remove_saved_body),
                confirmLabel = stringResource(R.string.plmenu_confirm_delete),
                onCancel = { confirming = false },
                onConfirm = {
                    model.removeSaved(listOf(saved))
                    dismiss()
                },
            )
        } else {
            MvSheetAction(
                label = stringResource(R.string.plmenu_open),
                icon = MvIcons.Play,
                onClick = {
                    dismiss()
                    actions.openSaved(saved.playlist)
                },
            )
            // Playlist Koleksi (hasil tempel tautan) bisa disematkan ke Speed dial; judul, pembuat, dan sampul
            // disegarkan dari data Koleksi tiap Beranda dibuka.
            val pin =
                id.my.aurely.app.ui.rememberLinkPin(
                    id.my.aurely.shared.home.PinnedLink(
                        id.my.aurely.shared.home.LinkKind.Saved,
                        saved.playlist.id,
                        saved.playlist.title,
                        saved.playlist.author,
                        saved.playlist.coverUrl,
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
            id.my.aurely.app.ui.together.TogetherSuggestAction(saved.playlist.tracks, saved.playlist.title, dismiss)
            MvSheetAction(
                label = stringResource(R.string.plmenu_remove_saved),
                hint = stringResource(R.string.plmenu_remove_saved_hint),
                icon = MvIcons.Trash,
                danger = true,
                onClick = { confirming = true },
            )
        }
    }
}

/** Kolom ganti nama di dalam sheet; [onSave] memberi tahu galat lewat callback kedua (tampil di bawah kolom). */
@Composable
internal fun RenameField(
    initial: String,
    onCancel: () -> Unit,
    onSave: (String, (LibraryNotice) -> Unit) -> Unit,
) {
    val c = MvTheme.colors
    var draft by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<LibraryNotice?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(MvTheme.shapes.control)
                .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.control)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            BasicTextField(
                value = draft,
                onValueChange = {
                    draft = it.take(MAX_USER_PLAYLIST_NAME)
                    error = null
                },
                singleLine = true,
                textStyle = MvTheme.type.body.copy(color = c.ink),
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        error?.let { BasicText(libraryNoticeText(it), style = MvTheme.type.caption.copy(color = c.danger)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MvButton(stringResource(R.string.plmenu_save), onClick = { onSave(draft) { error = it } }, enabled = draft.isNotBlank())
            MvButton(stringResource(R.string.plmenu_cancel), onClick = onCancel, variant = MvButtonVariant.Secondary)
        }
    }
}
