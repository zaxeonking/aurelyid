package com.musicverse.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvEmptyState
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.app.ui.search.BackPill
import com.musicverse.shared.domain.track.Track

/** Berapa lagu yang diperlihatkan di pratinjau; sisanya diringkas "+N lagu lainnya". */
private const val PREVIEW_ROWS = 8

/**
 * Layar impor `/p/<kode>` (dibuka dari tautan, atau dari pil "Impor dari tautan" di Pustaka). Urutannya: kipas sampul
 * yang sama dengan sheet pengirim, daftar sebagian lagu, "Simpan ke Pustaka" (satu-satunya yang mengubah data) dan
 * "Putar dulu" (tanpa menyimpan). Sesudah tersimpan tombol berubah jadi "Buka playlist".
 */
/** Jeda pemeriksaan ulang tautan selama layar terbuka (15 dtk = 240/jam; server membatasi lewat nginx, 10 req/dtk per IP). */
private const val RECHECK_MS = 15_000L

@Composable
fun ImportShareScreen(
    model: ImportShareModel,
    code: String,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    onPlay: (List<Track>) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(code) { model.load(code) }
    // Selama layar ini terbuka DAN aplikasi di depan, server dicek berkala: tautan yang dicabut pengirim langsung berganti
    // jadi "Tautan tidak berlaku" tanpa perlu membuka ulang. Activity adalah LifecycleOwner (pola yang sama dengan DownloadsScreen).
    val context = androidx.compose.ui.platform.LocalContext.current
    var foreground by remember { mutableStateOf(true) }
    DisposableEffect(context) {
        val lifecycle = (context as? LifecycleOwner)?.lifecycle
        foreground = lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) ?: true
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> {
                        foreground = true
                        model.recheck(code) // kembali ke aplikasi = cek langsung
                    }
                    Lifecycle.Event.ON_STOP -> foreground = false
                    else -> Unit
                }
            }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(code, foreground) {
        while (foreground) {
            delay(RECHECK_MS)
            model.recheck(code)
        }
    }
    val ui by model.ui.collectAsState()
    val c = MvTheme.colors
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = contentPadding.calculateStartPadding(LayoutDirection.Ltr),
                end = contentPadding.calculateEndPadding(LayoutDirection.Ltr),
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 72.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "back") { BackPill(stringResource(R.string.nav_library), onUp, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 4.dp), pinned = false) }
        item(key = "head") {
            BasicText(
                stringResource(R.string.shareimport_from),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        when {
            ui.loading ->
                item(key = "loading") {
                    Row(
                        Modifier.fillMaxWidth().height(96.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MvSpinner(color = c.accent, size = 22.dp)
                        BasicText(
                            stringResource(R.string.shareimport_loading),
                            style = MvTheme.type.bodyMedium.copy(color = c.inkMuted),
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }

            // Playlist sudah dihapus pemiliknya atau tautan kedaluwarsa: kartu kosong yang sama dengan halaman playlist kosong.
            ui.error == ImportShareError.NotFound ->
                item(key = "gone") {
                    MvEmptyState(
                        MvIcons.Music,
                        stringResource(R.string.shareimport_err_not_found),
                        Modifier.padding(horizontal = 16.dp),
                    )
                }

            ui.error != null ->
                item(key = "error") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BasicText(errorText(ui.error!!), style = MvTheme.type.body.copy(color = c.danger))
                        // "Tidak berlaku" dan "bukan tautan sah" tidak akan membaik dengan mengulang.
                        if (ui.error in RETRYABLE_IMPORT_ERRORS) {
                            MvButton(
                                stringResource(R.string.sharelink_retry),
                                onClick = model::retry,
                                variant = MvButtonVariant.Secondary,
                            )
                        }
                    }
                }

            else -> {
                item(key = "fan") { CoverFan(title = ui.title, count = ui.tracks.size, covers = ui.covers, live = false) }
                item(key = "actions") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val saved = ui.saved
                        if (saved == null) {
                            // Satu lagu (tautan lagu): memutar adalah tujuan utama, menyimpan ke Pustaka pilihan kedua.
                            val one = ui.tracks.size == 1
                            MvButton(
                                text = stringResource(if (one) R.string.shareimport_play_song else R.string.shareimport_save),
                                onClick = if (one) ({ onPlay(ui.tracks) }) else model::save,
                                enabled = one || !ui.saving,
                                loading = !one && ui.saving,
                                large = true,
                                leadingIcon = if (one) null else LibraryIcons.FolderInput,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            MvButton(
                                text = stringResource(if (one) R.string.shareimport_save_song else R.string.shareimport_play),
                                onClick = if (one) model::save else ({ onPlay(ui.tracks) }),
                                enabled = !one || !ui.saving,
                                loading = one && ui.saving,
                                variant = MvButtonVariant.Secondary,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (ui.saveFailed) BasicText(stringResource(R.string.shareimport_save_failed), style = MvTheme.type.caption.copy(color = c.danger))
                        } else {
                            BasicText(
                                text =
                                    if (saved.merged) {
                                        stringResource(R.string.shareimport_merged, saved.name, saved.added)
                                    } else {
                                        stringResource(R.string.shareimport_saved, saved.name, saved.added)
                                    },
                                style = MvTheme.type.bodyMedium.copy(color = c.ink),
                            )
                            MvButton(
                                text = stringResource(R.string.shareimport_open),
                                onClick = { onOpenPlaylist(saved.playlistId) },
                                large = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        BasicText(
                            stringResource(R.string.shareimport_note),
                            style = MvTheme.type.caption.copy(color = c.inkMuted),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
                // Kunci = urutan: playlist bagikan boleh memuat lagu/episode yang sama dua kali, dan LazyColumn menolak kunci kembar.
                itemsIndexed(ui.tracks.take(PREVIEW_ROWS), key = { index, _ -> "t$index" }) { _, track -> PreviewRow(track) }
                if (ui.tracks.size > PREVIEW_ROWS) {
                    item(key = "more") {
                        BasicText(
                            stringResource(R.string.shareimport_more, ui.tracks.size - PREVIEW_ROWS),
                            style = MvTheme.type.caption.copy(color = c.inkMuted),
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun errorText(error: ImportShareError): String =
    stringResource(
        when (error) {
            ImportShareError.NotFound -> R.string.shareimport_err_not_found
            ImportShareError.RateLimited -> R.string.shareimport_err_rate
            ImportShareError.Invalid -> R.string.shareimport_err_invalid
            ImportShareError.Unsupported -> R.string.shareimport_err_unsupported
            ImportShareError.Offline -> R.string.shareimport_err_offline
            ImportShareError.Timeout -> R.string.shareimport_err_timeout
            ImportShareError.ServerNotReady -> R.string.shareimport_err_not_ready
            ImportShareError.KeyRejected -> R.string.shareimport_err_key
            ImportShareError.ServerDown -> R.string.shareimport_err_down
            ImportShareError.Generic -> R.string.shareimport_err_generic
        },
    )

/** Galat yang masuk akal diulang (koneksi/server sementara); sisanya tidak membaik dengan menekan lagi. */
private val RETRYABLE_IMPORT_ERRORS =
    setOf(
        ImportShareError.Offline,
        ImportShareError.Timeout,
        ImportShareError.ServerDown,
        ImportShareError.RateLimited,
        ImportShareError.Generic,
    )

@Composable
private fun PreviewRow(track: Track) {
    val c = MvTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvCoverArt(size = 44.dp) { CoverImage(track.coverUrl, track.title + track.artistText) }
        Column(Modifier.weight(1f)) {
            BasicText(track.title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (track.artistText.isNotBlank()) {
                BasicText(track.artistText, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
