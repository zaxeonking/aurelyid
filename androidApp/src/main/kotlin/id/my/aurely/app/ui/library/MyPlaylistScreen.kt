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
    val shareSong: ((Track) -> Unit)? = null,
    val up: () -> Unit,
    val playTracks: (List<Track>, Int) -> Unit,
    val togglePlayPause: () -> Unit,
    val startRadio: (Track) -> Unit,
    val radioNothingFound: kotlinx.coroutines.flow.Flow<Unit>,
)

@Composable
fun MyPlaylistScreen(
    model: MyPlaylistModel,
    picker: PlaylistPickerModel,
    tools: PlaylistToolsModel,
    id: String,
    contentPadding: PaddingValues,
    actions: MyPlaylistActions,
    links: PlaylistLinkModel,
    onOpenAccounts: () -> Unit,
    playback: PlaybackState,
    shareLinks: ShareLinkModel? = null,
    shuffleOn: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val gutter = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val reduceMotion = MvTheme.motion.reduce
    val storedPlaylist by remember(model, id) { model.playlist(id) }.collectAsStateCached<id.my.aurely.shared.domain.playlist.UserPlaylist?>("mypl.pl.$id", null)
    val likedIdentities by model.likedKeys.collectAsStateCached("mypl.liked", emptySet<String>())
    val posted by model.notice.collectAsState()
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
    BackHandler(enabled = selection.active) { selection = selection.exit() }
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
    val reorderScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var rowHeight by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableIntStateOf(PH_NONE) }
    var activeId by remember { mutableStateOf<String?>(null) }
    var activeFrom by remember { mutableIntStateOf(-1) }
    var pendingSig by remember { mutableIntStateOf(0) }
    var dragDy by remember { mutableFloatStateOf(0f) }
    var fingerY by remember { mutableFloatStateOf(0f) }
    val settle = remember { Animatable(0f) }
    fun clampDrag(dy: Float): Float =
        if (activeFrom < 0 || rowHeight <= 0f) dy else dy.coerceIn(-activeFrom * rowHeight, (trackCount - 1 - activeFrom) * rowHeight)
    var viewTop by remember { mutableFloatStateOf(0f) }
    var viewBottom by remember { mutableFloatStateOf(0f) }
    val topInset = with(density) { contentPadding.calculateTopPadding().toPx() }
    val bottomInset = with(density) { (contentPadding.calculateBottomPadding() + 72.dp).toPx() }
    val orderSig = remember(storedPlaylist?.tracks) { storedPlaylist?.tracks.orEmpty().fold(1) { h, t -> 31 * h + t.id.value.hashCode() } }
    val dragging = phase == PH_DRAG
    val dragTarget by remember(trackCount) {
        derivedStateOf { if (phase == PH_DRAG) reorderTarget(activeFrom, clampDrag(dragDy), rowHeight, trackCount) else -1 }
    }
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
    LaunchedEffect(orderSig) {
        if (optimistic != null && orderSig != pendingSig) optimistic = null
    }
    LaunchedEffect(optimistic) {
        if (optimistic == null) return@LaunchedEffect
        delay(1500)
        optimistic = null
    }
    val filterFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(filtering) {
        if (filtering) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { filterFocus.requestFocus() }
            keyboard?.show()
            listState.animateScrollToItem(FILTER_ITEM_INDEX)
        } else {
            keyboard?.hide()
        }
    }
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
    val collab = rememberCollab(id)
    val peopleTitle = stringResource(R.string.collab_people)
    val historyTitle = stringResource(R.string.collab_history)
    val inviteTitle = stringResource(R.string.collab_add_person)
    val moreTitle = stringResource(R.string.mypl_more)
    val context = LocalContext.current
    LaunchedEffect(actions.radioNothingFound, model) {
        actions.radioNothingFound.collect { model.post(LibraryNotice.RadioNothingFound) }
    }
    LaunchedEffect(playlist?.tracks) {
        if (selection.active) playlist?.let { selection = selection.retain(it.tracks.map { t -> t.id.value }) }
    }

    Box(modifier.fillMaxSize()) {
        val likedIdsAll = remember(likedIdentities) { lazy(LazyThreadSafetyMode.NONE) { likedIdentities } }
        val songMatcher = remember(playlist?.tracks, playback.currentTrack) {
            makeSongMatcher(playlist?.tracks.orEmpty().map { it.songRef() }, playback.currentTrack?.songRef())
        }
        LazyColumn(
            state = listState,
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
                                val showCover = remember(tracks) { tracks.firstNotNullOfOrNull { t -> t.coverUrl?.takeIf { u -> u.isNotBlank() } } }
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
                                    people = {
                                        if (!isLikedPlaylistId(id)) {
                                            PlaylistPeople(collab) {
                                                overlays.showSheet(peopleTitle) { dismiss ->
                                                    PeopleSheet(
                                                        id,
                                                        onAdd = {
                                                            dismiss()
                                                            val name = playlist?.name ?: header.name
                                                            overlays.showSheet(inviteTitle) { _ -> InviteSheet(id, name, tracks) }
                                                        },
                                                        onDone = { dismiss() },
                                                    )
                                                }
                                            }
                                        }
                                    },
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
                                        collab?.takeIf { it.members.size >= 2 }?.let { shared ->
                                            MvSheetAction(label = historyTitle, onClick = {
                                                dismiss()
                                                overlays.showSheet(historyTitle) { _ -> CollabHistorySheet(shared.id) }
                                            })
                                        }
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
                                                            ShareChoiceSheet(
                                                                id,
                                                                onCopy = { close(); copy() },
                                                                onTogether = {
                                                                    close()
                                                                    overlays.showSheet(inviteTitle) { _ -> InviteSheet(id, name, tracks) }
                                                                },
                                                            )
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
                        val likedIds = likedIdsAll
                        val isPlayingRow = songMatcher
                        val activity = rowActivityOf(playback.status)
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
                                val orderApplied = phase == PH_SETTLE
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

@Composable
private fun MyPlaylistHero(
    header: MyPlaylistHeader,
    tracks: List<Track>,
    seed: String,
    gutter: Dp,
    renaming: Boolean,
    people: @Composable () -> Unit,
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
            if (!renaming) people()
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
    refreshing: Boolean,
    onMore: () -> Unit,
    onCancelDelete: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = MvTheme.colors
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
                        MvIconButton(MvIcons.MoreVertical, stringResource(R.string.menu_options_for, t.title), onMenu, boxSize = ROW_BUTTON, iconSize = ROW_ICON)
                        if (dragHandle != null) DragHandle(dragHandle)
                    }
                },
        )
    }
}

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

private class DragHandleSpec(
    val onStart: (Float) -> Unit,
    val onDelta: (Float) -> Unit,
    val onEnd: (Boolean) -> Unit,
    val onNudge: (Int) -> Unit,
)

@Composable
private fun DragHandle(spec: DragHandleSpec) {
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

private val SECTION_GAP = 24.dp

private const val PH_NONE = 0
private const val PH_DRAG = 1
private const val PH_SETTLE = 3

private const val FILTER_ITEM_INDEX = 2
private val ROW_BUTTON = 44.dp
private val ROW_ICON = 20.dp
