@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package id.my.aurely.app.ui.library

import id.my.aurely.app.designsystem.collectAsStateCached
import id.my.aurely.app.designsystem.mvIconFx
import id.my.aurely.app.designsystem.MvPerf
import id.my.aurely.app.designsystem.mvSoftBlur
import id.my.aurely.app.designsystem.MvReveal
import id.my.aurely.app.designsystem.mvItem
import id.my.aurely.app.designsystem.mvAnimatedFloat
import id.my.aurely.app.designsystem.mvIn
import id.my.aurely.app.designsystem.mvAnimatedColor
import id.my.aurely.app.designsystem.MvPresence
import id.my.aurely.app.designsystem.MvTopNotice
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import android.os.Build
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.zIndex
import id.my.aurely.app.ui.player.PlayerIcons
import id.my.aurely.shared.playerui.QUEUE_PICKUP_SCALE
import id.my.aurely.shared.playerui.QUEUE_SETTLE_MS
import id.my.aurely.shared.playerui.QUEUE_SHIFT_MS
import id.my.aurely.shared.playerui.autoScrollStep
import id.my.aurely.shared.playerui.nudgeTarget
import id.my.aurely.shared.playerui.reorderRelease
import id.my.aurely.shared.playerui.reorderTarget
import id.my.aurely.shared.playerui.rowShift
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvButton
import id.my.aurely.app.designsystem.MvButtonVariant
import id.my.aurely.app.designsystem.MvCoverArt
import id.my.aurely.app.designsystem.MvEmptyState
import id.my.aurely.app.designsystem.MvIconButton
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvPlayingBars
import id.my.aurely.app.designsystem.MvRoundAction
import id.my.aurely.app.designsystem.MvSpinner
import id.my.aurely.app.designsystem.mvCombinedClickable
import id.my.aurely.app.designsystem.mvFocusRing
import id.my.aurely.app.designsystem.mvPressScale
import id.my.aurely.app.ui.image.CoverImage
import id.my.aurely.app.designsystem.LocalMvOverlays
import id.my.aurely.app.designsystem.MvSheetAction
import id.my.aurely.app.ui.search.BackPill
import id.my.aurely.app.ui.search.PodcastHero
import id.my.aurely.shared.search.PodcastShow
import id.my.aurely.app.ui.search.CoverMosaic
import id.my.aurely.app.ui.search.FilterField
import id.my.aurely.app.ui.search.HeroRoundButton
import id.my.aurely.app.ui.search.SearchIcons
import id.my.aurely.shared.domain.track.formatDuration
import id.my.aurely.shared.domain.player.PlaybackState
import id.my.aurely.shared.domain.playlist.isLikedPlaylistId
import id.my.aurely.shared.domain.playlist.MAX_USER_PLAYLIST_NAME
import id.my.aurely.shared.domain.playlist.trackIdentity
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.playlist.TransferMode
import id.my.aurely.shared.library.LibraryNotice
import id.my.aurely.shared.library.MyPlaylistBody
import id.my.aurely.shared.library.MyPlaylistHeader
import id.my.aurely.shared.library.PlayButtonKind
import id.my.aurely.shared.library.SelectionState
import id.my.aurely.shared.library.SwipeAction
import id.my.aurely.shared.library.SwipeDirection
import id.my.aurely.shared.library.playButtonState
import id.my.aurely.shared.library.swipeActionFor
import id.my.aurely.shared.library.swipeHintFor
import id.my.aurely.shared.home.RowActivity
import id.my.aurely.shared.home.rowActivityOf
import id.my.aurely.shared.search.makeSongMatcher
import id.my.aurely.shared.search.songRef
import id.my.aurely.shared.library.TrackRowState
import id.my.aurely.shared.library.myPlaylistBody
import id.my.aurely.shared.library.refreshSourceOf

class MyPlaylistActions(
    /** Bagikan satu lagu lewat tautan (menu lagu); null = entri Bagikan tidak tampil. */
    val shareSong: ((Track) -> Unit)? = null,
    val up: () -> Unit,
    val playTracks: (List<Track>, Int) -> Unit,
    /** Jeda / lanjut (tombol utama saat daftar ini yang aktif). */
    val togglePlayPause: () -> Unit,
    /** Menu lagu "Mulai radio": putar lagu ini lalu isi antrean dengan lagu mirip. */
    val startRadio: (Track) -> Unit,
    /** Radio mulai-manual tidak menemukan lagu mirip. */
    val radioNothingFound: kotlinx.coroutines.flow.Flow<Unit>,
)

/**
 * Detail "Playlist saya" (legacy `MyPlaylistPage`; PAR-MYPL-02, 05..08, 11; screenshot #25): tombol kembali "Koleksi",
 * sampul + label + judul (+ ganti nama inline), aksi (putar, acak, pilih banyak, sematkan, hapus dengan konfirmasi
 * inline), baris lagu dengan naik/turun/hapus, dan multi-pilih. Pemetaan ikon aksi legacy ke handler belum terbaca
 * (03 §10 #25) **[?]**; urutannya mengikuti screenshot tanpa unduh/sinkron (22.4/22.5).
 * Salin/pindah (22.4): ikon di baris aksi = seluruh playlist, tombol "Salin/pindah (N)" di mode pilih = lagu terpilih.
 * Segarkan dari Spotify, cek ketersediaan, dan Cari manual (22.5) ada di item "tools" dan panel di bawahnya.
 * Belum: menu lagu, unduh semua, geser-untuk-memilih.
 */
@Composable
fun MyPlaylistScreen(
    model: MyPlaylistModel,
    picker: PlaylistPickerModel,
    tools: PlaylistToolsModel,
    id: String,
    contentPadding: PaddingValues,
    actions: MyPlaylistActions,
    /** Panel "Sinkron ke YouTube Music / Spotify" di menu ⋯. */
    links: PlaylistLinkModel,
    onOpenAccounts: () -> Unit,
    playback: PlaybackState,
    /** Bagikan tautan di menu ⋯. null = tombolnya tidak tampil. */
    shareLinks: ShareLinkModel? = null,
    /** Status acak pemutar (satu-satunya sumber; sama dengan tombol Acak di pemutar penuh). Hanya untuk warna tombol. */
    shuffleOn: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val gutter = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val reduceMotion = MvTheme.motion.reduce // dibaca di luar builder LazyColumn (getter @Composable)
    val storedPlaylist by remember(model, id) { model.playlist(id) }.collectAsStateCached<id.my.aurely.shared.domain.playlist.UserPlaylist?>("mypl.pl.$id", null)
    val likedIdentities by model.likedKeys.collectAsStateCached("mypl.liked", emptySet<String>())
    val posted by model.notice.collectAsState()
    // Urutan sementara (optimistis) sesudah baris dilepas: daftar langsung memakai urutan baru tanpa menunggu penyimpanan,
    // jadi baris yang dilepas bisa langsung meluncur ke slotnya (seperti antrean). Dibuang begitu urutan tersimpan berubah.
    var optimistic by remember(id) { mutableStateOf<Pair<Int, Int>?>(null) }
    val playlist =
        remember(storedPlaylist, optimistic) {
            val p = storedPlaylist
            val mv = optimistic
            if (p != null && mv != null && mv.first in p.tracks.indices && mv.second in p.tracks.indices) {
                p.copy(tracks = p.tracks.toMutableList().also { it.add(mv.second, it.removeAt(mv.first)) })
            } else {
                p
            }
        }
    // Kunci ke playlist ini saja (bukan seluruh daftar playlist): perubahan di playlist lain tidak membangun ulang
    // ratusan TrackRowState (podcast 700+ episode).
    val body = remember(id, playlist) { myPlaylistBody(id, listOfNotNull(playlist)) }
    val trackCount = playlist?.tracks?.size ?: 0
    val onSheetNotice = remember(model) { { notice: id.my.aurely.shared.library.LibraryNotice -> model.post(notice) } }
    val sheets = rememberPlaylistSheets(picker, onSheetNotice)
    val toolSheets = rememberPlaylistToolSheets(tools, onSheetNotice)
    val refreshing by tools.refreshing.collectAsState()
    val downloaded by model.downloadedKeys.collectAsStateCached("mypl.downloaded", emptySet())
    val podcastIds by remember(picker) { picker.withPodcastIds.map { it.second } }.collectAsStateCached("mypl.podcastIds", emptySet<String>())
    val trackMenu = rememberTrackMenu(model, sheets, tools, actions.playTracks, actions.startRadio, podcastIds, actions.shareSong)

    var selection by remember(id) { mutableStateOf(SelectionState<String>()) }
    // Kembali di mode pilih = keluar dari mode (terdaftar setelah BackHandler shell, jadi dieksekusi lebih dulu).
    BackHandler(enabled = selection.active) { selection = selection.exit() }
    // Pilihan terakhir dibatalkan (ketuk/geser/"Batal pilih") = langsung keluar dari mode pilih.
    LaunchedEffect(selection.active, selection.count) {
        if (selection.active && selection.count == 0) selection = selection.exit()
    }
    var renaming by remember(id) { mutableStateOf(false) }
    var confirmDelete by remember(id) { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = renaming) { renaming = false }
    androidx.activity.compose.BackHandler(enabled = confirmDelete) { confirmDelete = false }
    var filtering by remember(id) { mutableStateOf(false) }
    var filter by remember(id) { mutableStateOf("") }
    val listState = rememberLazyListState()
    // Urut ulang dengan seret pegangan 6 titik. Fase: NONE -> DRAG (jari menahan) -> SETTLE (dilepas: urutan baru langsung
    // dipakai secara optimistis, baris meluncur ke slot barunya sementara penyimpanan berjalan paralel) -> NONE.
    val reorderScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var rowHeight by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableIntStateOf(PH_NONE) }
    var activeId by remember { mutableStateOf<String?>(null) }
    var activeFrom by remember { mutableIntStateOf(-1) }
    var pendingSig by remember { mutableIntStateOf(0) }
    var dragDy by remember { mutableFloatStateOf(0f) } // posisi baris relatif slot asalnya (sudah termasuk gulir)
    var fingerY by remember { mutableFloatStateOf(0f) } // posisi jari di layar; HANYA bergerak oleh jari, bukan oleh gulir
    val settle = remember { Animatable(0f) }
    // dragDy mentah mengikuti jari (boleh lewat batas daftar); yang dipakai untuk menggambar/menentukan slot dibatasi
    // di antara baris pertama dan terakhir, supaya baris tidak "nyangkut" di atas daftar (area pengaturan) dan langsung
    // mengikuti jari lagi begitu jari kembali ke dalam daftar.
    fun clampDrag(dy: Float): Float =
        if (activeFrom < 0 || rowHeight <= 0f) dy else dy.coerceIn(-activeFrom * rowHeight, (trackCount - 1 - activeFrom) * rowHeight)
    var viewTop by remember { mutableFloatStateOf(0f) }
    var viewBottom by remember { mutableFloatStateOf(0f) }
    val topInset = with(density) { contentPadding.calculateTopPadding().toPx() }
    val bottomInset = with(density) { (contentPadding.calculateBottomPadding() + 72.dp).toPx() }
    // Urutan yang benar-benar tersimpan (bukan yang optimistis), dipakai untuk mendeteksi penyimpanan sudah selesai.
    val orderSig = remember(storedPlaylist?.tracks) { storedPlaylist?.tracks.orEmpty().fold(1) { h, t -> 31 * h + t.id.value.hashCode() } }
    val dragging = phase == PH_DRAG
    // Tujuan slot saat menyeret: derivedStateOf supaya baris hanya recompose saat slot berganti, bukan di setiap gerakan jari.
    val dragTarget by remember(trackCount) {
        derivedStateOf { if (phase == PH_DRAG) reorderTarget(activeFrom, clampDrag(dragDy), rowHeight, trackCount) else -1 }
    }
    // Gulir otomatis di tepi area yang benar-benar terlihat; jarak gulir ditambahkan ke dragDy supaya baris tetap di bawah jari.
    LaunchedEffect(dragging) {
        if (!dragging) return@LaunchedEffect
        var lastFrame = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val frameScale = ((now - lastFrame) / 16_666_667f).coerceIn(0f, 3f)
            lastFrame = now
            val d = density.density
            val step = autoScrollStep((fingerY - (viewTop + topInset)) / d, ((viewBottom - bottomInset) - fingerY) / d)
            if (step != 0) dragDy += listState.scrollBy(step * d * frameScale)
        }
    }
    // Urutan tersimpan sudah berubah: urutan optimistis tidak diperlukan lagi (isinya sama, tidak ada lompatan).
    LaunchedEffect(orderSig) {
        if (optimistic != null && orderSig != pendingSig) optimistic = null
    }
    // Pengaman: bila penyimpanan gagal, kembali ke urutan tersimpan.
    LaunchedEffect(optimistic) {
        if (optimistic == null) return@LaunchedEffect
        delay(1500)
        optimistic = null
    }
    val filterFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Tombol cari ditekan: kolom membuka tinggi mulus (MvReveal), fokus + papan ketik diminta langsung (tanpa menunggu
    // gulir selesai) supaya tidak ada jeda/kedip, sementara daftar menggulir mulus ke kolom di waktu yang sama.
    // Tutup: sembunyikan papan ketik.
    LaunchedEffect(filtering) {
        if (filtering) {
            // Kolom baru masuk komposisi pada bingkai ini; tunggu satu bingkai agar FocusRequester sudah terpasang.
            androidx.compose.runtime.withFrameNanos { }
            runCatching { filterFocus.requestFocus() }
            keyboard?.show()
            listState.animateScrollToItem(FILTER_ITEM_INDEX)
        } else {
            keyboard?.hide()
        }
    }
    // Papan ketik pernah tampil lalu hilang sementara kolom masih kosong (mis. tombol kembali): tutup kolom cari juga,
    // jadi tidak tertinggal kolom kosong tanpa papan ketik. Kalau sudah ada ketikan, kolom tetap.
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    var imeSeen by remember(id) { mutableStateOf(false) }
    LaunchedEffect(filtering, imeVisible) {
        when {
            !filtering -> imeSeen = false
            imeVisible -> imeSeen = true
            imeSeen && filter.isBlank() -> {
                filter = ""
                filtering = false
            }
        }
    }
    val overlays = LocalMvOverlays.current
    val moreTitle = stringResource(R.string.mypl_more)
    val context = LocalContext.current
    LaunchedEffect(actions.radioNothingFound, model) {
        actions.radioNothingFound.collect { model.post(LibraryNotice.RadioNothingFound) }
    }
    LaunchedEffect(playlist?.tracks) {
        // Hanya perlu saat mode pilih aktif; di luar itu tidak ada yang dibuang (hindari memetakan 700+ id tiap perubahan).
        if (selection.active) playlist?.let { selection = selection.retain(it.tracks.map { t -> t.id.value }) }
    }

    Box(modifier.fillMaxSize()) {
        // Lazy: hanya dihitung saat petunjuk geser butuh (bukan tiap daftar playlist berubah / saat halaman dibuka).
        val likedIdsAll = remember(likedIdentities) { lazy(LazyThreadSafetyMode.NONE) { likedIdentities } }
        val songMatcher = remember(playlist?.tracks, playback.currentTrack) {
            makeSongMatcher(playlist?.tracks.orEmpty().map { it.songRef() }, playback.currentTrack?.songRef())
        }
        LazyColumn(
            state = listState,
            // imePadding: saat papan ketik terbuka daftar menyusut, jadi kolom cari tidak tertutup keyboard.
            modifier =
                Modifier.fillMaxSize().imePadding().onGloballyPositioned {
                    val b = it.boundsInRoot()
                    viewTop = b.top
                    viewBottom = b.bottom
                },
            contentPadding =
                PaddingValues(
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 72.dp,
                ),
            // Legacy: `space-y-6` antar blok (24 dp), tetapi baris lagu rapat (64 dp per baris). Jarak dipasang per item.
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            if (body == MyPlaylistBody.NotFound) {
                stickyHeader(key = "back") {
                    BackPill(
                        stringResource(R.string.mypl_back),
                        actions.up,
                        Modifier.padding(start = gutter, end = gutter, bottom = SECTION_GAP),
                        legacySize = true,
                        pinned = true,
                    )
                }
            }
            when (body) {
                MyPlaylistBody.NotFound ->
                    item(key = "missing") {
                        MvEmptyState(MvIcons.Music, stringResource(R.string.notice_err_missing), Modifier.padding(horizontal = gutter), isError = true)
                    }
                is MyPlaylistBody.Empty, is MyPlaylistBody.Tracks -> {
                    val header = if (body is MyPlaylistBody.Tracks) body.header else (body as MyPlaylistBody.Empty).header
                    val tracks = playlist?.tracks.orEmpty()
                    val isPodcastPage = playlist?.let { isPodcastPlaylist(it, podcastIds) } == true
                    item(key = "header") {
                        Box(Modifier.padding(bottom = 16.dp)) {
                            if (isPodcastPage && !renaming) {
                                // Podcast tersimpan: hero yang sama dengan halaman acara di Cari (dan halaman artis): sampul diburamkan
                                // jadi latar, sampul besar bercincin aksen, judul, dan pil jumlah episode. Ganti nama memakai hero biasa.
                                val showCover = remember(tracks) { tracks.firstNotNullOfOrNull { t -> t.coverUrl?.takeIf { u -> u.isNotBlank() } } }
                                // Turun sedikit: tombol kembali/cari melayang di atas hero.
                                Box(Modifier.padding(top = 36.dp)) {
                                    PodcastHero(
                                        show = PodcastShow(id = id, title = header.name, author = "", coverUrl = showCover),
                                        episodeCount = header.trackCount,
                                    )
                                }
                            } else {
                                MyPlaylistHero(
                                    header = header,
                                    tracks = tracks,
                                    seed = id,
                                    gutter = gutter,
                                    renaming = renaming,
                                    onRename = { name -> model.rename(id, name) { ok -> if (ok) renaming = false } },
                                    onCancelRename = { renaming = false },
                                )
                            }
                        }
                    }
                    item(key = "actions") {
                        val play = playButtonState(tracks, playback.currentTrack, playback.status)
                        Box(Modifier.padding(bottom = SECTION_GAP)) {
                        ActionRow(
                            hasTracks = tracks.isNotEmpty(),
                            podcast = isPodcastPage,
                            confirmDelete = confirmDelete,
                            gutter = gutter,
                            playKind = play.kind,
                            onPlay = { if (play.resumable) actions.togglePlayPause() else actions.playTracks(tracks, 0) },
                            shuffleActive = shuffleOn,
                            onShuffle = { actions.playTracks(tracks.shuffled(), 0) },
                            refreshing = playlist != null && playlist.id in refreshing,
                            onMore = {
                                val canRefresh = playlist != null && refreshSourceOf(playlist) != null
                                val refreshBusy = playlist != null && playlist.id in refreshing
                                overlays.showSheet(if (isPodcastPage) context.getString(R.string.mypl_pod_more) else moreTitle) { dismiss ->
                                    Column {
                                        if (header.canRename) {
                                            MvSheetAction(label = context.getString(R.string.mypl_rename), onClick = {
                                                dismiss()
                                                renaming = true
                                            })
                                        }
                                        MvSheetAction(
                                            label = context.getString(R.string.mypl_download_all),
                                            icon = LibraryIcons.Download,
                                            enabled = tracks.isNotEmpty(),
                                            onClick = {
                                                dismiss()
                                                model.downloadAll(tracks)
                                            },
                                        )
                                        shareLinks?.let { share ->
                                            MvSheetAction(
                                                label = context.getString(R.string.sharelink_menu),
                                                hint = context.getString(R.string.sharelink_menu_hint),
                                                icon = ShareLinkIcons.Link,
                                                enabled = tracks.isNotEmpty(),
                                                onClick = {
                                                    dismiss()
                                                    val name = playlist?.name ?: moreTitle
                                                    val title = context.getString(R.string.sharelink_sheet_title)
                                                    val copy = {
                                                        share.open(name, tracks, id)
                                                        overlays.showSheet(title) { done -> ShareLinkSheet(share, done) }
                                                    }
                                                    if (isPodcastPage) {
                                                        copy()
                                                    } else {
                                                        overlays.showSheet(title) { close ->
                                                            ShareChoiceSheet(id, name, onCopy = { close(); copy() }, onTogether = close)
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                        if (isPodcastPage) {
                                            MvSheetAction(
                                                label = context.getString(R.string.mypl_pod_update),
                                                hint = context.getString(R.string.mypl_pod_update_hint),
                                                icon = LibraryIcons.Refresh,
                                                onClick = {
                                                    dismiss()
                                                    model.updatePodcast(id)
                                                },
                                            )
                                        }
                                        if (canRefresh) {
                                            MvSheetAction(
                                                label = context.getString(R.string.refresh_title),
                                                icon = LibraryIcons.Refresh,
                                                enabled = !refreshBusy,
                                                onClick = {
                                                    dismiss()
                                                    playlist?.let { toolSheets.refreshChoice(it) }
                                                },
                                            )
                                        }
                                        if (header.canPin) {
                                            MvSheetAction(
                                                label = context.getString(if (isPodcastPage) (if (header.pinned) R.string.mypl_pod_unpin_label else R.string.mypl_pod_pin_label) else if (header.pinned) R.string.mypl_unpin_label else R.string.mypl_pin_label),
                                                icon = if (header.pinned) LibraryIcons.PinOff else LibraryIcons.Pin,
                                                onClick = {
                                                    dismiss()
                                                    model.setPinned(id, !header.pinned)
                                                },
                                            )
                                        }
                                        if (header.canDelete) {
                                            MvSheetAction(
                                                label = context.getString(if (isPodcastPage) R.string.mypl_pod_delete else R.string.mypl_delete),
                                                icon = MvIcons.Trash,
                                                danger = true,
                                                onClick = {
                                                    dismiss()
                                                    confirmDelete = true
                                                },
                                            )
                                        }
                                    }
                                }
                            },
                            onCancelDelete = { confirmDelete = false },
                            onDelete = { model.delete(id) { actions.up() } },
                        )
                        }
                    }
                    if (tracks.isNotEmpty()) {
                        // Item selalu ada; hanya isinya yang membuka/menutup tinggi (tanpa animateItem), jadi tidak ada
                        // sisip/hapus item yang memicu kedip dan daftar di bawahnya turun/naik mulus bersama tinggi kolom.
                        item(key = "filter") {
                            MvReveal(filtering) {
                                FilterField(
                                    value = filter,
                                    onValueChange = { filter = it },
                                    placeholder = stringResource(R.string.search_result_filter_hint),
                                    modifier = Modifier.padding(horizontal = gutter).padding(bottom = 12.dp),
                                    focusRequester = filterFocus,
                                )
                            }
                        }
                    }
                    // Bilah pilih selalu ada sebagai item; MvReveal memudar + membuka tinggi saat mode pilih menyala/mati,
                    // jadi daftar di bawahnya turun/naik mulus (bukan muncul tiba-tiba).
                    run {
                        item(key = "selbar") {
                          MvReveal(selection.active) {
                            TrackSelectionBar(
                                count = selection.count,
                                total = tracks.size,
                                onSelectAll = { selection = selection.selectAll(tracks.map { it.id.value }) },
                                onClear = { selection = SelectionState<String>().enter() },
                                onCancel = { selection = selection.exit() },
                                onCopy = { playlist?.let { p -> sheets.transfer(p, selection.selected, TransferMode.Copy) { selection = selection.exit() } } },
                                onMove = { playlist?.let { p -> sheets.transfer(p, selection.selected, TransferMode.Move) { selection = selection.exit() } } },
                                onDelete = { model.removeTracks(id, selection.selected.toList()) { selection = selection.exit() } },
                                modifier = mvItem().padding(start = gutter, end = gutter, bottom = SECTION_GAP),
                                podcast = playlist?.let { isPodcastPlaylist(it, podcastIds) } == true,
                            )
                          }
                        }
                    }
                    if (body is MyPlaylistBody.Empty) {
                        item(key = "empty") {
                            MvEmptyState(MvIcons.Music, stringResource(R.string.mypl_empty), mvItem().padding(horizontal = gutter), compact = true)
                        }
                    } else if (body is MyPlaylistBody.Tracks) {
                        // likedIds / isPlayingRow dihitung di luar isi LazyColumn (di-remember): dulu dihitung ulang O(jumlah lagu suka + lagu daftar)
                        // tiap isi daftar dijalankan ulang (tiap status pemutaran berubah), yang membuat halaman podcast panjang berat.
                        val likedIds = likedIdsAll
                        val isPlayingRow = songMatcher
                        val activity = rowActivityOf(playback.status)
                        // Hapus/pindah baris: baris memudar keluar dan sisanya bergeser dengan pegas; gerak dikurangi = langsung.
                        val needle = filter.trim().lowercase()
                        val shownRows =
                            if (needle.isEmpty()) {
                                body.rows
                            } else {
                                body.rows.filter {
                                    it.track.title.lowercase().contains(needle) ||
                                        it.track.artistText.lowercase().contains(needle) ||
                                        it.track.album.lowercase().contains(needle)
                                }
                            }
                        if (shownRows.isEmpty()) {
                            item(key = "nomatch") {
                                BasicText(
                                    stringResource(R.string.search_no_match),
                                    style = MvTheme.type.body.copy(color = MvTheme.colors.inkMuted),
                                    modifier = mvItem().padding(horizontal = gutter, vertical = 16.dp),
                                )
                            }
                        }
                        items(shownRows, contentType = { "MyPlaylistScreen:items:547" }, key = { it.track.id.value }) { row ->
                            // zIndex harus di pembungkus item LazyColumn (bukan di dalam Box ini), kalau tidak baris yang
                            // diseret tetap tergambar di belakang baris sesudahnya.
                            Box(Modifier.zIndex(if (row.track.id.value == activeId && phase != PH_NONE) 10f else 0f)) {
                                val t = row.track
                                val blocked = model.offlineBlocked(t, downloaded)
                                val active = isPlayingRow(t.songRef()) && activity != RowActivity.None
                                val rid = t.id.value
                                val canDrag = needle.isEmpty() && !selection.active && tracks.size >= 2
                                val isActive = rid == activeId && phase != PH_NONE
                                val rowShape = MvTheme.shapes.row
                                val liveTo = dragTarget
                                val shiftTarget = if (liveTo >= 0) rowShift(row.index, activeFrom, liveTo, rowHeight) else 0f
                                // Begitu urutan di penyimpanan berubah, posisi layout baris sudah pindah satu slot; geseran
                                // visual harus langsung 0 (snap). Kalau dianimasikan menuju 0, baris tampil bergeser ganda
                                // lalu "melompat" kembali. Animasi hanya dipakai saat seret (baris lain membuka celah).
                                val orderApplied = phase == PH_SETTLE
                                // Baris yang tidak sedang terdampak seretan tidak membuat animasi sama sekali (ringan seperti Mochy).
                                val shiftShown =
                                    if (phase == PH_NONE && liveTo < 0) {
                                        0f
                                    } else {
                                        val shiftAnim by animateFloatAsState(
                                            shiftTarget,
                                            if (reduceMotion || orderApplied) snap() else tween(QUEUE_SHIFT_MS),
                                            label = "playlistShift",
                                        )
                                        if (orderApplied) 0f else shiftAnim
                                    }
                                TrackItem(
                                    modifier =
                                        (
                                            // Selama seret/meluncur, posisi diurus manual; animasi penempatan LazyColumn dimatikan agar tidak dobel.
                                            if (reduceMotion || phase != PH_NONE) {
                                                Modifier.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null)
                                            } else {
                                                mvItem()
                                            }
                                        )
                                            .then(if (row.index == 0 || rowHeight == 0f) Modifier.onSizeChanged { rowHeight = it.height.toFloat() } else Modifier)
                                            .graphicsLayer {
                                                translationY =
                                                    when {
                                                        isActive && phase == PH_DRAG -> clampDrag(dragDy)
                                                        isActive -> settle.value
                                                        liveTo >= 0 -> shiftShown
                                                        else -> 0f
                                                    }
                                                val lifted = isActive && phase != PH_SETTLE
                                                val sc = if (lifted) QUEUE_PICKUP_SCALE else 1f
                                                scaleX = sc
                                                scaleY = sc
                                                shadowElevation = if (lifted) 12f else 0f
                                                shape = rowShape
                                            }
                                            .then(if (isActive) Modifier.background(MvTheme.colors.raised, rowShape) else Modifier),
                                    dragHandle =
                                        if (canDrag) {
                                            DragHandleSpec(
                                                onStart = { y ->
                                                    if (phase == PH_NONE && optimistic == null) {
                                                        activeId = rid
                                                        activeFrom = row.index
                                                        dragDy = 0f
                                                        fingerY = y
                                                        reorderScope.launch { settle.snapTo(0f) }
                                                        phase = PH_DRAG
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    }
                                                },
                                                onDelta = { dy ->
                                                    if (phase == PH_DRAG && activeId == rid) {
                                                        dragDy += dy
                                                        fingerY += dy
                                                    }
                                                },
                                                onEnd = { commit ->
                                                    if (phase == PH_DRAG && activeId == rid) {
                                                        val r = reorderRelease(activeFrom, clampDrag(dragDy), rowHeight, tracks.size, commit)
                                                        val mv = r.move
                                                        reorderScope.launch {
                                                            settle.snapTo(r.settleOffset)
                                                            if (mv != null) {
                                                                // Urutan baru dipakai seketika; simpan berjalan paralel, animasi tidak menunggunya.
                                                                pendingSig = orderSig
                                                                optimistic = mv
                                                            }
                                                            phase = PH_SETTLE
                                                            if (mv != null) model.move(id, mv.first, mv.second)
                                                            settle.animateTo(0f, if (reduceMotion) tween(0) else tween(QUEUE_SETTLE_MS))
                                                            phase = PH_NONE
                                                            activeId = null
                                                        }
                                                    }
                                                },
                                                onNudge = { delta ->
                                                    if (phase == PH_NONE) nudgeTarget(row.index, delta, tracks.size)?.let { model.move(id, row.index, it) }
                                                },
                                            )
                                        } else {
                                            null
                                        },
                                    row = row,
                                    gutter = gutter,
                                    selecting = selection.active,
                                    selected = selection.isSelected(t.id.value),
                                    active = active,
                                    activity = activity,
                                    dimmed = blocked,
                                    hintFor = { dir ->
                                        swipeHintFor(selection.active, dir, selection.isSelected(t.id.value), trackIdentity(t) in likedIds.value, blocked, model.isCurrent(t))
                                    },
                                    onSwipe = { dir ->
                                        when (swipeActionFor(selection.active, dir, model.isCurrent(t))) {
                                            SwipeAction.None -> Unit
                                            SwipeAction.ToggleSelect -> selection = selection.swipeToggle(t.id.value)
                                            SwipeAction.AddToQueue -> model.addToQueue(t, downloaded = downloaded)
                                            SwipeAction.ToggleLike -> model.toggleLike(t)
                                        }
                                    },
                                    onClick = {
                                        when {
                                            selection.active -> selection = selection.toggle(t.id.value)
                                            blocked -> model.post(LibraryNotice.OfflineBlocked)
                                            active -> actions.togglePlayPause()
                                            else -> actions.playTracks(tracks, row.index)
                                        }
                                    },
                                    // Tahan lama = pilih lagu ini (masuk mode pilih); menu lagu lewat tombol ⋯.
                                    onLongClick = { selection = selection.longPress(t.id.value) },
                                    onMenu = {
                                        playlist?.let { p -> trackMenu.show(t, p, downloaded) }
                                    },
                                )
                            }
}
                    }
                }
            }
        }
        // Tombol kembali + cari MELAYANG di atas daftar: tetap di layar saat digulir (dulu ikut tergulir pergi bersama sampul).
        if (body is MyPlaylistBody.Tracks || body is MyPlaylistBody.Empty) {
            val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
            val container by mvAnimatedColor(if (scrolled) MvTheme.colors.bg.copy(alpha = 0.92f) else MvTheme.colors.bg.copy(alpha = 0.6f), "mylFloatBtn")
            val top = contentPadding.calculateTopPadding() + 8.dp + 12.dp
            HeroRoundButton(
                SearchIcons.ArrowLeft,
                stringResource(R.string.mypl_back),
                actions.up,
                size = 44.dp,
                iconSize = 22.dp,
                container = container,
                modifier = Modifier.align(Alignment.TopStart).padding(top = top, start = gutter),
            )
            if (playlist?.tracks?.isNotEmpty() == true) {
                HeroRoundButton(
                    MvIcons.Search,
                    stringResource(R.string.mypl_search),
                    {
                        filtering = !filtering
                        if (!filtering) filter = ""
                    },
                    size = 44.dp,
                    iconSize = 22.dp,
                    container = container,
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = top, end = gutter),
                )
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

/**
 * Header playlist layar penuh (gaya halaman hasil Cari): mosaik sampul lagu (2x2) selebar layar yang memudar ke latar,
 * tombol kembali (kiri atas) dan cari-di-playlist (kanan atas), lalu judul + "N lagu • durasi" di bawah. Tidak ada
 * ikon pensil; ganti nama lewat menu ⋯ (kolom ganti nama tampil di tempat judul).
 */
@Composable
private fun MyPlaylistHero(
    header: MyPlaylistHeader,
    tracks: List<Track>,
    seed: String,
    gutter: Dp,
    renaming: Boolean,
    onRename: (String) -> Unit,
    onCancelRename: () -> Unit,
) {
    val c = MvTheme.colors
    var draft by remember(renaming, header.name) { mutableStateOf(header.name) }
    val urls = remember(tracks) { tracks.mapNotNull { t -> t.coverUrl?.takeIf { it.isNotBlank() } }.distinct().take(4) }
    val totalSeconds = tracks.sumOf { it.durationSeconds ?: 0 }
    val subtitle =
        if (header.trackCount == 0) {
            stringResource(R.string.mypl_no_tracks)
        } else {
            listOfNotNull(
                stringResource(R.string.library_track_count, header.trackCount),
                totalSeconds.takeIf { it > 0 }?.let { formatDuration(it.toDouble()) },
            ).joinToString(" \u2022 ")
        }
    Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
        CoverMosaic(urls, seed, Modifier.fillMaxSize())
        // Pudar atas: tepi atas sampul memudar dari warna header (`bg`) ke transparan, jadi header dan sampul menyatu
        // tanpa garis batas keras (efek blur halus). Ikut tergulir bersama sampul.
        Box(
            Modifier
                .fillMaxWidth()
                .height(140.dp)
                .align(Alignment.TopStart)
                .background(
                    Brush.verticalGradient(
                        0f to c.bg,
                        0.15f to c.bg.copy(alpha = 0.92f),
                        0.35f to c.bg.copy(alpha = 0.72f),
                        0.55f to c.bg.copy(alpha = 0.42f),
                        0.78f to c.bg.copy(alpha = 0.16f),
                        1f to c.bg.copy(alpha = 0f),
                    ),
                ),
        )
        // Blur progresif bawah (Android 12+): salinan mosaik yang diburamkan, hanya terlihat di separuh bawah (ditopeng
        // gradasi), jadi sampul makin buram menuju judul dan tidak ada detail gambar yang tersisa di belakang teks.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && MvPerf.blurOn) {
            CoverMosaic(
                urls,
                seed,
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.3f to Color.Transparent,
                                0.62f to Color.Black,
                                1f to Color.Black,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                    .mvSoftBlur(),
            )
        }
        // Gelapkan bawah: lebih awal dan lebih landai supaya sampul benar-benar lebur ke latar di belakang judul/info
        // dan tidak ada tepi sampul yang tampak di batas bawah hero.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.3f to c.bg.copy(alpha = 0f),
                        0.5f to c.bg.copy(alpha = 0.3f),
                        0.68f to c.bg.copy(alpha = 0.68f),
                        0.82f to c.bg.copy(alpha = 0.92f),
                        0.93f to c.bg,
                        1f to c.bg,
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = gutter)
                .padding(bottom = 8.dp),
        ) {
            if (renaming) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(MvTheme.shapes.control)
                            .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.control)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it.take(MAX_USER_PLAYLIST_NAME) },
                            singleLine = true,
                            textStyle = MvTheme.type.bodyLarge.copy(color = c.ink),
                            cursorBrush = SolidColor(c.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    MvRoundAction(LibraryIcons.Check, stringResource(R.string.mypl_rename_save), onClick = { onRename(draft) }, tint = c.accent)
                    MvRoundAction(MvIcons.Close, stringResource(R.string.mypl_rename_cancel), onClick = onCancelRename)
                }
            } else {
                BasicText(
                    header.name,
                    style = MvTheme.type.pageTitle.copy(color = c.ink),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
            }
            BasicText(
                subtitle,
                style = MvTheme.type.body.copy(color = c.inkMuted),
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionRow(
    hasTracks: Boolean,
    podcast: Boolean,
    confirmDelete: Boolean,
    gutter: Dp,
    playKind: PlayButtonKind,
    onPlay: () -> Unit,
    shuffleActive: Boolean,
    onShuffle: () -> Unit,
    /** Segarkan dari sumber sedang berjalan: tombol Muat ulang berputar muncul di samping sampai selesai. */
    refreshing: Boolean,
    onMore: () -> Unit,
    onCancelDelete: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = MvTheme.colors
    // Putar BULAT (56 dp terisi), Acak dan Lainnya (⋯) bulat 44 dp. Unduh semua, Perbarui, Sematkan, Ganti nama, Hapus ada di menu ⋯.
    Column(Modifier.padding(horizontal = gutter).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            MvRoundAction(
                if (playKind == PlayButtonKind.Pause) LibraryIcons.PauseFilled else LibraryIcons.PlayFilled,
                stringResource(
                    when (playKind) {
                        PlayButtonKind.PlayAll -> R.string.search_play_all
                        PlayButtonKind.Pause -> R.string.mypl_play_pause
                        PlayButtonKind.Resume -> R.string.mypl_play_resume
                    },
                ),
                onClick = onPlay,
                enabled = hasTracks,
                primary = true,
            )
            id.my.aurely.app.designsystem.MvShuffleRoundAction(
                active = shuffleActive,
                contentDescription = stringResource(R.string.search_shuffle),
                onClick = onShuffle,
                enabled = hasTracks,
            )
            if (refreshing) {
                MvRoundAction(LibraryIcons.Refresh, stringResource(R.string.refresh_title), onClick = {}, spinning = true)
            }
            MvRoundAction(MvIcons.MoreHorizontal, stringResource(if (podcast) R.string.mypl_pod_more else R.string.mypl_more), onMore)
        }
        if (confirmDelete) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(stringResource(if (podcast) R.string.mypl_pod_delete_confirm else R.string.mypl_delete_confirm), style = MvTheme.type.body.copy(color = c.inkMuted))
                MvButton(stringResource(R.string.mypl_delete_cancel), onClick = onCancelDelete, variant = MvButtonVariant.Secondary, horizontalPadding = 16.dp)
                MvButton(stringResource(R.string.mypl_delete_yes), onClick = onDelete, variant = MvButtonVariant.Danger, horizontalPadding = 16.dp)
            }
        }
    }
}

@Composable
private fun TrackItem(
    row: TrackRowState,
    gutter: androidx.compose.ui.unit.Dp,
    selecting: Boolean,
    selected: Boolean,
    active: Boolean,
    activity: RowActivity,
    dimmed: Boolean,
    hintFor: (SwipeDirection) -> id.my.aurely.shared.library.SwipeHint,
    onSwipe: (SwipeDirection) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
    dragHandle: DragHandleSpec? = null,
) {
    val t = row.track
    SwipeableRow(hintFor = hintFor, onSwipe = onSwipe, modifier = modifier.padding(horizontal = gutter).then(if (dimmed) Modifier.alpha(0.5f) else Modifier)) {
        PlaylistTrackLine(
            title = t.title,
            artist = listOfNotNull(t.artistText.takeIf { it.isNotBlank() }, t.durationSeconds?.let { formatDuration(it.toDouble()) }).joinToString(" \u2022 "),
            coverUrl = t.coverUrl,
            coverSeed = t.id.value,
            selecting = selecting,
            selected = selected,
            active = active,
            activity = activity,
            onClick = onClick,
            onLongClick = onLongClick,
            trailing =
                if (selecting) {
                    null
                } else {
                    {
                        // Titik tiga tegak = menu (hapus, dll); di kanannya pegangan 6 titik untuk seret urut ulang.
                        MvIconButton(MvIcons.MoreVertical, stringResource(R.string.menu_options_for, t.title), onMenu, boxSize = ROW_BUTTON, iconSize = ROW_ICON)
                        if (dragHandle != null) DragHandle(dragHandle)
                    }
                },
        )
    }
}

/**
 * Baris lagu halaman playlist (legacy `TrackLine`): `px-2 py-2`, sampul 48 dp dengan lapisan hitam 40% + ikon putar
 * (batang equalizer saat aktif), judul `text-sm font-medium`, artis `text-xs`. Baris aktif = latar `raised`; mode pilih =
 * lingkaran centang 24 dp di kiri dan latar aksen 10% bila terpilih. Berbeda dari `MvTrackRow` (judul 16 / artis 14).
 */
@Composable
private fun PlaylistTrackLine(
    title: String,
    artist: String,
    coverUrl: String?,
    coverSeed: String,
    selecting: Boolean,
    selected: Boolean,
    active: Boolean,
    activity: RowActivity,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    trailing: (@Composable () -> Unit)?,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.row
    val nowPlaying = stringResource(R.string.ds_track_now_playing)
    val background =
        when {
            selecting && selected -> c.accent.copy(alpha = 0.10f)
            !selecting && active -> c.raised
            else -> null
        }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .mvPressScale(source, pressedScale = 0.985f)
                .clip(shape)
                .then(if (background != null) Modifier.background(background, shape) else Modifier)
                .mvFocusRing(source, shape)
                .mvCombinedClickable(source, onLongClick = onLongClick, onClick = onClick)
                .semantics { if (active) stateDescription = nowPlaying }
                .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(if (selecting) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Box(
                Modifier
                    .size(24.dp)
                    .clip(MvTheme.shapes.control)
                    .then(if (selected) Modifier.background(c.accent, MvTheme.shapes.control) else Modifier.border(2.dp, c.inkMuted, MvTheme.shapes.control)),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) MvIcon(LibraryIcons.Check, contentDescription = null, tint = c.onAccent, size = 16.dp)
            }
        }
        Box(Modifier.size(MvTheme.dims.coverRow)) {
            MvCoverArt(size = MvTheme.dims.coverRow) { CoverImage(coverUrl, coverSeed) }
            if (!selecting && active) {
                Box(
                    Modifier.matchParentSize().clip(MvTheme.shapes.thumb).background(Color.Black.copy(alpha = 0.4f)),
                    contentAlignment = Alignment.Center,
                ) {
                    when (activity) {
                        RowActivity.Playing, RowActivity.Paused -> MvPlayingBars(playing = activity == RowActivity.Playing, color = Color.White)
                        RowActivity.Loading -> MvSpinner(color = Color.White, size = 20.dp)
                        else -> MvIcon(MvIcons.Play, contentDescription = null, tint = Color.White, size = 20.dp)
                    }
                }
            }
        }
        Column(Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = MvTheme.type.bodyMedium.copy(color = if (active && !selecting) c.accent else c.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = artist,
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) trailing()
    }
}


/** Pegangan seret urut ulang baris playlist (titik 6, sama dengan antrean). */
private class DragHandleSpec(
    val onStart: (Float) -> Unit,
    val onDelta: (Float) -> Unit,
    val onEnd: (Boolean) -> Unit,
    val onNudge: (Int) -> Unit,
)

@Composable
private fun DragHandle(spec: DragHandleSpec) {
    // Simpan referensi koordinat saja; posisi dihitung hanya saat seretan mulai (bukan tiap frame gulir).
    val coords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    var gripTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val current by rememberUpdatedState(spec)
    Box(
        Modifier
            .size(width = 36.dp, height = ROW_BUTTON)
            .onPlaced { coords[0] = it }
            .semantics {
                customActions =
                    buildList {
                        add(CustomAccessibilityAction("\u2191") { current.onNudge(-1); true })
                        add(CustomAccessibilityAction("\u2193") { current.onNudge(1); true })
                    }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        gripTick++
                        current.onStart((coords[0]?.takeIf { it.isAttached }?.boundsInRoot()?.top ?: 0f) + offset.y)
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        current.onDelta(amount.y)
                    },
                    onDragEnd = { current.onEnd(true) },
                    onDragCancel = { current.onEnd(false) },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(
            PlayerIcons.GripVertical,
            stringResource(R.string.queue_drag_handle),
            modifier = Modifier.mvIconFx(id.my.aurely.app.designsystem.MvIconFx.Pop, gripTick),
            tint = MvTheme.colors.inkMuted,
            size = ROW_ICON,
        )
    }
}

/** Ukuran legacy halaman playlist (Tailwind: `space-y-6`, `w-28`, `text-2xl`, `icon-btn h-9 w-9`, ikon `h-4 w-4`). */
private val SECTION_GAP = 24.dp

private const val PH_NONE = 0
private const val PH_DRAG = 1
private const val PH_SETTLE = 3

/** Indeks item kolom cari di LazyColumn: header = 0, baris aksi = 1, kolom cari = 2. */
private const val FILTER_ITEM_INDEX = 2
private val ROW_BUTTON = 44.dp
private val ROW_ICON = 20.dp
