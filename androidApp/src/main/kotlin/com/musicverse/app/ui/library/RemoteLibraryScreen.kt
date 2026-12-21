@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.musicverse.app.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.download.local.localTextComparator
import com.musicverse.shared.library.LibraryNotice
import com.musicverse.shared.library.RemoteSort
import com.musicverse.shared.library.SelectionState
import com.musicverse.shared.library.arrangeRemoteRefs
import com.musicverse.shared.library.next
import com.musicverse.shared.library.summarizeAvailability
import com.musicverse.shared.library.unavailableTracks
import com.musicverse.shared.search.FollowedArtist
import com.musicverse.shared.search.isFollowingArtist
import com.musicverse.shared.sync.SkipReason
import com.musicverse.shared.sync.RemotePlaylistRef
import com.musicverse.shared.sync.SyncProvider

/** Daftar dengan kurang dari ini tidak menampilkan kolom cari + urut (tidak berguna dan memakan ruang). */
private const val SEARCH_MIN_ITEMS = 6

/**
 * Halaman `/remote/<layanan>`: daftar playlist di akun Spotify atau YouTube Music. Ketuk playlist = lihat isinya;
 * tombol "Tambah ke Pustaka" (atau "Sinkron ulang" bila playlist sudah ada di Pustaka) ada DI DALAM playlist yang terbuka. Belum masuk = tombol Connect ke layar Akun.
 */
@Composable
fun RemoteLibraryScreen(
    provider: SyncProvider,
    model: RemoteLibraryModel,
    tools: PlaylistToolsModel,
    picker: PlaylistPickerModel,
    followed: List<FollowedArtist>,
    onToggleFollow: (Artist) -> Unit,
    isOnline: () -> Boolean,
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    onConnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui by model.ui.collectAsState()
    LaunchedEffect(provider) { model.show(provider) }
    val open = ui.open
    // Kembali saat playlist terbuka = tutup playlist dulu (terdaftar setelah BackHandler shell, jadi jalan lebih dulu).
    BackHandler(enabled = open != null) { model.close() }

    val c = MvTheme.colors
    val start = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val end = contentPadding.calculateEndPadding(LayoutDirection.Ltr)
    val name = stringResource(com.musicverse.app.ui.settings.providerNameRes(provider))

    // Playlist terbuka: tampilan sama seperti playlist layar penuh di Pustaka (hero mosaik, tombol bulat, baris lagu).
    if (open != null) {
        // Cek audio otomatis begitu isi playlist Spotify/YouTube Music termuat, sama seperti playlist yang diimpor lewat
        // tautan di Cari (PAR-LIB-07). Berjalan di scope aplikasi; membuka lagi playlist yang sama tidak mengulang dari nol.
        val loaded = (open.tracks as? RemoteLoad.Ready)?.value
        val checkTracks = remember(loaded) { loaded.orEmpty().map { it.track } }
        val availability by tools.availability.collectAsState()
        // libraryNoticeText adalah @Composable: tidak boleh dipanggil dari lambda `post`. Simpan notisnya, ubah jadi teks
        // saat komposisi.
        var toolNoticeRaw by remember { mutableStateOf<LibraryNotice?>(null) }
        val toolNotice = toolNoticeRaw?.let { libraryNoticeText(it) }
        val postToolNotice = remember { { n: LibraryNotice -> toolNoticeRaw = n } }
        val toolSheets = rememberPlaylistToolSheets(tools, postToolNotice)
        // Artis: "Tambah ke Pustaka" = pilih playlist yang sudah ada (atau buat baru di dalam pemilih), seperti Spotify.
        val playlistSheets = rememberPlaylistSheets(picker, postToolNotice)
        // Mode pilih lagu (kunci = indeks lagu). Kembali saat mode menyala = keluar dari mode dulu, bukan menutup playlist.
        var selection by remember(open.ref.id) { mutableStateOf(SelectionState<Int>()) }
        BackHandler(enabled = selection.active) { selection = selection.exit() }
        val artist = if (open.isArtist) model.followTarget(open.ref) else null
        val following = artist != null && isFollowingArtist(followed, artist)
        LaunchedEffect(open.ref.id, checkTracks.size) {
            if (checkTracks.isEmpty()) {
                tools.clearAvailability()
            } else if (isOnline()) {
                tools.ensureAvailabilityCheck("remote:${provider.name}:${open.ref.id}:${checkTracks.size}", checkTracks)
            }
        }
        DisposableEffect(Unit) { onDispose { tools.clearAvailability() } }
        val availSummary = remember(checkTracks, availability) { summarizeAvailability(checkTracks, availability) }
        val needsAttention = checkTracks.isNotEmpty() && availSummary.finished && (availSummary.unavailable > 0 || availSummary.unknown > 0)
        val availabilityPanel: (@Composable () -> Unit)? =
            if (checkTracks.isEmpty()) {
                null
            } else {
                {
                    val offline = !isOnline()
                    if (offline || availability.isNotEmpty()) {
                        AvailabilityPanel(
                            summary = availSummary,
                            offline = offline,
                            missing = unavailableTracks(checkTracks, availability),
                            onRerun = { tools.checkAvailability(checkTracks) },
                            onManual = toolSheets::manualSearch,
                            modifier = Modifier.padding(horizontal = start + 16.dp),
                            compact = true,
                        )
                    }
                }
            }
        RemotePlaylistDetail(
            open = open,
            providerName = name,
            contentPadding = contentPadding,
            gutter = start + 16.dp,
            message = ui.message?.let { messageText(it, provider) } ?: toolNotice,
            failDetail = ui.failDetail,
            availability = availabilityPanel,
            onBack = model::close,
            onConsumeMessage = {
                toolNoticeRaw = null
                model.consumeMessage()
            },
            onConnect = onConnect,
            onRetry = model::retryOpen,
            onAdd = {
                // Artis & Album: pilih masuk ke playlist (atau buat baru) atau simpan langsung. Album: pilihan selalu ada, juga
                // setelah tersimpan; "langsung" = ke bagian Album (menambah lagu yang belum ada bila sudah tersimpan).
                if (open.isArtist || open.isAlbum) {
                    playlistSheets.chooseSave(checkTracks, onSaveDirect = model::addToLibrary, album = open.isAlbum)
                } else {
                    model.addToLibrary()
                }
            },
            artist = artist,
            following = following,
            onToggleFollow = { artist?.let(onToggleFollow) },
            modifier = modifier,
            needsAttention = needsAttention,
            selection = selection,
            onSelectionChange = { selection = it },
            // Semua lagu playlist ini -> playlist MusicVerse yang sudah ada (atau buat baru di dalam pemilih).
            onAddAllToPlaylist = { playlistSheets.addTo(checkTracks) },
            // Hanya lagu yang dicentang; sukses = keluar dari mode pilih. Lagu yang sudah ada di playlist tujuan dilewati.
            onAddSelectedToPlaylist = {
                val picked = selection.selected.sorted().mapNotNull { loaded?.getOrNull(it)?.track }
                playlistSheets.addTo(picked) { selection = selection.exit() }
            },
        )
        return
    }

    val tabs =
        buildList {
            add(RemoteTab.Playlists to R.string.remote_tab_playlists)
            if (ui.hasAlbums) add(RemoteTab.Albums to R.string.remote_tab_albums)
            if (ui.hasArtists) add(RemoteTab.Artists to R.string.remote_tab_artists)
            if (ui.hasPodcasts) add(RemoteTab.Podcasts to R.string.remote_tab_podcasts)
        }
    val gutter = start + 16.dp
    val (load, retry, emptyText) =
        when (ui.tab) {
            RemoteTab.Playlists -> Triple(ui.playlists, model::loadList, R.string.remote_empty)
            RemoteTab.Albums -> Triple(ui.albums, model::loadAlbums, R.string.remote_empty_albums)
            RemoteTab.Artists -> Triple(ui.artists, model::loadArtists, R.string.remote_empty_artists)
            RemoteTab.Podcasts -> Triple(ui.podcasts, model::loadPodcasts, R.string.remote_empty_podcasts)
        }
    val ready = (load as? RemoteLoad.Ready)?.value
    // Cari: kosong lagi tiap pindah kategori. Urut: diingat per layanan.
    var query by remember(provider, ui.tab) { mutableStateOf("") }
    var sort by rememberSaveable(provider) { mutableStateOf(RemoteSort.Default) }
    val nameOrder = remember { localTextComparator() }
    val shown = remember(ready, query, sort) { ready?.let { arrangeRemoteRefs(it, query, sort, nameOrder) } }
    val countRes =
        when (ui.tab) {
            RemoteTab.Playlists -> R.string.remote_count_playlists
            RemoteTab.Albums -> R.string.remote_count_albums
            RemoteTab.Artists -> R.string.remote_count_artists
            RemoteTab.Podcasts -> R.string.remote_count_podcasts
        }
    val brand = com.musicverse.app.ui.settings.providerBrandColor(provider)
    val savedText = stringResource(if (ui.tab == RemoteTab.Artists) R.string.remote_artist_followed else R.string.remote_status_in_library)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding =
            // Tanpa jarak mendatar: baris membentang sampai tepi layar; kepala/pesan/tab memakai [gutter] sendiri.
            PaddingValues(
                top = contentPadding.calculateTopPadding() + 4.dp,
                bottom = contentPadding.calculateBottomPadding() + 32.dp,
            ),
    ) {
        // Tombol kembali menempel di atas saat daftar digulir (tombol yang sama, bukan salinan).
        stickyHeader(key = "top") { RemoteTopBar(title = stringResource(R.string.nav_library), gutter = gutter, onBack = onUp) }
        item(key = "head") {
            Column(Modifier.padding(start = gutter, end = end + 16.dp, top = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Identitas layanan: satu titik warna merek di depan judul (hijau Spotify / merah YouTube Music).
                    Box(Modifier.size(10.dp).background(brand, CircleShape))
                    BasicText(name, style = MvTheme.type.settingsTitle.copy(color = c.ink))
                }
                if (ready != null) {
                    BasicText(stringResource(countRes, ready.size), style = MvTheme.type.caption.copy(color = c.inkMuted))
                }
            }
        }
        if (tabs.size > 1) item(key = "tabs") { RemoteTabs(tabs, ui.tab, model::selectTab, gutter) }
        ui.message?.let { m ->
            item(key = "msg") {
                Box(Modifier.padding(top = 12.dp)) {
                    RemoteNotice(
                        messageText(m, provider),
                        gutter,
                        model::consumeMessage,
                        isError = m == RemoteLibraryMessage.Failed || m == RemoteLibraryMessage.Network || m == RemoteLibraryMessage.NeedsLogin,
                    )
                }
            }
        }
        if (ready != null && ready.size >= SEARCH_MIN_ITEMS) {
            item(key = "search") {
                RemoteSearchSort(
                    query = query,
                    onQuery = { query = it },
                    sort = sort,
                    onSort = { sort = sort.next() },
                    countText = stringResource(countRes, shown?.size ?: ready.size),
                    gutter = gutter,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        if (ui.tab == RemoteTab.Artists && ready?.isNotEmpty() == true) {
            item(key = "follow-all") {
                Box(Modifier.padding(horizontal = gutter).padding(top = 12.dp)) {
                    MvButton(
                        text = stringResource(R.string.remote_follow_all_artists),
                        onClick = model::followAllArtists,
                        modifier = Modifier.fillMaxWidth(),
                        variant = MvButtonVariant.Secondary,
                        loading = ui.followingAll,
                    )
                }
            }
        }
        item(key = "gap") { Box(Modifier.size(4.dp)) }
        listBody(
            load = load,
            shown = shown,
            query = query,
            failDetail = ui.failDetail,
            onConnect = onConnect,
            onRetry = retry,
            onOpen = model::open,
            emptyText = emptyText,
            gutter = gutter,
            round = ui.tab == RemoteTab.Artists,
            saved = ui.saved,
            savedText = savedText,
        )
    }
}

private fun LazyListScope.listBody(
    load: RemoteLoad<List<RemotePlaylistRef>>,
    shown: List<RemotePlaylistRef>?,
    query: String,
    failDetail: String?,
    onConnect: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (RemotePlaylistRef) -> Unit,
    emptyText: Int,
    gutter: Dp,
    round: Boolean,
    saved: Set<String>,
    savedText: String,
) {
    when (load) {
        RemoteLoad.Loading -> item(key = "state") { RemoteSkeletonRows(gutter, round) }
        RemoteLoad.NeedsLogin ->
            item(key = "state") {
                RemoteMessageBlock(MvIcons.Music, stringResource(R.string.remote_needs_login), gutter, actionLabel = stringResource(R.string.settings_account_connect), onAction = onConnect)
            }
        RemoteLoad.Network ->
            item(key = "state") {
                RemoteMessageBlock(LibraryIcons.AlertCircle, stringResource(R.string.remote_msg_network), gutter, actionLabel = stringResource(R.string.remote_retry), onAction = onRetry, tint = MvTheme.colors.danger)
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
                    tint = MvTheme.colors.danger,
                )
            }
        is RemoteLoad.Ready ->
            when {
                load.value.isEmpty() -> item(key = "state") { RemoteMessageBlock(MvIcons.Music, stringResource(emptyText), gutter) }
                shown.isNullOrEmpty() -> item(key = "state") { RemoteMessageBlock(MvIcons.Search, stringResource(R.string.remote_no_match, query.trim()), gutter) }
                else ->
                    itemsIndexed(shown, contentType = { _, _ -> "RemoteLibraryScreen:itemsIndexed:333" }, key = { _, it -> "p-" + it.id }) { i, ref ->
                        RemoteRow(
                            ref = ref,
                            round = round,
                            saved = ref.id in saved,
                            savedDescription = savedText,
                            gutter = gutter,
                            index = i,
                            onClick = { onOpen(ref) },
                        )
                    }
            }
    }
}

@Composable
private fun messageText(
    m: RemoteLibraryMessage,
    provider: SyncProvider,
): String =
    when (m) {
        is RemoteLibraryMessage.Added -> {
            val head =
                if (m.skipped == 0) stringResource(R.string.remote_msg_added, m.added) else stringResource(R.string.remote_msg_added_skipped, m.added, m.skipped)
            withSkipDetail(head, skipSummary(m.skippedTracks, provider))
        }
        is RemoteLibraryMessage.Synced -> {
            val head = if (m.added == 0) stringResource(R.string.remote_msg_uptodate) else stringResource(R.string.remote_msg_synced, m.added)
            // Pada sinkron ulang, "sudah ada di playlist" adalah keadaan normal: tidak perlu diulang tiap kali.
            withSkipDetail(head, skipSummary(m.skippedTracks, provider, hide = setOf(SkipReason.AlreadyInPlaylist)))
        }
        is RemoteLibraryMessage.ArtistsFollowed ->
            if (m.added == 0) stringResource(R.string.remote_msg_artists_uptodate) else stringResource(R.string.remote_msg_artists_followed, m.added, m.skipped)
        RemoteLibraryMessage.AlreadyInLibrary -> stringResource(R.string.remote_msg_already)
        RemoteLibraryMessage.LibraryFull -> stringResource(R.string.remote_msg_full)
        RemoteLibraryMessage.NeedsLogin -> stringResource(R.string.remote_needs_login)
        RemoteLibraryMessage.Network -> stringResource(R.string.remote_msg_network)
        RemoteLibraryMessage.Failed -> stringResource(R.string.remote_msg_failed)
    }
