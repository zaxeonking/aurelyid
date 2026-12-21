package com.musicverse.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.LocalMvOverlays
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvOverlayController
import com.musicverse.app.designsystem.MvSheetAction
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.formatDuration
import com.musicverse.shared.library.LibraryNotice
import com.musicverse.shared.library.ManualSearchResult
import kotlin.math.abs
import kotlin.math.roundToInt
import com.musicverse.shared.library.defaultManualQuery

/**
 * Pintu masuk sheet alat playlist (Fase 22.5): `RefreshChoiceSheet` dan `ManualSearchSheet`. Pesan hasil diteruskan
 * ke [post] (bar pesan halaman pemanggil). Isi kedua sheet belum terbaca dari legacy **[?]** (D22-15, D22-20).
 */
class PlaylistToolSheets internal constructor(
    private val overlays: MvOverlayController,
    private val model: PlaylistToolsModel,
    private val post: (LibraryNotice) -> Unit,
    private val refreshTitle: String,
    private val manualTitle: String,
) {
    fun refreshChoice(playlist: UserPlaylist) {
        overlays.showSheet(refreshTitle) { dismiss ->
            RefreshChoiceContent(
                onRefresh = {
                    dismiss()
                    model.refresh(playlist, post)
                },
                onSync = {
                    dismiss()
                    model.syncAndDownload(playlist, post)
                },
            )
        }
    }

    fun manualSearch(
        track: Track,
        onPinned: () -> Unit = {},
    ) {
        overlays.showSheet(manualTitle) { dismiss ->
            ManualSearchContent(model = model, track = track, post = post, dismiss = dismiss, onPinned = onPinned)
        }
    }
}

@Composable
fun rememberPlaylistToolSheets(
    model: PlaylistToolsModel,
    post: (LibraryNotice) -> Unit,
): PlaylistToolSheets {
    val overlays = LocalMvOverlays.current
    val refreshTitle = stringResource(R.string.refresh_title)
    val manualTitle = stringResource(R.string.manual_title)
    return remember(overlays, model, post, refreshTitle, manualTitle) {
        PlaylistToolSheets(overlays, model, post, refreshTitle, manualTitle)
    }
}

@Composable
private fun SheetHeading(
    text: String,
    sub: String? = null,
) {
    val c = MvTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BasicText(text, style = MvTheme.type.emptyTitle.copy(color = c.ink), modifier = Modifier.semantics { heading() })
        if (sub != null) BasicText(sub, style = MvTheme.type.caption.copy(color = c.inkMuted))
    }
}

@Composable
private fun RefreshChoiceContent(
    onRefresh: () -> Unit,
    onSync: () -> Unit,
) {
    // Legacy `RefreshChoiceSheet`: judul "Perbarui playlist", dua aksi (segarkan data; segarkan + unduh yang baru).
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SheetHeading(stringResource(R.string.refresh_title))
        MvSheetAction(
            label = stringResource(R.string.refresh_data),
            hint = stringResource(R.string.refresh_data_hint),
            keepHint = true,
            icon = LibraryIcons.Refresh,
            onClick = onRefresh,
        )
        MvSheetAction(
            label = stringResource(R.string.refresh_sync),
            hint = stringResource(R.string.refresh_sync_hint),
            keepHint = true,
            icon = LibraryIcons.Download,
            onClick = onSync,
        )
    }
}

private sealed interface ManualUi {
    data object Searching : ManualUi

    data class Done(
        val result: ManualSearchResult,
    ) : ManualUi
}

@Composable
internal fun ManualSearchContent(
    model: PlaylistToolsModel,
    track: Track,
    post: (LibraryNotice) -> Unit,
    dismiss: () -> Unit,
    onPinned: () -> Unit = {},
) {
    val c = MvTheme.colors
    var attempt by remember(track.id.value) { mutableStateOf(0) }
    var state by remember(track.id.value) { mutableStateOf<ManualUi>(ManualUi.Searching) }
    LaunchedEffect(track.id.value, attempt) {
        state = ManualUi.Searching
        state = ManualUi.Done(model.searchManual(defaultManualQuery(track)))
    }
    // Legacy `ManualSearchSheet`: judul "Pilih sumber yang benar", subjudul = judul lagu, tanpa kolom kata kunci.
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetHeading(stringResource(R.string.manual_title), track.title)
        when (val s = state) {
            ManualUi.Searching ->
                BasicText(stringResource(R.string.manual_searching), style = MvTheme.type.body.copy(color = c.inkMuted), modifier = Modifier.padding(horizontal = 16.dp))
            is ManualUi.Done -> {
                val result = s.result
                if (result.looksOffline) {
                    BasicText(stringResource(R.string.manual_offline), style = MvTheme.type.body.copy(color = c.danger), modifier = Modifier.padding(horizontal = 16.dp))
                    MvButton(stringResource(R.string.manual_retry), onClick = { attempt++ }, variant = MvButtonVariant.Secondary, modifier = Modifier.padding(horizontal = 16.dp))
                } else if (result.picks.isEmpty()) {
                    BasicText(stringResource(R.string.manual_none), style = MvTheme.type.body.copy(color = c.inkMuted), modifier = Modifier.padding(horizontal = 16.dp))
                } else {
                    // Rekaman lagu resmi di atas; klip dan unggahan di bawah (urutan lain tetap, sortir stabil).
                    result.picks.sortedByDescending { it.hit.isSongRecording }.forEach { pick ->
                        // Selisih durasi vs lagu di playlist: versi yang lebih panjang/pendek (klip video, intro tambahan) membuat lirik meleset.
                        val wantSec = track.durationSeconds?.takeIf { it > 0 }
                        val gapSec = pick.hit.durationSeconds?.let { got -> wantSec?.let { got - it } }
                        val gapHint =
                            gapSec?.takeIf { abs(it) >= 3.0 }?.let {
                                stringResource(R.string.manual_duration_gap, if (it > 0) "+" else "-", abs(it).roundToInt())
                            }
                        val versionLabel =
                            when {
                                pick.hit.isSongRecording -> stringResource(R.string.manual_version_song)
                                pick.hit.videoType == "MUSIC_VIDEO_TYPE_OMV" || pick.pluginId == "ytvideo" ->
                                    stringResource(R.string.manual_version_video)
                                pick.hit.videoType != null -> stringResource(R.string.manual_version_upload)
                                else -> ""
                            }
                        MvSheetAction(
                            label = pick.hit.title,
                            hint =
                                listOf(
                                    versionLabel,
                                    pick.hit.artist,
                                    pick.hit.durationSeconds?.let { formatDuration(it) } ?: stringResource(R.string.manual_duration_unknown),
                                    gapHint.orEmpty(),
                                    pick.pluginName,
                                ).filter { it.isNotEmpty() }.joinToString(" · "),
                            onClick = {
                                model.pin(track, pick, post, onPinned)
                                dismiss()
                            },
                        )
                    }
                    BasicText(stringResource(R.string.manual_footnote), style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}
