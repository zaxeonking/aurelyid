package com.musicverse.app.ui.player

import com.musicverse.app.designsystem.mvAnimatedColor
import androidx.compose.animation.core.Animatable
import com.musicverse.app.designsystem.mvIconSwap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvPlayingBars
import com.musicverse.app.designsystem.MvSpinner
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.player.PlayerSnapshot
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.domain.player.upcomingTracks
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.formatDuration
import com.musicverse.shared.playerui.MainButtonKind
import com.musicverse.shared.playerui.MainButtonLabel
import com.musicverse.shared.playerui.NowSubtitle
import com.musicverse.shared.playerui.QUEUE_PICKUP_SCALE
import com.musicverse.shared.playerui.QUEUE_SETTLE_MS
import com.musicverse.shared.playerui.QUEUE_SHIFT_MS
import com.musicverse.shared.playerui.StatusText
import com.musicverse.shared.playerui.autoScrollStep
import com.musicverse.shared.playerui.canReorder
import com.musicverse.shared.playerui.describeMainButton
import com.musicverse.shared.playerui.nowSubtitle
import com.musicverse.shared.playerui.nudgeTarget
import com.musicverse.shared.playerui.queuePositionText
import com.musicverse.shared.playerui.reorderRelease
import com.musicverse.shared.playerui.reorderTarget
import com.musicverse.shared.playerui.rowShift
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.launch

/**
 * Panel antrean (Fase 23.4, PAR-QUE-03/04): baris "Sedang diputar", daftar "Berikutnya" (ketuk = putar,
 * tahan lalu seret pegangan 6 titik = urut ulang; tidak ada menu tahan). Seluruh keputusan (tujuan, geser baris, gulir otomatis) ada di
 * `shared/playerui/QueuePanelLogic.kt`; di sini hanya terjemahan sentuhan dan animasi.
 */
@Composable
fun MvQueuePanel(
    snapshot: PlayerSnapshot,
    dispatch: (UserAction) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    cover: ((Track) -> (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)?) = { null },
) {
    val c = MvTheme.colors
    val state = snapshot.state
    // Dihitung ulang hanya bila antrean/urutan berubah, bukan tiap detak posisi pemutaran.
    val upcoming = remember(state.queue, state.currentIndex, state.shuffleOrder) { upcomingTracks(state.queue, state.currentIndex, state.shuffleOrder) }
    val upcomingTrackList = remember(upcoming) { upcoming.map { it.track } }
    val upcomingNumbers = remember(upcoming) { upcoming.map { it.index + 1 } }
    // Tanpa latar sendiri: permukaan (solid/kaca/garis) disediakan sheet atau panel sidebar pemakainya.
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp), // legacy px-4 pb-2 pt-3, tombol tutup -mr-2
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                MvIcon(PlayerIcons.ListMusic, contentDescription = null, tint = c.accent, size = 20.dp) // legacy h-5 w-5
                BasicText(
                    stringResource(R.string.queue_title),
                    style = MvTheme.type.emptyTitle.copy(color = c.ink), // legacy font-display text-lg font-bold
                    modifier = Modifier.padding(start = 8.dp).semantics { heading() }, // legacy gap-2
                )
                queuePositionText(state.currentIndex, state.queue.size)?.let {
                    BasicText(it, style = MvTheme.type.caption.copy(color = c.inkMuted), modifier = Modifier.padding(start = 8.dp)) // legacy text-xs
                }
            }
            MvIconButton(MvIcons.Close, stringResource(R.string.action_close), onClose, tint = c.ink)
        }

        val scroll = rememberScrollState()
        // Jendela baris dihitung dari ukuran layout + posisi gulir (bukan koordinat layar): boundsInRoot() terpotong/basi
        // saat panel masih beranimasi masuk (transform graphicsLayer tidak memicu onGloballyPositioned), akibatnya
        // jendela macet di FIRST_PAINT_ROWS dan baris ke-16 dst. kosong walau antrean 79 lagu.
        val viewRef = remember { arrayOfNulls<LayoutCoordinates>(1) }
        var viewHeight by remember { mutableFloatStateOf(0f) }
        var headerHeight by remember { mutableFloatStateOf(0f) }
        Column(
            Modifier.weight(1f)
                .onGloballyPositioned { viewRef[0] = it }
                .onSizeChanged { viewHeight = it.height.toFloat() }
                .verticalScroll(scroll)
                .padding(start = 8.dp, end = 8.dp, bottom = 16.dp), // legacy px-2 pb-4
        ) {
            Column(Modifier.fillMaxWidth().onSizeChanged { headerHeight = it.height.toFloat() }) {
            state.currentTrack?.let { track ->
                BasicText(
                    stringResource(R.string.player_full_title),
                    style = MvTheme.type.button.copy(color = c.inkMuted), // legacy text-sm font-semibold
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp).semantics { heading() }, // legacy px-2 pb-1 pt-2
                )
                NowRow(track, snapshot, dispatch, cover(track))
            }
            if (upcoming.isEmpty()) {
                BasicText(
                    stringResource(R.string.queue_empty),
                    style = MvTheme.type.body.copy(color = c.inkMuted),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp), // legacy px-2 py-4
                )
            } else {
                Row(Modifier.padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 4.dp)) { // legacy px-2 pb-1 pt-4
                    BasicText(
                        stringResource(R.string.queue_upcoming),
                        style = MvTheme.type.button.copy(color = c.inkMuted),
                        modifier = Modifier.semantics { heading() },
                    )
                    BasicText(
                        " · ${upcoming.size}" + if (snapshot.queueState.shuffle) " · " + stringResource(R.string.queue_shuffled).lowercase() else "",
                        style = MvTheme.type.button.copy(color = c.inkMuted),
                    )
                }
            }
            } // header
            if (upcoming.isNotEmpty()) {
                UpcomingList(
                    tracks = upcomingTrackList,
                    numbers = upcomingNumbers,
                    scrollBy = { scroll.scrollBy(it) },
                    viewport = {
                        val v = viewRef[0]
                        if (v != null && v.isAttached) {
                            val top = v.positionInRoot().y
                            top to top + v.size.height
                        } else {
                            0f to 0f
                        }
                    },
                    window = {
                        val top = scroll.value - headerHeight
                        top to top + viewHeight
                    },
                    onPlay = { pos -> dispatch(UserAction.PlayQueueItem(upcoming[pos].index)) },
                    onMove = { from, to -> dispatch(UserAction.MoveUpcoming(from, to)) },
                    cover = cover,
                )
            }
        }
    }
}

/**
 * Antrean room Listen Together untuk TAMU: tampilan yang sama persis dengan [MvQueuePanel] (kepala "Antrean" + tombol tutup,
 * "Sedang diputar" dengan batang aksen + batang bermain, "Berikutnya · N", baris bernomor dengan sampul + durasi), tetapi
 * hanya dilihat: tamu tidak bisa memutar/mengurutkan antrean host, jadi tanpa tombol putar dan pegangan seret.
 */
@Composable
fun MvTogetherQueuePanel(
    nowPlaying: Track?,
    upcoming: List<Track>,
    playing: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    cover: ((Track) -> (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)?) = { null },
) {
    val c = MvTheme.colors
    val shown = remember(upcoming) { upcoming.take(TOGETHER_QUEUE_SHOWN) }
    val hidden = upcoming.size - shown.size
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                MvIcon(PlayerIcons.ListMusic, contentDescription = null, tint = c.accent, size = 20.dp)
                BasicText(
                    stringResource(R.string.queue_title),
                    style = MvTheme.type.emptyTitle.copy(color = c.ink),
                    modifier = Modifier.padding(start = 8.dp).semantics { heading() },
                )
            }
            MvIconButton(MvIcons.Close, stringResource(R.string.action_close), onClose, tint = c.ink)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
            if (nowPlaying != null) {
                val barPx = with(androidx.compose.ui.platform.LocalDensity.current) { 3.dp.toPx() }
                BasicText(
                    stringResource(R.string.player_full_title),
                    style = MvTheme.type.button.copy(color = c.inkMuted),
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp).semantics { heading() },
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(MvTheme.shapes.thumb)
                        .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.thumb)
                        .drawBehind { drawRect(c.accent, size = Size(barPx, size.height)) }
                        .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                        MvPlayingBars(playing = playing, color = c.accent)
                    }
                    MvCoverArt(size = 44.dp, shape = MvTheme.shapes.thumb, image = cover(nowPlaying))
                    Column(Modifier.weight(1f)) {
                        BasicText(nowPlaying.title, style = MvTheme.type.button.copy(color = c.accent), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        BasicText(nowPlaying.artistText, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (upcoming.isEmpty()) {
                BasicText(
                    stringResource(R.string.queue_empty_together),
                    style = MvTheme.type.body.copy(color = c.inkMuted),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
                )
            } else {
                Row(Modifier.padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 4.dp)) {
                    BasicText(
                        stringResource(R.string.queue_upcoming),
                        style = MvTheme.type.button.copy(color = c.inkMuted),
                        modifier = Modifier.semantics { heading() },
                    )
                    BasicText(" · ${upcoming.size}", style = MvTheme.type.button.copy(color = c.inkMuted))
                }
                shown.forEachIndexed { i, track ->
                    androidx.compose.runtime.key(i) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            BasicText(
                                (i + 1).toString(),
                                style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                                modifier = Modifier.width(24.dp),
                                maxLines = 1,
                            )
                            MvCoverArt(size = 44.dp, shape = MvTheme.shapes.thumb, image = cover(track))
                            Column(Modifier.weight(1f)) {
                                BasicText(track.title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                BasicText(track.artistText, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            track.durationSeconds?.let {
                                BasicText(formatDuration(it.toDouble()), style = MvTheme.type.tabular.copy(fontSize = 12.sp, lineHeight = 16.sp, color = c.inkMuted), maxLines = 1)
                            }
                        }
                    }
                }
                if (hidden > 0) {
                    BasicText(
                        stringResource(R.string.together_queue_more, hidden),
                        style = MvTheme.type.caption.copy(color = c.inkMuted),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

private const val TOGETHER_QUEUE_SHOWN = 50

@Composable
private fun NowRow(
    track: Track,
    snapshot: PlayerSnapshot,
    dispatch: (UserAction) -> Unit,
    cover: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)?,
) {
    val c = MvTheme.colors
    val status = snapshot.state.status
    val main = describeMainButton(status)
    val subtitle =
        when (val s = nowSubtitle(status, track.artistText)) {
            is NowSubtitle.Artist -> s.text
            is NowSubtitle.Status -> stringResource(statusRes(s.text))
        }
    val barPx = with(androidx.compose.ui.platform.LocalDensity.current) { 3.dp.toPx() }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MvTheme.shapes.thumb) // legacy rounded-md
            .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.thumb) // legacy bg-raised + shadow-now (inset 3px aksen di kiri)
            .drawBehind { drawRect(c.accent, size = Size(barPx, size.height)) }
            .padding(start = 8.dp, end = 0.dp, top = 8.dp, bottom = 8.dp), // legacy px-2 py-2
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) { // legacy w-6
            MvPlayingBars(playing = status == PlaybackStatus.Playing, color = c.accent)
        }
        MvCoverArt(size = 44.dp, shape = MvTheme.shapes.thumb, image = cover) // legacy CoverArt rounded-md
        Column(Modifier.weight(1f)) {
            BasicText(
                track.title,
                style = MvTheme.type.button.copy(color = c.accent), // legacy text-sm font-semibold
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                subtitle,
                style = MvTheme.type.caption.copy(color = mvAnimatedColor(if (status == PlaybackStatus.Error) c.danger else c.inkMuted).value),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val label = stringResource(mainLabelRes(main.label))
        val iconSwap = mvIconSwap()
        androidx.compose.animation.AnimatedContent(targetState = main.kind, transitionSpec = { iconSwap }, label = "queue-main") { kind ->
        when (kind) {
            MainButtonKind.Busy ->
                Box(Modifier.size(MvTheme.dims.touch), contentAlignment = Alignment.Center) {
                    // Memuat/buffering tetap bisa dijeda; mencari audio tidak (tombol nonaktif).
                    MvSpinner(color = c.accent, size = 20.dp)
                    if (!main.disabled) {
                        MvIconButton(MvIcons.Pause, label, { dispatch(UserAction.Pause) }, tint = c.accent, iconSize = 20.dp)
                    }
                }
            else ->
                MvIconButton(
                    icon = if (kind == MainButtonKind.Pause) MvIcons.Pause else MvIcons.Play,
                    contentDescription = label,
                    onClick = { dispatch(UserAction.TogglePlayPause) },
                    enabled = !main.disabled,
                    tint = c.accent,
                    iconSize = 20.dp, // legacy h-5 w-5
                )
        }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UpcomingList(
    tracks: List<Track>,
    numbers: List<Int>,
    scrollBy: suspend (Float) -> Float,
    viewport: () -> Pair<Float, Float>,
    window: () -> Pair<Float, Float>,
    onPlay: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    cover: (Track) -> (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)?,
) {
    val c = MvTheme.colors
    val scope = rememberCoroutineScope()
    val count = tracks.size
    var rowHeight by remember { mutableFloatStateOf(0f) }
    var dragFrom by remember { mutableIntStateOf(-1) }
    var dragDy by remember { mutableFloatStateOf(0f) }
    // Sisa animasi meluncur ke slot baru setelah lepas (baris yang baru dilepas).
    val settle = remember { Animatable(0f) }
    var settleIndex by remember { mutableIntStateOf(-1) }
    var pointerRootY by remember { mutableFloatStateOf(0f) }
    var handleRootTop by remember { mutableFloatStateOf(0f) }
    var startRootY by remember { mutableFloatStateOf(0f) }
    var pointerDy by remember { mutableFloatStateOf(0f) } // gerak jari saja (tanpa gulir), untuk posisi jari di layar
    val currentCount by rememberUpdatedState(count)
    val currentMove by rememberUpdatedState(onMove)
    val reduce = MvTheme.motion.reduce
    val density = LocalDensity.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current

    // Gulir otomatis selama menyeret; jarak yang tergulir ditambahkan ke dy supaya baris tetap di bawah jari.
    LaunchedEffect(dragFrom) {
        if (dragFrom < 0) return@LaunchedEffect
        // Sinkron frame (bukan delay(16)): di 120 Hz tetap satu langkah per frame, kecepatan gulir tetap
        // sama dengan 60 fps (autoScrollStep = dp per 16,67 ms, diskalakan oleh selang frame sebenarnya).
        var lastFrame = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val frameScale = ((now - lastFrame) / 16_666_667f).coerceIn(0f, 3f)
            lastFrame = now
            val (top, bottom) = viewport()
            if (bottom <= top) continue
            pointerRootY = startRootY + pointerDy
            val step = autoScrollStep((pointerRootY - top) / density.density, (bottom - pointerRootY) / density.density)
            if (step != 0) {
                val consumed = scrollBy(step * density.density * frameScale)
                dragDy += consumed
            }
        }
    }

    // dragDy mentah mengikuti jari; yang dipakai menggambar/menentukan slot dibatasi di dalam daftar.
    fun clampDrag(dy: Float): Float =
        if (dragFrom < 0 || rowHeight <= 0f) dy else dy.coerceIn(-dragFrom * rowHeight, (count - 1 - dragFrom) * rowHeight)

    // Jendela baris: hanya baris yang terlihat (+ penyangga) yang disusun. Daftar 300 lagu tidak lagi menyusun 300 baris
    // (gambar sampul, tombol, pendeteksi seret) sekaligus saat panel dibuka. Baris lain diganti Spacer setinggi barisnya,
    // jadi panjang gulir dan hitungan seret (berbasis rowHeight seragam) tidak berubah.
    // `window()` = bagian daftar yang terlihat, dalam koordinat lokal daftar (0 = tepi atas baris pertama).
    // Batas bawah ukuran jendela: tinggi layar + perkiraan tinggi baris. Ukuran hasil ukur (viewHeight/rowHeight) bisa terlambat, 0, atau
    // terlalu kecil (panel masih beranimasi / sheet kecil); dulu itu membuat jendela macet di FIRST_PAINT_ROWS sehingga baris ke-16 dst.
    // kosong (Spacer) walau antrean 79 lagu. Sekarang jendela TIDAK PERNAH lebih kecil dari layar, apa pun hasil ukurnya.
    val screenPx = with(density) { androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val estRowPx = with(density) { 64.dp.toPx() }
    // Kunci `window`: lambda dari pemanggil bisa berganti; derivedState lama yang menangkap lambda basi tidak boleh dipertahankan.
    val firstRow by remember(window, screenPx, estRowPx) {
        androidx.compose.runtime.derivedStateOf {
            val (wTop, _) = window()
            val rh = if (rowHeight > 0f) rowHeight else estRowPx
            kotlin.math.floor(wTop / rh).toInt() - WINDOW_BUFFER
        }
    }
    val lastRow by remember(window, screenPx, estRowPx) {
        androidx.compose.runtime.derivedStateOf {
            val (wTop, wBottom) = window()
            val rh = if (rowHeight > 0f) rowHeight else estRowPx
            kotlin.math.ceil(maxOf(wBottom, wTop + screenPx) / rh).toInt() + WINDOW_BUFFER
        }
    }
    val rowHeightDp = with(density) { rowHeight.toDp() }

    Column(Modifier.fillMaxWidth()) {
        var skipped = 0
        val to = if (dragFrom >= 0) reorderTarget(dragFrom, clampDrag(dragDy), rowHeight, count) else -1
        tracks.forEachIndexed { pos, track ->
            // Baris yang sedang diseret / baru dilepas harus tetap tersusun walau keluar jendela (gestur tidak boleh putus).
            val keep = pos in firstRow..lastRow || pos == dragFrom || pos == settleIndex
            if (!keep) {
                skipped++
                return@forEachIndexed
            }
            if (skipped > 0) {
                androidx.compose.runtime.key("gap$pos") { androidx.compose.foundation.layout.Spacer(Modifier.height(rowHeightDp * skipped)) }
                skipped = 0
            }
            androidx.compose.runtime.key(pos) {
            val dragging = pos == dragFrom
            val shiftTarget = if (dragFrom >= 0) rowShift(pos, dragFrom, to, rowHeight) else 0f
            val shift by androidx.compose.animation.core.animateFloatAsState(
                shiftTarget,
                if (reduce) tween(0) else tween(QUEUE_SHIFT_MS),
                label = "queueShift",
            )
            val settling = pos == settleIndex && !dragging
            Row(
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { if (pos == 0 || rowHeight == 0f) rowHeight = it.height.toFloat() }
                    // Baris yang diseret / baru dilepas selalu di depan baris lain (tidak tertimpa baris yang digeser).
                    .zIndex(if (dragging || settling) 10f else 0f)
                    .graphicsLayer {
                        translationY =
                            when {
                                dragging -> clampDrag(dragDy)
                                settling -> settle.value
                                else -> shift
                            }
                        val s = if (dragging) QUEUE_PICKUP_SCALE else 1f
                        scaleX = s
                        scaleY = s
                        shadowElevation = if (dragging) 12f else 0f
                    }
                    // Diam = transparan (kaca sheet terlihat); saat diseret perlu latar pekat supaya tidak menimpa teks baris lain.
                    .background(if (dragging) c.raised else androidx.compose.ui.graphics.Color.Transparent)
                    // Seret langsung dari pegangan (tanpa tahan dulu). onLongClick kosong sengaja: tahan di baris/pegangan tidak boleh memutar lagu atau membuka menu apa pun
                    // (tanpa ini, tahan lalu lepas dihitung sebagai ketukan). Seret ditangani pegangan 6 titik.
                    .combinedClickable(onClick = { onPlay(pos) }, onLongClick = {})
                    .padding(start = 8.dp, end = 0.dp, top = 8.dp, bottom = 8.dp) // legacy px-2 py-2
                    .semantics {
                        customActions =
                            buildList {
                                nudgeTarget(pos, -1, count)?.let { add(CustomAccessibilityAction("↑") { onMove(pos, it); true }) }
                                nudgeTarget(pos, 1, count)?.let { add(CustomAccessibilityAction("↓") { onMove(pos, it); true }) }
                            }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BasicText(
                    numbers[pos].toString(),
                    style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                    modifier = Modifier.width(24.dp), // legacy w-6
                    maxLines = 1,
                )
                MvCoverArt(size = 44.dp, shape = MvTheme.shapes.thumb, image = cover(track))
                Column(Modifier.weight(1f)) {
                    BasicText(track.title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(track.artistText, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                track.durationSeconds?.let {
                    BasicText(formatDuration(it.toDouble()), style = MvTheme.type.tabular.copy(fontSize = 12.sp, lineHeight = 16.sp, color = c.inkMuted), maxLines = 1) // legacy text-xs tabular-nums
                }
                MvIconButton(MvIcons.Play, stringResource(R.string.queue_menu_play), { onPlay(pos) }, tint = c.inkMuted, boxSize = 28.dp, iconSize = MvTheme.dims.iconSmall) // legacy ikon 16, dekoratif di dalam baris
                if (canReorder(count)) {
                    Box(
                        Modifier
                            .size(width = 36.dp, height = MvTheme.dims.touch) // legacy h-11 w-9
                            .onGloballyPositioned { handleRootTop = it.positionInRoot().y }
                            .pointerInput(pos, count) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        startRootY = handleRootTop + offset.y
                                        scope.launch { settle.snapTo(0f) }
                                        settleIndex = -1
                                        dragFrom = pos
                                        dragDy = 0f
                                        pointerDy = 0f
                                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragDy += amount.y
                                        pointerDy += amount.y
                                    },
                                    onDragEnd = {
                                        val r = reorderRelease(dragFrom, clampDrag(dragDy), rowHeight, currentCount, commit = true)
                                        val idx = r.settleIndex
                                        dragFrom = -1
                                        settleIndex = idx
                                        r.move?.let { (f, t) -> currentMove(f, t) }
                                        scope.launch {
                                            settle.snapTo(r.settleOffset)
                                            settle.animateTo(0f, if (reduce) tween(0) else tween(QUEUE_SETTLE_MS))
                                            settleIndex = -1
                                        }
                                    },
                                    onDragCancel = {
                                        val r = reorderRelease(dragFrom, clampDrag(dragDy), rowHeight, currentCount, commit = false)
                                        dragFrom = -1
                                        settleIndex = r.settleIndex
                                        scope.launch {
                                            settle.snapTo(r.settleOffset)
                                            settle.animateTo(0f, if (reduce) tween(0) else tween(QUEUE_SETTLE_MS))
                                            settleIndex = -1
                                        }
                                    },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        MvIcon(
                            PlayerIcons.GripVertical,
                            stringResource(R.string.queue_drag_handle),
                            tint = c.inkMuted,
                            size = MvTheme.dims.icon, // legacy h-5 w-5
                        )
                    }
                }
            }
            } // key(pos)
        }
        if (skipped > 0) androidx.compose.foundation.layout.Spacer(Modifier.height(rowHeightDp * skipped))
    }
}

private const val WINDOW_BUFFER = 5
private const val FIRST_PAINT_ROWS = 14

private fun statusRes(t: StatusText): Int =
    when (t) {
        StatusText.Searching -> R.string.status_resolving
        StatusText.Loading -> R.string.status_loading
        StatusText.Buffering -> R.string.status_buffering
        StatusText.Playing -> R.string.status_playing
        StatusText.Paused -> R.string.status_paused
        StatusText.Ended -> R.string.status_ended
        StatusText.Error -> R.string.status_error
    }

private fun mainLabelRes(l: MainButtonLabel): Int =
    when (l) {
        MainButtonLabel.Pause -> R.string.main_pause
        MainButtonLabel.Resume -> R.string.main_resume
        MainButtonLabel.Searching -> R.string.main_searching
        MainButtonLabel.LoadingPausable -> R.string.main_loading
        MainButtonLabel.BufferingPausable -> R.string.main_buffering
        MainButtonLabel.Replay -> R.string.main_replay
        MainButtonLabel.Retry -> R.string.main_retry
        MainButtonLabel.Play -> R.string.main_play
    }
