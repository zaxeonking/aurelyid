package com.musicverse.app.ui.library

import com.musicverse.app.designsystem.collectAsStateCached
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.LocalMvOverlays
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvOverlayController
import com.musicverse.app.designsystem.MvSheetAction
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.domain.playlist.isLikedPlaylistId
import com.musicverse.shared.domain.playlist.MAX_USER_PLAYLIST_NAME
import com.musicverse.shared.domain.playlist.TransferMode
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.library.LibraryNotice
import com.musicverse.shared.library.PickerBlock
import com.musicverse.shared.library.PickerRow
import com.musicverse.shared.library.addPickerRows
import com.musicverse.shared.library.transferPickerRows
import com.musicverse.shared.library.transferWanted
import com.musicverse.shared.search.PODCAST_TRACK_PREFIX

/**
 * Pintu masuk sheet pilih-playlist (Fase 22.4). Satu objek per halaman pemanggil; hasil sukses diteruskan ke
 * [onNotice] (pesan halaman), galat tampil di dalam sheet. Tombol Kembali dan scrim menutup sheet (`MvOverlayHost`).
 * Legacy memakai komponen terpisah (`AddToPlaylistSheet`, `TrackTransferSheet`, `PlaylistTransferPanel`,
 * `MoveDownloadSheet`); di sini tiga di antaranya berbagi isi karena aturannya sama (D22-11 **[?]**).
 */
class PlaylistSheets internal constructor(
    private val overlays: MvOverlayController,
    private val picker: PlaylistPickerModel,
    private val onNotice: (LibraryNotice) -> Unit,
    private val titles: Titles,
) {
    internal class Titles(
        val add: String,
        val transfer: String,
        val moveDownload: String,
        val save: String,
    )

    /** "Tambah ke playlist" untuk [tracks] (satu atau banyak), dengan formulir "Playlist baru". */
    fun addTo(
        tracks: List<Track>,
        /** Dipanggil hanya setelah lagu BERHASIL masuk (bukan saat sheet ditutup begitu saja), mis. keluar dari mode pilih. */
        onDone: () -> Unit = {},
    ) {
        if (tracks.isEmpty()) return
        overlays.showSheet(titles.add) { dismiss ->
            AddToAutoContent(
                picker,
                tracks,
                heading = titles.add,
                onNotice = { n ->
                    onNotice(n)
                    onDone()
                },
                dismiss = dismiss,
            )
        }
    }

    /**
     * Pilihan simpan artis/album dari Spotify/YouTube Music: masukkan ke playlist yang sudah ada (atau buat baru di
     * pemilih), atau [onSaveDirect] = simpan langsung sebagai playlist sendiri.
     */
    fun chooseSave(
        tracks: List<Track>,
        onSaveDirect: () -> Unit,
        album: Boolean = false,
        podcast: Boolean = false,
    ) {
        if (tracks.isEmpty()) return
        overlays.showSheet(titles.save) { dismiss ->
            Column(Modifier.fillMaxWidth()) {
                SheetHeading(titles.save)
                MvSheetAction(
                    label = stringResource(if (podcast) R.string.remote_save_into_podcast else R.string.remote_save_into_playlist),
                    hint = stringResource(if (podcast) R.string.remote_save_into_podcast_hint else R.string.remote_save_into_playlist_hint),
                    keepHint = true,
                    icon = MvIcons.ListMusic,
                    onClick = {
                        dismiss()
                        addTo(tracks)
                    },
                )
                MvSheetAction(
                    label = stringResource(if (podcast) R.string.remote_save_to_podcasts else if (album) R.string.remote_save_to_albums else R.string.remote_save_direct),
                    hint = stringResource(if (podcast) R.string.remote_save_to_podcasts_hint else if (album) R.string.remote_save_to_albums_hint else R.string.remote_save_direct_hint),
                    keepHint = true,
                    icon = MvIcons.Music,
                    onClick = {
                        dismiss()
                        onSaveDirect()
                    },
                )
            }
        }
    }

    /**
     * Salin/pindah dari [from]: [trackIds] null = seluruh playlist (`PlaylistTransferPanel`), selain itu lagu terpilih
     * (`TrackTransferSheet`). [onTransferred] dipanggil setelah sukses (mis. keluar dari mode pilih).
     */
    fun transfer(
        from: UserPlaylist,
        trackIds: Set<String>?,
        mode: TransferMode? = null,
        onTransferred: () -> Unit = {},
    ) {
        if (transferWanted(from, trackIds).isEmpty()) return
        overlays.showSheet(titles.transfer) { dismiss ->
            TransferContent(
                picker, from, trackIds,
                heading = transferHeading(mode, trackIds == null, podcast = false) ?: titles.transfer,
                podHeading = transferHeading(mode, trackIds == null, podcast = true) ?: stringResource(R.string.transfer_pod_title),
                onNotice = onNotice, onTransferred = onTransferred, dismiss = dismiss, fixedMode = mode,
            )
        }
    }

    /**
     * `MoveDownloadSheet` (PAR-DL-04, "Pindahkan <judul> ke playlist"). Dianggap sama dengan menambah lagu unduhan ke
     * playlist; berkas unduhan tidak dipindah atau diubah (D22-12 **[?]**: legacy belum dibaca).
     */
    fun moveDownload(download: Download) {
        overlays.showSheet(titles.moveDownload) { dismiss ->
            AddToPlaylistContent(
                picker,
                listOf(download.track),
                heading = stringResource(R.string.dl_move_heading, download.track.title),
                onNotice = onNotice,
                dismiss = dismiss,
                showNewForm = true,
            )
        }
    }
}

/** Judul sheet bila mode sudah dipilih (tombol Salin / Pindahkan terpisah, legacy `TrackTransferSheet`); null = pilih di dalam sheet. */
@Composable
private fun transferHeading(
    mode: TransferMode?,
    all: Boolean,
    podcast: Boolean,
): String? =
    when {
        mode == null -> null
        mode == TransferMode.Copy -> stringResource(if (podcast) R.string.transfer_pod_title_copy else R.string.transfer_title_copy)
        all -> stringResource(if (podcast) R.string.transfer_pod_title_move_all else R.string.transfer_title_move_all)
        else -> stringResource(if (podcast) R.string.transfer_pod_title_move else R.string.transfer_title_move)
    }

@Composable
fun rememberPlaylistSheets(
    picker: PlaylistPickerModel,
    onNotice: (LibraryNotice) -> Unit,
): PlaylistSheets {
    val overlays = LocalMvOverlays.current
    val titles =
        PlaylistSheets.Titles(
            add = stringResource(R.string.sheet_add_title),
            transfer = stringResource(R.string.transfer_title),
            moveDownload = stringResource(R.string.dl_move_title),
            save = stringResource(R.string.remote_save_title),
        )
    return remember(overlays, picker, onNotice, titles.add, titles.transfer, titles.moveDownload, titles.save) {
        PlaylistSheets(overlays, picker, onNotice, titles)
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
private fun SheetError(notice: LibraryNotice?) {
    if (notice == null) return
    BasicText(
        libraryNoticeText(notice),
        style = MvTheme.type.bodyMedium.copy(color = MvTheme.colors.danger),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun pickerHint(
    row: PickerRow,
    podcast: Boolean,
): String =
    when (row.block) {
        PickerBlock.AlreadyHas -> stringResource(if (podcast) R.string.sheet_pod_hint_has else R.string.sheet_hint_has)
        PickerBlock.Full -> stringResource(R.string.sheet_hint_full)
        PickerBlock.None ->
            if (row.present > 0) {
                stringResource(if (podcast) R.string.sheet_pod_hint_partial else R.string.sheet_hint_partial, row.playlist.tracks.size, row.present)
            } else {
                stringResource(if (podcast) R.string.podcasts_episode_count else R.string.library_track_count, row.playlist.tracks.size)
            }
    }

@Composable
private fun PickerRows(
    rows: List<PickerRow>,
    podcast: Boolean = false,
    onPick: (UserPlaylist) -> Unit,
) {
    rows.forEach { row ->
        MvSheetAction(
            label = row.playlist.name,
            hint = pickerHint(row, podcast),
            keepHint = true,
            icon = if (isLikedPlaylistId(row.playlist.id)) MvIcons.Heart else MvIcons.Music,
            enabled = row.enabled,
            onClick = { onPick(row.playlist) },
        )
    }
}

/**
 * Isi "Tambah ke playlist": daftar Playlist saya (baris yang tak bisa dipilih diberi petunjuk) + formulir playlist baru
 * yang langsung diisi [tracks]. Isi sheet dikumpulkan dari repositori supaya playlist baru langsung muncul.
 */
@Composable
internal fun AddToPlaylistContent(
    picker: PlaylistPickerModel,
    tracks: List<Track>,
    heading: String,
    onNotice: (LibraryNotice) -> Unit,
    dismiss: () -> Unit,
    showNewForm: Boolean = true,
) {
    val lists by picker.playlists.collectAsStateCached("sheets.lists", emptyList())
    var error by remember { mutableStateOf<LibraryNotice?>(null) }
    val rows = remember(lists, tracks) { addPickerRows(lists, tracks) }
    val finish: (PickerOutcome) -> Unit = { outcome ->
        if (outcome.ok) {
            onNotice(outcome.notice)
            dismiss()
        } else {
            error = outcome.notice
        }
    }
    Column(Modifier.fillMaxWidth()) {
        SheetHeading(heading, if (tracks.size > 1) stringResource(R.string.library_track_count, tracks.size) else null)
        PickerRows(rows) { target -> picker.add(target, tracks, finish) }
        if (showNewForm) {
            Column(Modifier.padding(top = 8.dp)) {
                SheetHeading(stringResource(R.string.sheet_new_title))
                NewPlaylistForm(onSubmit = { name -> picker.createAndAdd(name, tracks, finish) }, modifier = Modifier.padding(horizontal = 12.dp))
            }
        }
        SheetError(error)
    }
}

/**
 * "Tambah ke ..." yang sadar podcast: bila SEMUA [tracks] episode podcast (id `ytpod:` atau sudah ada di salah satu podcast),
 * yang ditawarkan podcast (dan "Podcast baru"), bukan playlist biasa. Tautan di bawahnya membuka playlist biasa bila perlu.
 */
@Composable
internal fun AddToAutoContent(
    picker: PlaylistPickerModel,
    tracks: List<Track>,
    heading: String,
    onNotice: (LibraryNotice) -> Unit,
    dismiss: () -> Unit,
) {
    val data by picker.withPodcastIds.collectAsStateCached("sheets.withPodcastIds.1", emptyList<UserPlaylist>() to emptySet<String>())
    var asPlaylist by remember { mutableStateOf(false) }
    val (lists, podcastIds) = data
    val podcasts = remember(lists, podcastIds) { lists.filter { it.id in podcastIds && it.id != LIKED_ID } }
    val knownEpisode = remember(podcasts, tracks) { podcasts.flatMap { p -> p.tracks.map { it.id } }.toSet() }
    val isPodcast = remember(tracks, knownEpisode) { tracks.all { it.id.value.startsWith(PODCAST_TRACK_PREFIX) || it.id in knownEpisode } }
    if (!isPodcast || asPlaylist) {
        AddToPlaylistContent(picker, tracks, heading = heading, onNotice = onNotice, dismiss = dismiss)
        return
    }
    var error by remember { mutableStateOf<LibraryNotice?>(null) }
    val rows = remember(podcasts, tracks) { addPickerRows(podcasts, tracks) }
    val finish: (PickerOutcome) -> Unit = { outcome ->
        if (outcome.ok) {
            onNotice(outcome.notice)
            dismiss()
        } else {
            error = outcome.notice
        }
    }
    Column(Modifier.fillMaxWidth()) {
        SheetHeading(stringResource(R.string.sheet_add_podcast_title))
        PickerRows(rows, podcast = true) { target -> picker.add(target, tracks, finish) }
        Column(Modifier.padding(top = 8.dp)) {
            SheetHeading(stringResource(R.string.sheet_new_podcast_title))
            NewPlaylistForm(onSubmit = { name -> picker.createPodcastAndAdd(name, tracks, finish) }, modifier = Modifier.padding(horizontal = 12.dp))
        }
        MvSheetAction(
            label = stringResource(R.string.sheet_podcast_use_playlist),
            icon = MvIcons.ListMusic,
            onClick = { asPlaylist = true },
        )
        SheetError(error)
    }
}

/** Isi salin/pindah: pilih Salin atau Pindahkan, lalu playlist tujuan (playlist asal tidak ditawarkan). */
@Composable
internal fun TransferContent(
    picker: PlaylistPickerModel,
    from: UserPlaylist,
    trackIds: Set<String>?,
    heading: String,
    onNotice: (LibraryNotice) -> Unit,
    onTransferred: () -> Unit,
    dismiss: () -> Unit,
    fixedMode: TransferMode? = null,
    /** Judul bila asalnya podcast. */
    podHeading: String = heading,
) {
    // Podcast dan playlist dipisah: dari podcast hanya podcast lain yang jadi tujuan, dari playlist hanya playlist biasa.
    val data by picker.withPodcastIds.collectAsStateCached("sheets.withPodcastIds.2", emptyList<UserPlaylist>() to emptySet<String>())
    val (everything, podcastIds) = data
    val isPod = remember(from, podcastIds) { isPodcastPlaylist(from, podcastIds) }
    val lists = remember(everything, podcastIds, isPod) { everything.filter { (it.id in podcastIds) == isPod } }
    var mode by remember { mutableStateOf(fixedMode ?: TransferMode.Copy) }
    var error by remember { mutableStateOf<LibraryNotice?>(null) }
    val live = everything.firstOrNull { it.id == from.id } ?: from
    val wanted = remember(live, trackIds) { transferWanted(live, trackIds) }
    val rows = remember(lists, from.id, wanted) { transferPickerRows(lists, from.id, wanted) }
    Column(Modifier.fillMaxWidth()) {
        SheetHeading(
            if (isPod) podHeading else heading,
            if (trackIds == null) {
                stringResource(if (isPod) R.string.transfer_pod_subject_all else R.string.transfer_subject_all, wanted.size)
            } else {
                stringResource(if (isPod) R.string.transfer_pod_subject_some else R.string.transfer_subject_some, wanted.size)
            },
        )
        if (fixedMode == null) Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MvButton(
                stringResource(R.string.transfer_mode_copy),
                onClick = { mode = TransferMode.Copy },
                variant = if (mode == TransferMode.Copy) MvButtonVariant.Primary else MvButtonVariant.Secondary,
                modifier = Modifier.weight(1f),
            )
            MvButton(
                stringResource(R.string.transfer_mode_move),
                onClick = { mode = TransferMode.Move },
                variant = if (mode == TransferMode.Move) MvButtonVariant.Primary else MvButtonVariant.Secondary,
                modifier = Modifier.weight(1f),
            )
        }
        if (rows.isEmpty()) {
            BasicText(
                stringResource(if (isPod) R.string.transfer_pod_no_target else R.string.transfer_no_target),
                style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                modifier = Modifier.padding(12.dp),
            )
        }
        PickerRows(rows, podcast = isPod) { target ->
            picker.transfer(from.id, target, trackIds, mode, podcast = isPod) { outcome ->
                if (outcome.ok) {
                    onNotice(outcome.notice)
                    onTransferred()
                    dismiss()
                } else {
                    error = outcome.notice
                }
            }
        }
        SheetError(error)
    }
}

/**
 * Formulir buat playlist (legacy `NewPlaylistForm`, PAR-MYPL-01): kolom "Nama playlist" (maks. 60) + "Buat". Tombol
 * tetap aktif untuk nama kosong: penolakan datang dari repositori sebagai "Nama atau data tidak valid" (parity legacy).
 */
@Composable
fun NewPlaylistForm(
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    var draft by remember { mutableStateOf("") }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .weight(1f)
                .clip(MvTheme.shapes.control)
                .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.control)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (draft.isEmpty()) {
                BasicText(stringResource(R.string.library_new_placeholder), style = MvTheme.type.body.copy(color = c.inkMuted))
            }
            BasicTextField(
                value = draft,
                onValueChange = { draft = it.take(MAX_USER_PLAYLIST_NAME) },
                singleLine = true,
                textStyle = MvTheme.type.body.copy(color = c.ink),
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        MvButton(stringResource(R.string.library_new_create), onClick = { onSubmit(draft) })
    }
}
