package com.musicverse.app.ui.downloads

import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.musicverse.app.designsystem.smoothScrollToTop
import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import com.musicverse.app.designsystem.MvToastPill
import com.musicverse.app.designsystem.MvPresence
import com.musicverse.app.designsystem.MvTopNotice
import com.musicverse.app.designsystem.mvItem
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import com.musicverse.app.designsystem.MvIconButton
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.shell.ShellIcons
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.ui.library.NoticeBar
import com.musicverse.app.ui.library.PlaylistPickerModel
import com.musicverse.app.ui.library.PlaylistToolsModel
import com.musicverse.app.ui.library.rememberPlaylistSheets
import com.musicverse.app.ui.library.rememberPlaylistToolSheets
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.formatBytes
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.SettingsSection

/** Tindakan keluar dari layar Unduhan (navigasi dan pemutaran). */
class DownloadsActions(
    val navigate: (AppRoute) -> Unit,
    val playTracks: (List<Track>, Int) -> Unit,
    /** Alamat berkas sampul unduhan; null = sampul cadangan. */
    val coverOf: (Download) -> String?,
)

/**
 * Layar Unduhan (Fase 24.5; legacy `DownloadsSection`, PAR-DL-*, PAR-LOC-*). Urutan = legacy: judul + ringkasan, tautan
 * "Pengaturan unduhan", toolbar + antrean aktif ([transferItems]), folder "Lokal" ([localFolderItems]), lalu daftar
 * terunduh per playlist + "Lagu satuan" ([downloadedItems]). Semua keputusan tampilan ada di `shared/downloads`.
 *
 * Hasil hapus dan coba ulang dikabarkan lewat pil notifikasi atas ([MvToastPill], legacy `showToast`); pesan dari sheet
 * pindah/cari manual lewat [NoticeBar], sama dengan Pustaka. Keduanya turun dari atas layar ([MvTopNotice]).
 */
@Composable
fun DownloadsScreen(
    model: DownloadsModel,
    local: LocalFolderModel,
    picker: PlaylistPickerModel,
    tools: PlaylistToolsModel,
    contentPadding: PaddingValues,
    actions: DownloadsActions,
    modifier: Modifier = Modifier,
    scrollToTopTick: Int = 0,
    /** Lagu + status pemutar sekarang, untuk menandai baris yang sedang diputar. */
    playback: com.musicverse.shared.domain.player.PlaybackState = com.musicverse.shared.domain.player.PlaybackState(),
    onTogglePlayPause: () -> Unit = {},
) {
    val context = LocalContext.current
    val gutter = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val listState = remember { LazyListState() }
    val downloadedUi = rememberDownloadedUi()
    val localUi = rememberLocalFolderUi()

    val state by model.state.collectAsState(initial = null)
    val localState by local.state.collectAsState()
    val deniedAfterAsk by local.deniedAfterAskState.collectAsState()
    val posted by model.notice.collectAsState()
    // Pesan hapus: (nomor urut, teks); nomor urut membuat pesan yang sama berturut-turut tetap memicu tampilan ulang.
    var toast by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var toastSeq by remember { mutableIntStateOf(0) }
    val showToast: (String) -> Unit = { text -> toast = ++toastSeq to text }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(3_000)
            toast = null
        }
    }

    LaunchedEffect(Unit) { local.onScreenOpened() }
    LaunchedEffect(scrollToTopTick) { if (scrollToTopTick > 0) listState.smoothScrollToTop() }
    // Kembali dari pengaturan aplikasi (izin audio) = pindai ulang bila izin sudah diberikan.
    // Activity adalah LifecycleOwner; tanpa ketergantungan lifecycle-runtime-compose **[I]**.
    DisposableEffect(context) {
        val lifecycle = (context as? LifecycleOwner)?.lifecycle
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) local.onAppResumed() }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }

    val sheets = rememberPlaylistSheets(picker, model::post)
    val toolSheets = rememberPlaylistToolSheets(tools, model::post)
    val removeOne: (Download) -> Unit = { d ->
        model.removeOne(d) { n -> showToast(removedText(context, n, d.bytes)) }
    }
    val menu = rememberDownloadRowMenu(sheets, toolSheets, actions.playTracks, removeOne)
    val nowPlaying = remember(playback.currentTrack, playback.status, onTogglePlayPause) { DownloadsNowPlaying(playback.currentTrack, playback.status, onTogglePlayPause) }

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 72.dp,
                ),
            // Jarak antarbagian mengikuti legacy dan dipasang per item (bukan spacedBy): mv-list tanpa celah antarbaris,
            // judul mb-4, tautan mb-3, toolbar mb-2, kartu antrean space-y-2, antarbagian space-y-5 (lihat docs/catatan/CATATAN-UKURAN-UI-legacy.md).
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            item(key = "dl-title") { Box(mvItem()) {
                Row(Modifier.fillMaxWidth().padding(start = gutter, end = gutter - 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BasicText(
                            stringResource(R.string.downloads_title),
                            style = MvTheme.type.pageTitle.copy(color = MvTheme.colors.ink),
                            modifier = Modifier.semantics { heading() },
                        )
                        val summary = state?.summary
                        BasicText(
                            if (summary != null && summary.count > 0) {
                                stringResource(R.string.downloads_summary, summary.count, formatBytes(summary.bytes))
                            } else {
                                stringResource(R.string.downloads_summary_empty)
                            },
                            style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                        )
                    }
                    MvIconButton(ShellIcons.Settings, stringResource(R.string.settings_downloads_button), onClick = { actions.navigate(AppRoute.Settings(SettingsSection.Downloads)) })
                }
             }}
            val s = state
            if (s != null) {
                // Pilih manual dari baris yang gagal = langsung mengulang unduhannya (tanpa menekan "Coba lagi" lagi).
                transferItems(s, model, gutter) { row -> toolSheets.manualSearch(row.job.track) { model.retry(row.key) } }
            }
            if (s != null) {
                downloadedItems(
                    state = s,
                    ui = downloadedUi,
                    gutter = gutter,
                    playTracks = actions.playTracks,
                    onRowMenu = menu::show,
                    onRemoveGroup = { confirm ->
                        model.confirmRemove(confirm) { n -> showToast(removedText(context, n, confirm.bytes)) }
                    },
                    coverOf = actions.coverOf,
                    nowPlaying = nowPlaying,
                )
            }
            item(key = "local-gap") { androidx.compose.foundation.layout.Spacer(Modifier.height(24.dp)) }
            localFolderItems(
                state = localState,
                ui = localUi,
                model = local,
                deniedAfterAsk = deniedAfterAsk,
                gutter = gutter,
                playTracks = actions.playTracks,
                onRowMenu = menu::showLocal,
                nowPlaying = nowPlaying,
            )
        }
        MvTopNotice(posted, onDismiss = model::dismissNotice) { p ->
            NoticeBar(
                posted = p,
                onUndo = {},
                onDismiss = model::dismissNotice,
            )
        }
        MvTopNotice(toast, onDismiss = { toast = null }) { (_, text) -> MvToastPill(text) }
    }
}

private fun removedText(
    context: android.content.Context,
    count: Int?,
    bytes: Long,
): String =
    if (count == null) {
        context.getString(R.string.downloads_removing_failed)
    } else {
        context.getString(R.string.dl_removed_toast, count, formatBytes(bytes))
    }

