package id.my.aurely.app.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.LocalMvOverlays
import id.my.aurely.app.designsystem.MvCoverArt
import id.my.aurely.app.designsystem.MvSheetAction
import id.my.aurely.app.designsystem.MvSheetCard
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.playback.PlaybackHost
import id.my.aurely.app.ui.image.CoverImage
import id.my.aurely.app.ui.library.LibraryIcons
import id.my.aurely.app.ui.library.PlaylistSheets
import id.my.aurely.shared.domain.player.QueuePosition
import id.my.aurely.shared.domain.player.UserAction
import id.my.aurely.shared.domain.player.speedLabel
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.library.LibraryNotice
import id.my.aurely.shared.library.MenuQueueContext
import id.my.aurely.shared.library.TrackMenuItem
import id.my.aurely.shared.library.trackMenuEntries
import kotlinx.coroutines.launch

/**
 * Menu titik tiga pemutar penuh (Langkah 2). Urutan mengikuti rancangan: Putar ulang dari awal, Putar berikutnya,
 * Tambah ke antrean (abu-abu karena lagu ini sedang diputar), Simpan ke playlist saya, Mulai radio, Bagikan kartu lagu,
 * Kecepatan putar, Unduh offline. Semua pemanggilan memakai fungsi yang sudah ada (tidak ada logika baru).
 * Belum dikompilasi/dicoba di perangkat.
 */
@Composable
fun rememberPlayerTrackMenu(
    host: PlaybackHost,
    lyrics: id.my.aurely.app.playback.LyricsHost,
    sheets: PlayerSheets,
    playlistSheets: PlaylistSheets,
    menuContext: () -> MenuQueueContext,
    addToQueue: (Track, QueuePosition) -> LibraryNotice,
    download: (Track, (LibraryNotice) -> Unit) -> Unit,
    onShare: () -> Unit,
    onNotice: (LibraryNotice) -> Unit,
    /** Episode podcast? Id `ytpod:` saja tidak cukup: episode di playlist podcast kehilangan awalan itu (disalin dengan id baru). */
    isEpisode: (Track) -> Boolean = { it.id.value.startsWith(id.my.aurely.shared.search.PODCAST_TRACK_PREFIX) },
): (Track) -> Unit {
    val overlays = LocalMvOverlays.current
    val episodeCheck by androidx.compose.runtime.rememberUpdatedState(isEpisode)
    val title = stringResource(R.string.menu_options_for, "").trim()
    return remember(overlays, host, lyrics, sheets, playlistSheets, menuContext, addToQueue, download, onShare, onNotice, title) {
        { track ->
            val ctx = menuContext()
            val episode = episodeCheck(track)
            overlays.showSheet(title) { dismiss ->
                PlayerTrackMenuContent(track, episode, ctx, host, lyrics, sheets, playlistSheets, addToQueue, download, onShare, onNotice, dismiss)
            }
        }
    }
}

@Composable
private fun PlayerTrackMenuContent(
    track: Track,
    isPodcast: Boolean,
    ctx: MenuQueueContext,
    host: PlaybackHost,
    lyrics: id.my.aurely.app.playback.LyricsHost,
    sheets: PlayerSheets,
    playlistSheets: PlaylistSheets,
    addToQueue: (Track, QueuePosition) -> LibraryNotice,
    download: (Track, (LibraryNotice) -> Unit) -> Unit,
    onShare: () -> Unit,
    onNotice: (LibraryNotice) -> Unit,
    dismiss: () -> Unit,
) {
    val c = MvTheme.colors
    val speed by host.speed.speed.collectAsState()
    val blockedKeys by host.dislikes.blocked.collectAsState()
    val disliked = id.my.aurely.shared.domain.player.radioTrackKey(track) in blockedKeys
    val entries = remember(track, ctx) { trackMenuEntries(track, ctx, inSource = false, fromSearch = true, canDownload = true) }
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
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (entries.any { it.item == TrackMenuItem.SaveToPlaylist }) {
                MvSheetCard(
                    label = stringResource(if (isPodcast) R.string.menu_save_to_podcast else R.string.menu_save_to_mine),
                    icon = LibraryIcons.FolderPlus,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {
                        dismiss()
                        playlistSheets.addTo(listOf(track))
                    },
                )
            }
            MvSheetCard(
                label = stringResource(R.string.player_menu_share_card),
                icon = PlayerIcons.Share,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = {
                    dismiss()
                    onShare()
                },
            )
        }
        id.my.aurely.app.ui.friends.SendToFriendAction(track, dismiss)
        LyricsSourceMenuAction(lyrics = lyrics, track = track)
        LyricsTranslationMenuAction(lyrics = lyrics, track = track)
        MvSheetAction(
            label = stringResource(R.string.menu_play_again),
            icon = PlayerIcons.RotateCcw,
            onClick = {
                host.dispatch(UserAction.Seek(0.0))
                dismiss()
            },
        )
        entries.forEach { entry ->
            when (entry.item) {
                TrackMenuItem.PlayNext ->
                    MvSheetAction(
                        label = stringResource(R.string.menu_play_next),
                        hint = stringResource(if (isPodcast) R.string.menu_pod_play_next_hint else R.string.menu_play_next_hint),
                        icon = LibraryIcons.ListPlus,
                        enabled = entry.enabled,
                        onClick = {
                            onNotice(addToQueue(track, QueuePosition.Next))
                            dismiss()
                        },
                    )
                TrackMenuItem.AddToQueue ->
                    MvSheetAction(
                        label = stringResource(R.string.menu_add_queue),
                        hint = stringResource(R.string.menu_add_queue_hint),
                        icon = LibraryIcons.ListPlus,
                        enabled = entry.enabled,
                        onClick = {
                            onNotice(addToQueue(track, QueuePosition.End))
                            dismiss()
                        },
                    )
                TrackMenuItem.SaveToPlaylist -> Unit // tampil sebagai kartu di atas
                TrackMenuItem.StartRadio ->
                    MvSheetAction(
                        label = stringResource(if (isPodcast) R.string.menu_pod_radio else R.string.menu_radio),
                        hint = stringResource(if (isPodcast) R.string.menu_pod_radio_hint else R.string.menu_radio_hint),
                        icon = PlayerIcons.Radio,
                        onClick = {
                            host.startRadio(track)
                            onNotice(LibraryNotice.RadioStarted)
                            dismiss()
                        },
                    )
                else -> Unit
            }
        }
        if (isPodcast) {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val isCurrent = host.state.playback.currentTrack?.id == track.id
            var count by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
            androidx.compose.runtime.LaunchedEffect(track) { count = host.podcastBookmarks.list(track).size }
            if (isCurrent) {
                MvSheetAction(
                    label = stringResource(R.string.pod_bookmark_add),
                    hint = stringResource(R.string.pod_bookmark_add_hint),
                    icon = PlayerIcons.Gauge,
                    onClick = {
                        scope.launch { host.bookmarkHere(track)?.let { onNotice(LibraryNotice.BookmarkAdded) } }
                        dismiss()
                    },
                )
            }
            if (count > 0) {
                val overlays = LocalMvOverlays.current
                val sheetTitle = stringResource(R.string.pod_bookmarks_title)
                MvSheetAction(
                    label = stringResource(R.string.pod_bookmarks_open, count),
                    icon = PlayerIcons.RotateCcw,
                    onClick = {
                        dismiss()
                        overlays.showSheet(sheetTitle) { close -> PodcastBookmarksContent(track, isCurrent, host, close) }
                    },
                )
            }
        }
        MvSheetAction(
            label = stringResource(if (disliked) R.string.player_menu_undislike else R.string.player_menu_dislike),
            hint = stringResource(if (disliked) R.string.player_menu_undislike_hint else R.string.player_menu_dislike_hint),
            icon = PlayerIcons.VolumeX,
            onClick = {
                host.setDisliked(track, !disliked)
                dismiss()
            },
        )
        MvSheetAction(
            label = stringResource(R.string.player_menu_speed, speedLabel(speed)),
            hint = stringResource(R.string.player_menu_speed_hint),
            icon = PlayerIcons.Gauge,
            onClick = {
                dismiss()
                sheets.speed()
            },
        )
        MvSheetAction(
            label = stringResource(R.string.menu_download),
            hint = stringResource(R.string.player_menu_download_hint),
            icon = LibraryIcons.Download,
            onClick = {
                download(track, onNotice)
                dismiss()
            },
        )
    }
}

@Composable
private fun PodcastBookmarksContent(
    track: Track,
    isCurrent: Boolean,
    host: PlaybackHost,
    dismiss: () -> Unit,
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var items by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<List<id.my.aurely.shared.domain.player.PodcastBookmark>?>(null) }
    androidx.compose.runtime.LaunchedEffect(track) { items = host.podcastBookmarks.list(track) }
    val list = items ?: return
    Column(Modifier.fillMaxWidth()) {
        list.forEach { b ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                MvSheetAction(
                    label = id.my.aurely.shared.domain.track.formatDuration(b.seconds.toDouble()),
                    hint = b.label.ifBlank { null },
                    keepHint = true,
                    icon = PlayerIcons.RotateCcw,
                    enabled = isCurrent,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        host.dispatch(UserAction.Seek(b.seconds.toDouble()))
                        dismiss()
                    },
                )
                MvSheetAction(
                    label = stringResource(R.string.pod_bookmark_delete),
                    danger = true,
                    modifier = Modifier.width(112.dp),
                    onClick = { scope.launch { items = host.podcastBookmarks.remove(track, b.seconds) } },
                )
            }
        }
    }
}
