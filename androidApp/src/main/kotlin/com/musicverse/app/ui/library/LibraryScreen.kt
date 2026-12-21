package com.musicverse.app.ui.library

import com.musicverse.app.designsystem.collectAsStateCached
import com.musicverse.app.designsystem.mvPressScale
import com.musicverse.app.designsystem.mvContainerSource
import com.musicverse.app.designsystem.mvClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.musicverse.app.designsystem.smoothScrollToTop
import com.musicverse.app.designsystem.mvIn
import com.musicverse.app.designsystem.mvAnimatedColor
import com.musicverse.app.designsystem.MvPresence
import com.musicverse.app.designsystem.MvTopNotice
import com.musicverse.app.designsystem.mvPlace
import com.musicverse.app.designsystem.mvItem
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.musicverse.app.designsystem.MvIcon
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvEmptyState
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvSectionHeader
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTrackRow
import com.musicverse.app.ui.image.CoverImage
import com.musicverse.shared.core.error.StorageHealth
import com.musicverse.shared.domain.library.LibrarySort
import com.musicverse.shared.domain.library.LibraryView
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.library.SelectionState
import com.musicverse.shared.library.LibraryEntry
import com.musicverse.shared.library.arrangeLibraryEntries
import com.musicverse.shared.library.libraryEntryCounts
import com.musicverse.shared.library.playlistSwipeHint
import com.musicverse.shared.library.selectable
import com.musicverse.shared.library.swipeSelect
import com.musicverse.shared.library.tapSelect
import com.musicverse.shared.library.withoutPodcastSummaries
import com.musicverse.shared.navigation.AppRoute

/** Tindakan keluar dari layar Pustaka (navigasi dan pemutaran). */
class LibraryActions(
    val navigate: (AppRoute) -> Unit,
    val playTracks: (List<Track>, Int) -> Unit,
    /** Tampilkan playlist Koleksi di Cari dari data perangkat (tanpa jaringan), lalu pindah ke Cari. */
    val openSaved: (playlist: com.musicverse.shared.domain.playlist.RemotePlaylist) -> Unit,
    /** Tautan playlist ke Spotify/YouTube Music (menu kartu > "Tautkan ..."). */
    val links: PlaylistLinkModel,
    /** Bagikan tautan (menu kartu > "Bagikan tautan"). null = tombolnya tidak tampil. */
    val shareLinks: ShareLinkModel? = null,
)

/**
 * Pustaka (legacy `LibraryPage` + `PlaylistsSection`; PAR-LIB-01..04, PAR-LIB-06, PAR-MYPL-01): SATU daftar
 * "Playlist" gabungan (playlist buatan + Koleksi, urutan tetap Lagu Disukai, disematkan, sisanya menurut pilihan),
 * lalu "Baru diputar". Kartu: ketuk = buka, TAHAN LAMA = menu kartu ([rememberPlaylistCardMenu]). Mode pilih dimulai
 * dengan GESER mendatar di kartu (tanpa tombol "Pilih", seperti legacy `useSwipeSelect`); di mode pilih ketuk/geser =
 * pilih/batal pilih, tahan lama tidak berbuat apa-apa, dan membatalkan pilihan terakhir menutup mode
 * ([PlaylistSelectionBar]). Kepala halaman: "Muat playlist" (bila Koleksi tidak kosong), Riwayat, Artis & Album, bar
 * "data rusak diabaikan" ([LibraryModel.health]); "Hapus riwayat" di Baru diputar. Legacy tidak menganimasikan
 * penghapusan kartu (hanya animasi masuk `mv-in` saat daftar muncul), jadi tidak ada yang dipindahkan.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    model: LibraryModel,
    picker: PlaylistPickerModel,
    contentPadding: PaddingValues,
    actions: LibraryActions,
    modifier: Modifier = Modifier,
    scrollToTopTick: Int = 0,
    /** Status akun Spotify / YouTube Music untuk baris akun di bawah deretan tombol. */
    accounts: List<com.musicverse.app.ui.settings.AccountRow> = emptyList(),
) {
    val gutter = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val listState = remember { LazyListState() }
    LaunchedEffect(Unit) { model.start() }
    LaunchedEffect(scrollToTopTick) { if (scrollToTopTick > 0) listState.smoothScrollToTop() }

    val saved by model.saved.collectAsStateCached("library.saved", emptyList())
    val recent by model.recent.collectAsStateCached("library.recent", emptyList())
    val mine by model.mineSummaries.collectAsStateCached("library.mine", emptyList())
    val loadedMine by com.musicverse.app.designsystem.rememberLoaded("library.mine", model.mineSummaries)
    val loadedSaved by com.musicverse.app.designsystem.rememberLoaded("library.saved", model.saved)
    val loaded = loadedMine && loadedSaved
    val prefs by model.prefs.collectAsState()
    val posted by model.notice.collectAsState()
    val health by model.health.collectAsState()
    var healthDismissed by rememberSaveable { mutableStateOf(false) }

    val podcastIds by model.podcastIds.collectAsState()
    val albumIds by model.albumIds.collectAsState()
    // Podcast & Album tersimpan punya halaman sendiri; keduanya tidak tampil di daftar Playlist.
    val hiddenIds = remember(podcastIds, albumIds) { podcastIds + albumIds }
    // Podcast punya halaman sendiri (chip Podcasts). Daftar disusun dari SEMUA playlist buatan dulu (supaya kartu Spotify yang
    // sudah jadi playlist tidak muncul lagi sebagai kartu Koleksi), baru podcast disaring keluar.
    val entries =
        remember(mine, saved, prefs.sort, hiddenIds) {
            arrangeLibraryEntries(mine, saved, prefs.sort, model.nameOrder)
                .filterNot { it is LibraryEntry.Mine && it.playlist.id in hiddenIds }
        }
    val counts = remember(entries, mine, hiddenIds) { libraryEntryCounts(entries, mine.withoutPodcastSummaries(hiddenIds)) }
    var selection by remember { mutableStateOf(SelectionState<String>()) }
    // Daftar berubah di bawah mode pilih (mis. setelah hapus): buang kunci yang sudah hilang; tak ada lagi yang bisa dipilih = keluar.
    LaunchedEffect(entries) {
        selection = selection.retain(entries.selectable().map { it.key })
        if (entries.selectable().isEmpty()) selection = selection.exit()
    }
    // Kembali di mode pilih = keluar dari mode (terdaftar setelah BackHandler shell, jadi dieksekusi lebih dulu).
    BackHandler(enabled = selection.active) { selection = selection.exit() }
    // Pilihan terakhir dibatalkan = langsung keluar dari mode pilih.
    LaunchedEffect(selection.active, selection.count) {
        if (selection.active && selection.count == 0) selection = selection.exit()
    }
    var creating by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    androidx.activity.compose.BackHandler(enabled = creating) {
        creating = false
        newName = ""
    }

    val sheets = rememberPlaylistSheets(picker, model::notify)
    val openMenu = rememberPlaylistCardMenu(model, sheets, actions)
    val open: (LibraryEntry) -> Unit = { e ->
        when (e) {
            is LibraryEntry.Mine -> actions.navigate(AppRoute.MyPlaylist(e.playlist.id))
            is LibraryEntry.Saved -> actions.openSaved(e.saved.playlist)
        }
    }
    // Legacy: geser = mulai/ubah pilihan; ketuk di mode pilih = sama, di luar mode = buka; tahan lama di mode pilih = diam.
    val onSwipeSelect: (LibraryEntry) -> Unit = { e -> selection = selection.swipeSelect(e.key, e.locked) }
    val tap: (LibraryEntry) -> Unit = { e -> if (selection.active) selection = selection.tapSelect(e.key, e.locked) else open(e) }
    val longPress: (LibraryEntry) -> Unit = { e -> if (!selection.active) openMenu(e) }
    val hintFor: (LibraryEntry) -> (com.musicverse.shared.library.SwipeDirection) -> com.musicverse.shared.library.SwipeHint =
        { e -> { _ -> playlistSwipeHint(selection.active, selection.isSelected(e.key), e.locked) } }

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 72.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "nav") { Box(mvItem()) {
                // Tiga pil utama tetap di tengah dan muat satu baris (tidak bisa digeser). Pil "Muat playlist" dihapus (v6.0.2).
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = gutter),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        LibraryPill(stringResource(R.string.nav_history), onClick = { actions.navigate(AppRoute.History) }, horizontalPadding = 10.dp)
                        LibraryPill(stringResource(R.string.nav_browse), onClick = { actions.navigate(AppRoute.Browse) }, horizontalPadding = 10.dp)
                        LibraryPill(stringResource(R.string.nav_podcasts), onClick = { actions.navigate(AppRoute.Podcasts) }, horizontalPadding = 10.dp)
                    }
                }
             }}
            // Hanya Recovered yang punya bar di Android (Unavailable = localStorage diblokir, tak ada padanan di SQLite).
            if (health == StorageHealth.Recovered && !healthDismissed) {
                item(key = "health") { Box(mvItem()) {
                    HealthBar(
                        text = stringResource(R.string.library_health_recovered),
                        onDismiss = { healthDismissed = true },
                        modifier = Modifier.padding(horizontal = gutter),
                    )
                 }}
            }
            item(key = "h-playlists") { Box(mvItem()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = gutter).padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        BasicText(
                            stringResource(R.string.library_title),
                            style = MvTheme.type.pageTitle.copy(color = MvTheme.colors.ink),
                            modifier = Modifier.semantics { heading() },
                        )
                        BasicText(
                            when {
                                counts.total == 0 -> stringResource(R.string.library_sub_none)
                                counts.mine > 0 -> stringResource(R.string.library_sub_count_mine, counts.total, counts.mine)
                                else -> stringResource(R.string.library_sub_count, counts.total)
                            },
                            style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                        )
                    }
                    if (!creating && !selection.active) {
                        LibraryPill(
                            stringResource(R.string.library_create_playlist),
                            onClick = { creating = true },
                            leadingIcon = LibraryIcons.Plus,
                        )
                    }
                }
             }}
            if (creating) {
                item(key = "new") { Box(mvItem()) {
                    NewPlaylistRow(
                        value = newName,
                        onValue = { newName = it.take(com.musicverse.shared.domain.playlist.MAX_USER_PLAYLIST_NAME) },
                        gutter = gutter,
                        onCreate = {
                            model.create(newName) { id ->
                                newName = ""
                                creating = false
                                actions.navigate(AppRoute.MyPlaylist(id))
                            }
                        },
                        onCancel = {
                            creating = false
                            newName = ""
                        },
                    )
                 }}
            }
            if (entries.isEmpty()) {
                if (!creating && loaded) {
                    item(key = "e-playlists") { Box(mvItem()) {
                        MvEmptyState(
                            MvIcons.Music,
                            stringResource(R.string.library_empty_collection),
                            Modifier.padding(horizontal = gutter),
                            action = {
                                MvButton(stringResource(R.string.library_load_playlist), onClick = { actions.navigate(AppRoute.Search()) })
                            },
                        )
                     }}
                }
            } else {
                if (selection.active) {
                    stickyHeader(key = "selbar") {
                        com.musicverse.app.designsystem.MvBlockCompactTitle()
                        Box(Modifier.fillMaxWidth().background(MvTheme.colors.bg).padding(horizontal = gutter, vertical = 8.dp)) {
                            PlaylistSelectionBar(
                                count = selection.count,
                                total = entries.selectable().size,
                                onSelectAll = { selection = selection.selectAll(entries.selectable().map { it.key }) },
                                onClear = { selection = selection.copy(selected = emptySet()) },
                                onCancel = { selection = selection.exit() },
                                onDelete = {
                                    val chosen = entries.selectable().filter { it.key in selection.selected }
                                    selection = selection.exit()
                                    model.deleteEntries(
                                        savedItems = chosen.filterIsInstance<LibraryEntry.Saved>().map { it.saved },
                                        mineIds = chosen.filterIsInstance<LibraryEntry.Mine>().map { it.playlist.id },
                                    )
                                },
                            )
                        }
                    }
                }
                item(key = "toolbar") { Box(mvItem()) {
                    Toolbar(
                        gutter = gutter,
                        view = prefs.view,
                        sort = prefs.sort,
                        onView = { model.setPrefs(prefs.copy(view = it)) },
                        onSort = { model.setPrefs(prefs.copy(sort = it)) },
                    )
                 }}
                if (prefs.view == LibraryView.Grid) {
                    items(entries.chunked(2), contentType = { "LibraryScreen:items:312" }, key = { row -> "g-" + row.first().key }) { row -> Box(mvPlace()) {
                        Box(Modifier.mvIn(entries.indexOf(row.first()) / 2)) {
                            Row(Modifier.padding(horizontal = gutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { e ->
                                    SwipeableRow(hintFor = hintFor(e), onSwipe = { onSwipeSelect(e) }, modifier = Modifier.weight(1f)) {
                                        Tile(
                                            title = e.title,
                                            subtitle = entrySubtitle(e),
                                            cover = entryCover(e),
                                            seed = entrySeed(e),
                                            selected = selection.isSelected(e.key),
                                            liked = e.locked,
                                            pinned = e is LibraryEntry.Mine && e.playlist.pinned && !e.locked,
                                            transformKey = playlistTransformKey(e),
                                            modifier = Modifier.fillMaxWidth(),
                                            onClick = { tap(e) },
                                            onLongClick = { longPress(e) },
                                        )
                                    }
                                }
                                if (row.size == 1) Box(Modifier.weight(1f))
                            }
                        }
 }}
                } else {
                    items(entries, contentType = { "LibraryScreen:items:336" }, key = { "l-" + it.key }) { e -> Box(mvPlace()) {
                        Box(Modifier.mvIn(entries.indexOf(e))) {
                            SwipeableRow(hintFor = hintFor(e), onSwipe = { onSwipeSelect(e) }, modifier = Modifier.padding(horizontal = gutter)) {
                                ListItem(
                                    title = e.title,
                                    subtitle = entrySubtitle(e),
                                    cover = entryCover(e),
                                    seed = entrySeed(e),
                                    selected = selection.isSelected(e.key),
                                    gutter = 0.dp,
                                    pinned = e is LibraryEntry.Mine && e.playlist.pinned && !e.locked,
                                    liked = e.locked,
                                    transformKey = playlistTransformKey(e),
                                    onClick = { tap(e) },
                                    onLongClick = { longPress(e) },
                                )
                            }
                        }
 }}
                }
            }

            // Spotify / YouTube Music: baris memanjang (dulu tombol kecil di deretan atas; sekarang di bawah daftar Playlist, sebelum Baru diputar).
            if (loaded) item(key = "accounts") { Box(mvItem()) {
                com.musicverse.app.ui.settings.AccountLinkRows(
                    rows = accounts,
                    onOpen = { p -> actions.navigate(AppRoute.RemoteLibrary(p)) },
                    modifier = Modifier.padding(horizontal = gutter),
                )
             }}

            item(key = "h-recent") { Box(mvItem()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = gutter),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MvSectionHeader(stringResource(R.string.library_section_recent), Modifier.weight(1f))
                    if (recent.isNotEmpty()) {
                        val c = MvTheme.colors
                        val clearSource = remember { MutableInteractionSource() }
                        BasicText(
                            stringResource(R.string.library_clear_recent),
                            style = MvTheme.type.bodyMedium.copy(color = c.inkMuted),
                            modifier =
                                Modifier
                                    .mvPressScale(clearSource, pressedScale = 0.94f)
                                    .clip(MvTheme.shapes.control)
                                    .mvClickable(clearSource, onClick = model::clearRecent)
                                    .defaultMinSize(minHeight = 40.dp)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
             }}
            if (recent.isEmpty()) {
                item(key = "e-recent") { Box(mvItem()) {
                    MvEmptyState(MvIcons.Music, stringResource(R.string.library_empty_recent), Modifier.padding(horizontal = gutter), compact = true)
                 }}
            } else {
                val tracks = recent.map { it.track }
                items(recent.withIndex().toList(), contentType = { "LibraryScreen:items:396" }, key = { "r-" + it.index + it.value.track.id.value }) { (i, r) -> Box(mvItem()) {
                    MvTrackRow(
                        title = r.track.title,
                        artist = r.track.artistText,
                        onClick = { actions.playTracks(tracks, i) },
                        onLongClick = com.musicverse.app.ui.rememberTrackLongPress(r.track),
                        savedIn = com.musicverse.app.ui.rememberTrackPlaylistLabel(r.track),
                        modifier = Modifier.padding(horizontal = gutter),
                        cover = { MvCoverArt(size = MvTheme.dims.coverRow) { CoverImage(r.track.coverUrl, r.track.id.value, title = r.track.title, artist = r.track.artistText) } },
                    )
                 }}
            }
        }

        MvTopNotice(posted, onDismiss = model::dismissNotice) { p ->
            NoticeBar(
                posted = p,
                onUndo = model::undoLast,
                onDismiss = model::dismissNotice,
            )
        }
    }
}

@Composable
private fun entrySubtitle(e: LibraryEntry): String =
    when (e) {
        is LibraryEntry.Mine -> {
            val n = e.playlist.trackCount
            stringResource(
                R.string.library_subtitle,
                stringResource(if (e.locked) R.string.library_kind_builtin else R.string.library_kind_mine),
                if (n == 0) stringResource(R.string.library_count_empty) else stringResource(R.string.library_track_count, n),
            )
        }
        is LibraryEntry.Saved ->
            stringResource(
                R.string.library_subtitle,
                stringResource(R.string.library_kind_saved),
                stringResource(R.string.library_track_count, e.saved.playlist.tracks.size),
            )
    }

private fun entryCover(e: LibraryEntry): String? =
    when (e) {
        is LibraryEntry.Mine -> if (e.locked) null else com.musicverse.app.ui.image.firstSafeCover(e.playlist.covers)
        is LibraryEntry.Saved -> e.saved.playlist.coverUrl ?: com.musicverse.app.ui.image.firstCoverOf(e.saved.playlist.tracks)
    }

private fun entrySeed(e: LibraryEntry): String =
    when (e) {
        is LibraryEntry.Mine -> e.playlist.id
        is LibraryEntry.Saved -> e.saved.playlist.id
    }

@Composable
private fun Toolbar(
    gutter: androidx.compose.ui.unit.Dp,
    view: LibraryView,
    sort: LibrarySort,
    onView: (LibraryView) -> Unit,
    onSort: (LibrarySort) -> Unit,
) {
    val c = MvTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = gutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LibraryPill(stringResource(R.string.library_sort_recent), onClick = { onSort(LibrarySort.Recent) }, selected = sort == LibrarySort.Recent, compact = true)
        LibraryPill(stringResource(R.string.library_sort_name), onClick = { onSort(LibrarySort.Name) }, selected = sort == LibrarySort.Name, compact = true)
        Box(Modifier.weight(1f))
        // Pilihan tampilan = dua sel dalam satu kapsul; sel aktif lebih gelap (sesuai desain).
        Row(
            Modifier.clip(MvTheme.shapes.control).mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.control).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ViewCell(LibraryGridIcon, stringResource(R.string.library_view_grid), view == LibraryView.Grid) { onView(LibraryView.Grid) }
            ViewCell(LibraryListIcon, stringResource(R.string.library_view_list), view == LibraryView.List) { onView(LibraryView.List) }
        }
    }
}

@Composable
private fun ViewCell(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier
            .mvPressScale(source, 0.92f)
            .size(44.dp, 36.dp)
            .clip(MvTheme.shapes.control)
            .background(mvAnimatedColor(if (selected) c.bg else c.bg.copy(alpha = 0f)).value, MvTheme.shapes.control)
            .semantics { this.selected = selected }
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(icon, label, tint = mvAnimatedColor(if (selected) c.ink else c.inkMuted).value, size = 16.dp)
    }
}

private val LibraryGridIcon =
    com.musicverse.app.designsystem.mvStrokeIcon(
        "Grid",
        "M4 4 H10 V10 H4 Z M14 4 H20 V10 H14 Z M4 14 H10 V20 H4 Z M14 14 H20 V20 H14 Z",
    )
private val LibraryListIcon =
    com.musicverse.app.designsystem.mvStrokeIcon("List", "M8 6 H21 M8 12 H21 M8 18 H21 M3 6 H3.01 M3 12 H3.01 M3 18 H3.01")

/** Pil besar halaman Pustaka: tinggi 44 dp (compact 40 dp), latar `raised`; [selected] = aksen. */
@Composable
private fun LibraryPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    compact: Boolean = false,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.control
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier
            .mvPressScale(source, 0.96f)
            .heightIn(min = if (compact) 40.dp else 44.dp)
            .clip(shape)
            .background(mvAnimatedColor(if (selected) c.accent else c.raised).value, shape)
            .semantics { this.selected = selected }
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) MvIcon(leadingIcon, null, tint = c.ink, size = 16.dp)
        BasicText(
            text,
            style = MvTheme.type.bodyMedium.copy(color = mvAnimatedColor(if (selected) c.onAccent else c.ink).value, fontSize = 14.sp),
            maxLines = 1,
        )
    }
}

/** Bar status penyimpanan (legacy `NoticeBar role=status`): teks + tombol tutup. */
@Composable
private fun HealthBar(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    Row(
        modifier.fillMaxWidth().mvSurface(MvSurfaceRole.Card, MvTheme.shapes.row).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(text, style = MvTheme.type.body.copy(color = c.ink), modifier = Modifier.weight(1f))
        MvIconButton(MvIcons.Close, stringResource(R.string.library_health_dismiss), onDismiss)
    }
}

/** Kunci morph halaman playlist sendiri (sama dengan `coverKeyOf` di `PageTransition`); playlist tersimpan dibuka lewat Jelajah. */
private fun playlistTransformKey(e: LibraryEntry): String? = (e as? LibraryEntry.Mine)?.let { "playlist-${it.playlist.id}" }

/** Kartu grid Koleksi: sampul persegi + judul + jumlah lagu; ketuk/tahan lama. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tile(
    title: String,
    subtitle: String,
    cover: String?,
    seed: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    liked: Boolean = false,
    pinned: Boolean = false,
    /** Kunci morph (`playlist-<id>`): halaman playlist tumbuh dari sampul ini. `null` = bukan playlist sendiri. */
    transformKey: String? = null,
) {
    val c = MvTheme.colors
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        modifier =
            modifier
                .mvPressScale(source, 0.97f)
                .clip(MvTheme.shapes.thumb)
                .background(mvAnimatedColor(if (selected) c.raised else c.raised.copy(alpha = 0f)).value, MvTheme.shapes.thumb)
                .combinedClickable(interactionSource = source, indication = null, onClick = onClick, onLongClick = onLongClick)
                .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MvCoverArt(modifier = Modifier.fillMaxWidth().mvContainerSource(transformKey)) { CoverImage(cover, seed) }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (liked || pinned) {
                androidx.compose.foundation.Image(
                    imageVector = if (liked) MvIcons.Heart else LibraryIcons.Pin,
                    contentDescription = stringResource(if (liked) R.string.library_builtin else R.string.library_pinned),
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(c.accent),
                    modifier = Modifier.size(16.dp),
                )
            }
            BasicText(title, style = MvTheme.type.bodyMedium.copy(color = mvAnimatedColor(if (selected) c.accent else c.ink).value), maxLines = 1)
        }
        BasicText(subtitle, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1)
    }
}

/** Baris playlist mode daftar: sampul 56 dp rata dengan gutter, ikon hati sebaris judul untuk Lagu Disukai. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ListItem(
    title: String,
    subtitle: String,
    cover: String?,
    seed: String,
    selected: Boolean,
    gutter: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    pinned: Boolean = false,
    liked: Boolean = false,
    /** Kunci morph (`playlist-<id>`): halaman playlist tumbuh dari sampul ini. `null` = bukan playlist sendiri. */
    transformKey: String? = null,
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.row
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .mvPressScale(source, 0.985f)
            .clip(shape)
            .then(if (selected) Modifier.mvSurface(MvSurfaceRole.Raised, shape) else Modifier)
            .combinedClickable(interactionSource = source, indication = null, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = gutter, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (liked) {
            Box(Modifier.size(56.dp).mvContainerSource(transformKey).clip(shape).background(LikedGradient))
        } else {
            MvCoverArt(size = 56.dp, modifier = Modifier.mvContainerSource(transformKey)) { CoverImage(cover, seed) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (liked) {
                    androidx.compose.foundation.Image(
                        imageVector = LikedHeart,
                        contentDescription = stringResource(R.string.library_builtin),
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(c.ink),
                        modifier = Modifier.size(16.dp),
                    )
                }
                BasicText(
                    title,
                    style = MvTheme.type.rowTitle.copy(color = if (selected) c.accent else c.ink, fontSize = 16.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicText(
                subtitle,
                style = MvTheme.type.body.copy(color = c.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (pinned) {
            androidx.compose.foundation.Image(
                imageVector = LibraryIcons.Pin,
                contentDescription = stringResource(R.string.library_pinned),
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(c.inkMuted),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private val LikedGradient =
    androidx.compose.ui.graphics.Brush.linearGradient(
        listOf(androidx.compose.ui.graphics.Color(0xFFE94FB0), androidx.compose.ui.graphics.Color(0xFF7A1450)),
    )

/** Hati terisi (ikon `Heart` bawaan hanya garis). */
private val LikedHeart: androidx.compose.ui.graphics.vector.ImageVector =
    androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "HeartFilled",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData =
            androidx.compose.ui.graphics.vector.PathParser().parsePathString(
                "M12 21.35 L10.55 20.03 C5.4 15.36 2 12.28 2 8.5 C2 5.42 4.42 3 7.5 3 C9.24 3 10.91 3.81 12 5.09 " +
                    "C13.09 3.81 14.76 3 16.5 3 C19.58 3 22 5.42 22 8.5 C22 12.28 18.6 15.36 13.45 20.04 Z",
            ).toNodes(),
        fill = SolidColor(androidx.compose.ui.graphics.Color.Black),
    ).build()

@Composable
private fun NewPlaylistRow(
    value: String,
    onValue: (String) -> Unit,
    gutter: androidx.compose.ui.unit.Dp,
    onCreate: () -> Unit,
    onCancel: () -> Unit,
) {
    val c = MvTheme.colors
    Row(
        Modifier.padding(horizontal = gutter).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .clip(MvTheme.shapes.control)
                .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.control)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (value.isEmpty()) {
                BasicText(stringResource(R.string.library_new_placeholder), style = MvTheme.type.body.copy(color = c.inkMuted))
            }
            BasicTextField(
                value = value,
                onValueChange = onValue,
                singleLine = true,
                textStyle = MvTheme.type.body.copy(color = c.ink),
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        MvButton(stringResource(R.string.library_new_create), onClick = onCreate, enabled = value.isNotBlank())
        MvButton(stringResource(R.string.plmenu_cancel), onClick = onCancel, variant = MvButtonVariant.Secondary)
    }
}
