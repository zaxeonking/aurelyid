package id.my.aurely.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.LocalMvOverlays
import id.my.aurely.app.designsystem.MvCoverArt
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvSheetAction
import id.my.aurely.app.designsystem.MvSheetCard
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.ui.image.CoverImage
import id.my.aurely.shared.domain.player.QueuePosition
import id.my.aurely.shared.domain.playlist.LIKED_ID
import id.my.aurely.shared.domain.playlist.TransferMode
import id.my.aurely.shared.domain.playlist.UserPlaylist
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.library.LibraryNotice
import id.my.aurely.shared.library.MenuQueueContext
import id.my.aurely.shared.library.TrackMenuItem
import id.my.aurely.shared.library.trackMenuEntries
import id.my.aurely.shared.search.PODCAST_TRACK_PREFIX

/**
 * Menu lagu di detail "Playlist saya" (legacy `TrackMenuSheet`, `place = 'my-playlist'`). Dibuka dari tombol `⋯`
 * ("Opsi untuk <judul>") di baris; TAHAN LAMA di baris = memilih lagu (mode pilih), bukan menu. Isi entri = `trackMenuEntries`.
 */
class TrackMenu internal constructor(
    private val open: (Track, UserPlaylist, Set<String>) -> Unit,
) {
    /** [downloaded] = kunci unduhan selesai (untuk memblokir antrean saat offline). */
    fun show(
        track: Track,
        playlist: UserPlaylist,
        downloaded: Set<String>,
    ) = open(track, playlist, downloaded)
}

@Composable
fun rememberTrackMenu(
    model: MyPlaylistModel,
    sheets: PlaylistSheets,
    tools: PlaylistToolsModel,
    playTracks: (List<Track>, Int) -> Unit,
    startRadio: (Track) -> Unit,
    /** Id playlist yang ditandai podcast; playlist-nya memakai kata "episode"/"podcast" di menu. */
    podcastIds: Set<String> = emptySet(),
    /** Bagikan lagu lewat tautan; null = entri Bagikan tidak tampil. */
    shareSong: ((Track) -> Unit)? = null,
): TrackMenu {
    val overlays = LocalMvOverlays.current
    val title = stringResource(R.string.menu_options_for, "")
    return remember(overlays, model, sheets, tools, playTracks, startRadio, title, podcastIds, shareSong) {
        TrackMenu { track, playlist, downloaded ->
            val ctx = model.menuContext()
            val isPodcast = isPodcastPlaylist(playlist, podcastIds)
            overlays.showSheet(title.trim()) { dismiss ->
                TrackMenuContent(track, playlist, ctx, downloaded, model, sheets, tools, playTracks, startRadio, isPodcast, dismiss, shareSong)
            }
        }
    }
}

/** Podcast = ditandai di [podcastIds], atau (cadangan) tidak kosong dan semua isinya episode podcast (`ytpod:`). */
internal fun isPodcastPlaylist(
    playlist: UserPlaylist,
    podcastIds: Set<String>,
): Boolean =
    playlist.id != LIKED_ID &&
        (playlist.id in podcastIds || (playlist.tracks.isNotEmpty() && playlist.tracks.all { it.id.value.startsWith(PODCAST_TRACK_PREFIX) }))

@Composable
private fun TrackMenuContent(
    track: Track,
    playlist: UserPlaylist,
    ctx: MenuQueueContext,
    downloaded: Set<String>,
    model: MyPlaylistModel,
    sheets: PlaylistSheets,
    tools: PlaylistToolsModel,
    playTracks: (List<Track>, Int) -> Unit,
    startRadio: (Track) -> Unit,
    isPodcast: Boolean,
    dismiss: () -> Unit,
    shareSong: ((Track) -> Unit)? = null,
) {
    // Pilihan manual dibaca dari penyimpanan (suspend); entri "Lepas" muncul begitu terbaca.
    val pin by produceState<id.my.aurely.shared.domain.source.ManualPick?>(null, track.id) { value = tools.currentPin(track) }
    val c = MvTheme.colors
    val inSource = playlist.tracks.any { it.id == track.id }
    val entries = remember(track, ctx, inSource, pin) {
        trackMenuEntries(track, ctx, inSource, hasPin = pin != null, fromSearch = true, canDownload = true)
    }
    val hasQueue = ctx.currentTrack != null
    val isCurrent = ctx.currentTrack?.id == track.id
    val canQueue = entries.any { it.item == TrackMenuItem.AddToQueue }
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
        if (!hasQueue) Note(stringResource(if (isPodcast) R.string.menu_pod_no_queue else R.string.menu_no_queue))
        if (!canQueue && !isCurrent) Note(stringResource(if (isPodcast) R.string.menu_pod_queue_blocked else R.string.menu_queue_blocked))
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            entries.firstOrNull { it.item == TrackMenuItem.PlayNext }?.let { entry ->
                MvSheetCard(
                    label = stringResource(R.string.menu_play_next),
                    icon = LibraryIcons.ListPlus,
                    enabled = entry.enabled,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {
                        model.addToQueue(track, QueuePosition.Next, downloaded)
                        dismiss()
                    },
                )
            }
            if (entries.any { it.item == TrackMenuItem.SaveToPlaylist }) {
                MvSheetCard(
                    label = stringResource(if (isPodcast) R.string.menu_save_to_podcast else R.string.menu_save_to_mine),
                    icon = LibraryIcons.FolderPlus,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {
                        dismiss()
                        sheets.addTo(listOf(track))
                    },
                )
            }
        }
        entries.forEach { entry ->
            when (entry.item) {
                TrackMenuItem.PlayNow ->
                    MvSheetAction(
                        label = stringResource(if (isCurrent) R.string.menu_play_again else R.string.menu_play_now),
                        icon = MvIcons.Play,
                        onClick = {
                            playTracks(listOf(track), 0)
                            dismiss()
                        },
                    )
                TrackMenuItem.StartRadio ->
                    MvSheetAction(
                        label = stringResource(if (isPodcast) R.string.menu_pod_radio else R.string.menu_radio),
                        hint = stringResource(if (isPodcast) R.string.menu_pod_radio_hint else R.string.menu_radio_hint),
                        icon = id.my.aurely.app.ui.player.PlayerIcons.Radio,
                        onClick = {
                            startRadio(track)
                            model.post(LibraryNotice.RadioStarted)
                            dismiss()
                        },
                    )
                TrackMenuItem.PlayNext -> Unit // tampil sebagai kartu di atas
                TrackMenuItem.AddToQueue ->
                    MvSheetAction(
                        label = stringResource(R.string.menu_add_queue),
                        hint = if (hasQueue) stringResource(R.string.menu_add_queue_hint) else null,
                        icon = LibraryIcons.ListPlus,
                        enabled = entry.enabled,
                        onClick = {
                            model.addToQueue(track, QueuePosition.End, downloaded)
                            dismiss()
                        },
                    )
                TrackMenuItem.SaveToPlaylist -> Unit // tampil sebagai kartu di atas
                TrackMenuItem.ReleasePin ->
                    MvSheetAction(
                        label = stringResource(R.string.menu_release_pin),
                        hint = stringResource(R.string.menu_release_pin_hint),
                        icon = MvIcons.Trash,
                        onClick = {
                            tools.clearPin(track) { model.post(it) }
                            dismiss()
                        },
                    )
                TrackMenuItem.CopyToPlaylist ->
                    MvSheetAction(
                        label = stringResource(if (isPodcast) R.string.menu_pod_copy else R.string.menu_copy),
                        hint = stringResource(if (isPodcast) R.string.menu_pod_copy_hint else R.string.menu_copy_hint),
                        icon = LibraryIcons.Copy,
                        onClick = {
                            dismiss()
                            sheets.transfer(playlist, setOf(track.id.value), TransferMode.Copy)
                        },
                    )
                TrackMenuItem.MoveToPlaylist ->
                    MvSheetAction(
                        label = stringResource(if (isPodcast) R.string.menu_pod_move else R.string.menu_move),
                        hint = stringResource(if (isPodcast) R.string.menu_pod_move_hint else R.string.menu_move_hint),
                        icon = LibraryIcons.Transfer,
                        onClick = {
                            dismiss()
                            sheets.transfer(playlist, setOf(track.id.value), TransferMode.Move)
                        },
                    )
                TrackMenuItem.MoveAll ->
                    MvSheetAction(
                        label = stringResource(if (isPodcast) R.string.menu_pod_move_all else R.string.menu_move_all, playlist.tracks.size),
                        hint = stringResource(if (isPodcast) R.string.menu_pod_move_all_hint else R.string.menu_move_all_hint),
                        icon = LibraryIcons.FolderInput,
                        onClick = {
                            dismiss()
                            sheets.transfer(playlist, null, TransferMode.Move)
                        },
                    )
                TrackMenuItem.RemoveFromPlaylist ->
                    MvSheetAction(
                        label = stringResource(if (isPodcast) R.string.menu_pod_remove else R.string.menu_remove),
                        hint = stringResource(if (isPodcast) R.string.menu_pod_remove_hint else R.string.menu_remove_hint),
                        icon = MvIcons.Trash,
                        danger = true,
                        onClick = {
                            model.removeTracks(playlist.id, listOf(track.id.value))
                            dismiss()
                        },
                    )
                TrackMenuItem.Download ->
                    MvSheetAction(
                        label = stringResource(R.string.menu_download),
                        icon = LibraryIcons.Download,
                        onClick = {
                            model.downloadTrack(track)
                            dismiss()
                        },
                    )
            }
        }
        // Tamu di room Dengar bareng: sarankan lagu ini, atau seluruh playlist ini, ke antrean host.
        id.my.aurely.app.ui.together.TogetherSuggestAction(listOf(track), null, dismiss)
        if (playlist.tracks.size > 1) {
            id.my.aurely.app.ui.together.TogetherSuggestAction(playlist.tracks, playlist.name, dismiss)
        }
        if (shareSong != null) ShareSongAction(track, shareSong, dismiss)
        id.my.aurely.app.ui.friends.SendToFriendAction(track, dismiss)
    }
}

@Composable
private fun Note(text: String) {
    BasicText(
        text,
        style = MvTheme.type.caption.copy(color = MvTheme.colors.inkMuted),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
}
