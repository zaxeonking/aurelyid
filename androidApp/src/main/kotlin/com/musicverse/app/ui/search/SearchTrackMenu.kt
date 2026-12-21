package com.musicverse.app.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import com.musicverse.shared.domain.player.radioTrackKey
import com.musicverse.shared.home.PinResult
import com.musicverse.shared.home.SPEED_DIAL_MAX_PINS
import com.musicverse.shared.home.SpeedDialPins
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.LocalMvOverlays
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSheetAction
import com.musicverse.app.designsystem.MvSheetCard
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.app.ui.library.LibraryIcons
import com.musicverse.app.ui.library.PlaylistSheets
import com.musicverse.shared.library.LibraryNotice
import com.musicverse.shared.search.PODCAST_TRACK_PREFIX
import com.musicverse.shared.library.MenuQueueContext
import com.musicverse.shared.library.TrackMenuItem
import com.musicverse.shared.library.trackMenuEntries
import com.musicverse.shared.domain.track.Track

/**
 * Menu lagu untuk baris hasil Cari (legacy `TrackMenuSheet`, `fromSearch = true`). Entri: Putar sekarang, Putar
 * berikutnya, Tambah ke antrean (selalu boleh, PAR-SRCH-09), Simpan ke playlist saya (sheet pilih-playlist), Radio.
 * Entri terakhir: "Unduh untuk offline" (Fase 24). Belum: "Lepas pilihan manual" (butuh pembacaan pin per lagu di layar Cari) **[?]**.
 */
@Composable
fun rememberSearchTrackMenu(
    model: SearchModel,
    sheets: PlaylistSheets,
    playTracks: (List<Track>, Int) -> Unit,
    startRadio: (Track) -> Unit,
    onNotice: (LibraryNotice) -> Unit,
    /** Sematan Speed dial Beranda; null = entri "Sematkan" tidak ada. */
    speedDial: SpeedDialPins? = null,
    /** Bagikan lagu lewat tautan; null = entri Bagikan tidak tampil. */
    shareSong: ((Track) -> Unit)? = null,
): (Track) -> Unit {
    val overlays = LocalMvOverlays.current
    val title = stringResource(R.string.menu_options_for, "").trim()
    // Lembar menu ditutup begitu entri dipilih; kerja sematan harus hidup lebih lama darinya.
    val menuScope = rememberCoroutineScope()
    return remember(overlays, model, sheets, playTracks, startRadio, onNotice, title, speedDial, menuScope, shareSong) {
        { track ->
            val ctx = model.menuContext()
            overlays.showSheet(title) { dismiss ->
                SearchTrackMenuContent(track, ctx, model, sheets, playTracks, startRadio, onNotice, dismiss, speedDial, menuScope, shareSong)
            }
        }
    }
}

@Composable
private fun SearchTrackMenuContent(
    track: Track,
    ctx: MenuQueueContext,
    model: SearchModel,
    sheets: PlaylistSheets,
    playTracks: (List<Track>, Int) -> Unit,
    startRadio: (Track) -> Unit,
    onNotice: (LibraryNotice) -> Unit,
    dismiss: () -> Unit,
    speedDial: SpeedDialPins? = null,
    menuScope: CoroutineScope? = null,
    shareSong: ((Track) -> Unit)? = null,
) {
    val c = MvTheme.colors
    val entries = remember(track, ctx) { trackMenuEntries(track, ctx, inSource = false, fromSearch = true, canDownload = true) }
    val hasQueue = ctx.currentTrack != null
    val isCurrent = ctx.currentTrack?.id == track.id
    val isPodcast = remember(track) { track.id.value.startsWith(PODCAST_TRACK_PREFIX) }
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
        if (!hasQueue) {
            BasicText(
                stringResource(if (isPodcast) R.string.menu_pod_no_queue else R.string.menu_no_queue),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            entries.firstOrNull { it.item == TrackMenuItem.PlayNext }?.let { entry ->
                MvSheetCard(
                    label = stringResource(R.string.menu_play_next),
                    icon = LibraryIcons.ListPlus,
                    enabled = entry.enabled,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {
                        onNotice(model.addToQueue(track, com.musicverse.shared.domain.player.QueuePosition.Next))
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
                TrackMenuItem.PlayNext -> Unit // tampil sebagai kartu di atas
                TrackMenuItem.AddToQueue ->
                    MvSheetAction(
                        label = stringResource(R.string.menu_add_queue),
                        hint = if (hasQueue) stringResource(R.string.menu_add_queue_hint) else null,
                        icon = LibraryIcons.ListPlus,
                        enabled = entry.enabled,
                        onClick = {
                            onNotice(model.addToQueue(track))
                            dismiss()
                        },
                    )
                TrackMenuItem.SaveToPlaylist -> Unit // tampil sebagai kartu di atas
                TrackMenuItem.StartRadio ->
                    MvSheetAction(
                        label = stringResource(if (isPodcast) R.string.menu_pod_radio else R.string.menu_radio),
                        hint = stringResource(if (isPodcast) R.string.menu_pod_radio_hint else R.string.menu_radio_hint),
                        icon = com.musicverse.app.ui.player.PlayerIcons.Radio,
                        onClick = {
                            startRadio(track)
                            onNotice(LibraryNotice.RadioStarted)
                            dismiss()
                        },
                    )
                TrackMenuItem.Download ->
                    MvSheetAction(
                        label = stringResource(R.string.menu_download),
                        icon = LibraryIcons.Download,
                        onClick = {
                            model.downloadTrack(track, onNotice)
                            dismiss()
                        },
                    )
                // Tidak pernah dihasilkan untuk baris Cari (bukan playlist asal, tanpa pin yang dibaca).
                else -> Unit
            }
        }
        // Tahap E: tamu di room Dengar bareng bisa menyarankan lagu ke antrean host (host yang menyetujui).
        val togetherModel = (LocalContext.current.applicationContext as com.musicverse.app.MusicVerseApp).togetherModel
        val togetherStatus by togetherModel.status.collectAsState()
        val togetherAsGuest = (togetherStatus as? com.musicverse.shared.together.TogetherStatus.InRoom)?.role == com.musicverse.shared.together.TogetherRole.Guest
        if (togetherAsGuest) {
            val togetherContext = LocalContext.current
            val sentText = stringResource(R.string.together_suggest_sent)
            val failedText = stringResource(R.string.together_suggest_failed)
            MvSheetAction(
                label = stringResource(R.string.together_suggest),
                hint = stringResource(R.string.together_suggest_hint),
                icon = com.musicverse.app.ui.player.PlayerIcons.Users,
                onClick = {
                    val sent = togetherModel.suggest(track)
                    Toast.makeText(togetherContext, if (sent) sentText else failedText, Toast.LENGTH_SHORT).show()
                    dismiss()
                },
            )
        }
        if (shareSong != null) com.musicverse.app.ui.library.ShareSongAction(track, shareSong, dismiss)
        if (speedDial != null) {
            val pins by speedDial.pins.collectAsState()
            val pinned = pins.any { radioTrackKey(it) == radioTrackKey(track) }
            val scope = menuScope ?: rememberCoroutineScope()
            val context = LocalContext.current
            val pinnedMsg = stringResource(R.string.notice_speed_dial_pinned)
            val unpinnedMsg = stringResource(R.string.notice_speed_dial_unpinned)
            val frontMsg = stringResource(R.string.notice_speed_dial_front)
            val fullMsg = stringResource(R.string.notice_speed_dial_full, SPEED_DIAL_MAX_PINS)
            MvSheetAction(
                label = stringResource(if (pinned) R.string.menu_speed_dial_unpin else R.string.menu_speed_dial_pin),
                hint = stringResource(if (isPodcast) R.string.menu_pod_speed_dial_hint else R.string.menu_speed_dial_hint),
                icon = MvIcons.Pin,
                onClick = {
                    scope.launch {
                        val message =
                            when (speedDial.toggle(track)) {
                                PinResult.Pinned -> pinnedMsg
                                PinResult.Unpinned -> unpinnedMsg
                                PinResult.Full -> fullMsg
                            }
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
                    dismiss()
                },
            )
            if (pinned && pins.firstOrNull()?.let { radioTrackKey(it) != radioTrackKey(track) } == true) {
                MvSheetAction(
                    label = stringResource(R.string.menu_speed_dial_front),
                    icon = MvIcons.Pin,
                    onClick = {
                        scope.launch {
                            if (speedDial.moveToFront(track)) Toast.makeText(context, frontMsg, Toast.LENGTH_SHORT).show()
                        }
                        dismiss()
                    },
                )
            }
        }
    }
}
