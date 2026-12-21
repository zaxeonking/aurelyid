package com.musicverse.app.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.shell.ShellPlayerActions
import com.musicverse.app.ui.together.rememberGuestLocked
import com.musicverse.app.shell.ShellPlayerUi
import com.musicverse.shared.navigation.MiniPlayerPresentation
import com.musicverse.shared.playerui.BUBBLE_DRAG_SCALE
import com.musicverse.shared.playerui.BUBBLE_FLICK_UP_PX
import com.musicverse.shared.playerui.BUBBLE_HOLD_MS
import com.musicverse.shared.playerui.BUBBLE_SIZE
import com.musicverse.shared.playerui.BubbleGesture
import com.musicverse.shared.playerui.BubbleOutcome
import com.musicverse.shared.playerui.MINI_CLOSE_MS
import com.musicverse.shared.playerui.SHEET_HANDOFF_AT
import com.musicverse.shared.playerui.MINI_ROLL_SETTLE_MS
import com.musicverse.shared.playerui.miniRollRemainingMs
import androidx.compose.animation.core.CubicBezierEasing
import com.musicverse.shared.playerui.MiniCardGesture
import com.musicverse.shared.playerui.MiniFrame
import com.musicverse.shared.playerui.MiniRelease
import com.musicverse.shared.playerui.MINI_FLY_TOTAL_MS
import com.musicverse.shared.playerui.MiniRollClip
import com.musicverse.shared.playerui.miniCardGrow
import com.musicverse.shared.playerui.miniFlyCoverAlpha
import com.musicverse.shared.playerui.miniFlyDisc
import com.musicverse.shared.playerui.miniFlySlot
import com.musicverse.shared.playerui.miniRollSlot
import com.musicverse.shared.playerui.miniRollCardAlpha
import com.musicverse.shared.playerui.miniRollClip
import com.musicverse.shared.playerui.miniRollCoverAlpha
import com.musicverse.shared.playerui.miniRollDisc
import com.musicverse.shared.playerui.MiniSide
import com.musicverse.shared.playerui.bubbleBaseX
import com.musicverse.shared.playerui.sheetTravel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * Pembungkus mini player: kartu atau gelembung, plus semua gestur PAR-MINI-01..04. Keputusan gestur ada di
 * `shared/playerui/MiniGesture.kt` (dites di JVM); berkas ini hanya menerjemahkan sentuhan ke [MiniCardGesture] /
 * [BubbleGesture] dan hasilnya ke transform + aksi. Posisi/waktu diberikan ke logika dalam **dp** (padanan px CSS
 * legacy) dan milidetik.
 *
 * Kartu -> disc (geser samping) memakai morph yang sama dengan legacy `applyRoll`: kartu dipotong (clip-path) mengerut
 * ke pojok disc sambil memudar, disc pratinjau ([MvMiniRollDisc]) lahir dari sampul kecil lalu meroda ke pojok
 * (rumus di `shared/playerui/MiniRollMorph.kt`, dites). Yang masih disederhanakan (23-player-lyrics.md §4, D23-6):
 * sampul 44 dp melaporkan kotaknya ke [PlayerSheetState.miniCover]
 * untuk animasi terbang ke pemutar penuh (disc bola tidak terbang); kartu yang
 * ditutup tidak masuk ke BELAKANG bilah navigasi (urutan z milik shell).
 */
/** Kurva gulungan kartu -> disc: lepas cepat lalu mengendap panjang (sama dengan kartu tumbuh dari disc). */
private val MiniRollEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

@Composable
fun MvMiniDock(
    presentation: MiniPlayerPresentation,
    player: ShellPlayerUi,
    actions: ShellPlayerActions,
    side: MiniSide,
    sheet: PlayerSheetState,
    onOpenPlayer: () -> Unit,
    onExpand: () -> Unit,
    onCollapse: (MiniSide) -> Unit,
    onSideChange: (MiniSide) -> Unit,
    modifier: Modifier = Modifier,
    cardMaxWidth: Dp = 448.dp,
    /** Disc sementara karena halaman sedang digulir: ketuk/lempar ke atas membuka pemutar penuh, bukan memperluas kartu. */
    transientDisc: Boolean = false,
    /**
     * Pengaturan: disc dikunci (tidak jadi kartu/penuh, tidak bisa diseret pindah sisi) dan gestur berganti: ketuk 1x = putar/jeda,
     * ketuk 2x cepat = lagu berikutnya, ketuk 2x berjeda = lagu sebelumnya, tahan lama = hapus lagu (hentikan & kosongkan).
     */
    lockedDisc: Boolean = false,
    lyricLine: () -> MiniLyric? = { null },
    cover: (@Composable BoxScope.() -> Unit)? = null,
) {
    if (presentation == MiniPlayerPresentation.Hidden) return
    val density = LocalDensity.current
    val dpPx = density.density
    val reduce = MvTheme.motion.reduce
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val focus = LocalFocusManager.current
    val screenHeightPx = LocalConfiguration.current.screenHeightDp * dpPx

    val motion = remember { MiniMotion() }
    // Hanya berubah di awal/akhir gulungan: composable disc pratinjau tidak direkomposisi tiap frame (gerak dibaca di fase gambar).
    val rolling by remember { derivedStateOf { motion.roll > 0f && motion.rollDir != 0 } }
    // Satu instance tetap: CompositionLocal statis akan menyusun ulang seluruh kartu bila nilainya berganti identitas.
    val frozenProvider = remember { { motion.roll > 0f || motion.flying } }
    val gate = remember { MiniGestureGate() }
    var dockBounds by remember { mutableStateOf(Rect.Zero) }
    var cardHeightPx by remember { mutableFloatStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var motionJob by remember { mutableStateOf<Job?>(null) }
    val widthDp = dockBounds.width / dpPx
    val presentationNow by rememberUpdatedState(presentation)
    // Presentasi yang DIGAMBAR: mengikuti [presentation] satu langkah di belakang supaya perpindahan disc -> kartu yang bukan
    // dari ketukan (papan ketik menutup, halaman kembali ke atas) sempat menyiapkan animasi terbang sebelum kartu tampil.
    var displayed by remember { mutableStateOf(presentation) }
    // Kotak kartu di jendela: dipakai disc pratinjau untuk tahu di mana sampul kecil berada relatif ke kartu.
    val cardWindow = remember { arrayOf(Rect.Zero) }
    // Sudut piringan disc saat dilepas (ditulis gelembung), titik awal putaran disc yang terbang ke kartu.
    val bubbleAngle = remember { FloatArray(1) }
    // Pergeseran disc (px, x lalu y) dari posisi dasar saat dilepas untuk membuka kartu: animasi terbang berangkat dari
    // sini (disc yang diangkat), bukan dari posisi dasar. Dibersihkan setelah dipakai.
    val bubbleRelease = remember { FloatArray(2) }
    val slotTint = MvTheme.colors.veil(0.10f)

    fun measureTravel(): Float = sheetTravel(screenHeightPx, dockBounds.bottom.takeIf { it > 0f }, cardHeightPx.takeIf { it > 0f })

    fun runMotion(block: suspend () -> Unit) {
        motionJob?.cancel()
        motionJob = scope.launch { block() }
    }

    fun springBack() {
        val fromY = motion.translateY
        val fromS = motion.scale
        val fromA = motion.alpha
        val fromR = motion.roll
        runMotion {
            animate(0f, 1f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f)) { t, _ ->
                motion.translateY = fromY * (1f - t)
                motion.scale = fromS + (1f - fromS) * t
                motion.alpha = fromA + (1f - fromA) * t
                motion.roll = fromR * (1f - t)
            }
            motion.reset()
        }
    }

    fun closeMusic() {
        busy = true
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val fromY = motion.translateY
        val fromS = motion.scale
        val fromA = motion.alpha
        val toY = cardHeightPx + 72f * dpPx
        runMotion {
            try {
                animate(
                    0f,
                    1f,
                    animationSpec = tween(if (reduce) 0 else MINI_CLOSE_MS.toInt(), easing = FastOutSlowInEasing),
                ) { t, _ ->
                    motion.translateY = fromY + (toY - fromY) * t
                    motion.scale = fromS + (0.88f - fromS) * t
                    motion.alpha = fromA * (1f - t)
                }
                actions.onStop()
                motion.reset()
            } finally {
                busy = false
            }
        }
    }

    fun commitRoll(dir: Int) {
        busy = true
        val target = if (dir > 0) MiniSide.Right else MiniSide.Left
        val from = motion.roll
        runMotion {
            try {
                animate(from, 1f, animationSpec = tween(if (reduce) 0 else miniRollRemainingMs(from).toInt(), easing = MiniRollEasing)) { v, _ ->
                    motion.roll = v
                }
                // Serah-terima ke disc asli: disc pratinjau berhenti tepat di pojok (sudut 0), jadi kartu->disc tidak boleh
                // crossfade lagi. Gerak dibiarkan di e = 1 sampai disc asli benar-benar tampil, baru direset.
                motion.handoff = true
                onCollapse(target)
                withTimeoutOrNull(800L) { snapshotFlow { displayed }.first { it == MiniPlayerPresentation.Bubble } }
                withFrameNanos { }
                motion.reset()
            } finally {
                // Dibatalkan di tengah jalan (gestur lain / presentasi berubah): jangan biarkan busy menggantung
                // (kartu tak bisa disentuh) atau gulungan setengah jadi.
                motion.handoff = false
                busy = false
            }
        }
    }

    /** Siapkan keadaan terbang dari disc yang sedang tampil: sisi, sudut piringan, dan matikan crossfade presentasi. */
    fun prepareFlight() {
        motion.flySide = side
        motion.flyAngle = bubbleAngle[0]
        motion.flyDx = bubbleRelease[0] / dpPx
        motion.flyDy = bubbleRelease[1] / dpPx
        bubbleRelease[0] = 0f
        bubbleRelease[1] = 0f
        motion.flyMs = 0f
        motion.flying = true
        motion.handoff = true
        motion.flightId++
    }

    /**
     * Disc -> kartu (legacy `card-from-*` + `runDiscFly`): kartu tumbuh dari lingkaran disc (clip-path, 460 ms) sementara
     * salinan disc meroda ke sampul di kartu, berubah bentuk, mengecil, lalu memudar (600 + 200 ms). Presentasi
     * langsung berganti (tanpa crossfade); disc terbang menyambung dari posisi/sudut disc asli. Animasinya dijalankan
     * `LaunchedEffect(presentation)` di bawah, sama untuk ketukan, papan ketik menutup, dan halaman kembali ke atas.
     */
    fun expandFromDisc() {
        focus.clearFocus()
        // Ketukan saat sudah kartu / penerbangan sedang jalan: jangan mengulang dari 0 (flyMs direset = sampul tampak
        // nyangkut dan keadaan terbang menggantung karena presentasi tidak berubah lagi).
        if (reduce || motion.flying || displayed != MiniPlayerPresentation.Bubble) {
            onExpand()
            return
        }
        prepareFlight()
        onExpand()
        // Bila ternyata presentasi tidak berubah, jangan biarkan keadaan terbang menggantung.
        scope.launch {
            val moved = withTimeoutOrNull(800L) { snapshotFlow { presentationNow }.first { it != MiniPlayerPresentation.Bubble } }
            if (moved == null) {
                motion.flying = false
                motion.handoff = false
            }
        }
    }

    // Penjaga 1: keadaan terbang yang menggantung (efek presentasi dibatalkan sebelum sempat jalan, atau animasi macet)
    // dibersihkan setelah durasi penerbangan + 1,2 dtk, sehingga sampul tidak nyangkut miring di atas kartu.
    LaunchedEffect(motion.flightId) {
        if (motion.flightId > 0) {
            delay(MINI_FLY_TOTAL_MS.toLong() + 1200L)
            if (motion.flying) {
                motion.flying = false
                motion.handoff = false
            }
        }
    }
    // Penjaga 2: presentasi yang digambar ([displayed]) harus menyusul [presentation]. Bila efek di bawah dibatalkan
    // sebelum sempat menyetelnya, UI tertahan di disc padahal sudah diminta kartu (disc tak bisa jadi mini player).
    LaunchedEffect(presentation, displayed) {
        if (displayed != presentation) {
            delay(1500L)
            if (displayed != presentation && !busy) {
                motion.flying = false
                motion.handoff = false
                motion.reset()
                displayed = presentation
            }
        }
    }

    LaunchedEffect(presentation) {
        // Kartu -> disc yang BUKAN dari geseran jari (gulir halaman, papan ketik): jalankan gulungan yang sama dengan
        // geser samping (kartu mengerut ke pojok disc, disc pratinjau meroda), baru serah-terima ke disc asli. Tanpa
        // ini presentasi hanya crossfade 220 ms sehingga tampak berkedip.
        val toBubble =
            presentation == MiniPlayerPresentation.Bubble &&
                displayed != MiniPlayerPresentation.Bubble &&
                displayed != MiniPlayerPresentation.Hidden
        if (toBubble && !reduce && !busy && !motion.handoff && motion.rollDir == 0) {
            busy = true
            try {
                motion.rollDir = if (side == MiniSide.Right) 1 else -1
                animate(0f, 1f, animationSpec = tween(MINI_ROLL_SETTLE_MS.toInt(), easing = MiniRollEasing)) { v, _ ->
                    motion.roll = v
                }
                motion.handoff = true
                displayed = presentation
                withFrameNanos { }
                withFrameNanos { }
                motion.reset()
            } finally {
                motion.handoff = false
                busy = false
            }
            return@LaunchedEffect
        }
        // Gulungan otomatis terputus (halaman kembali ke atas / papan ketik menutup sebelum selesai): kembalikan kartu mulus.
        if (presentation != MiniPlayerPresentation.Bubble && displayed != MiniPlayerPresentation.Bubble && !busy && motion.roll > 0f) {
            val from = motion.roll
            animate(0f, 1f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f)) { t, _ -> motion.roll = from * (1f - t) }
            motion.reset()
        }
        val toCard = displayed == MiniPlayerPresentation.Bubble && presentation != MiniPlayerPresentation.Bubble
        if (!toCard || reduce) {
            displayed = presentation
            return@LaunchedEffect
        }
        if (!motion.flying) prepareFlight()
        displayed = presentation
        try {
            // Dua bingkai: kartu sudah terpasang (tanpa crossfade) sebelum crossfade dinyalakan kembali.
            withFrameNanos { }
            withFrameNanos { }
            motion.handoff = false
            animate(0f, MINI_FLY_TOTAL_MS, animationSpec = tween(MINI_FLY_TOTAL_MS.toInt(), easing = LinearEasing)) { v, _ ->
                motion.flyMs = v
            }
        } finally {
            motion.handoff = false
            motion.flying = false
        }
    }

    fun release(r: MiniRelease) {
        when (r) {
            MiniRelease.Tap -> Unit
            is MiniRelease.CommitRoll -> commitRoll(r.dir)
            MiniRelease.CancelRoll, MiniRelease.SpringBack -> springBack()
            MiniRelease.CloseMusic -> closeMusic()
            is MiniRelease.OpenSheet -> {
                onOpenPlayer()
                scope.launch {
                    sheet.settle(1f, r.velocity, reduce)
                    sheet.held = false
                }
            }
            is MiniRelease.CancelSheet -> {
                scope.launch {
                    sheet.settle(0f, r.velocity, reduce)
                    sheet.held = false
                    sheet.jumpTo(0f)
                }
                r.then?.let { release(it) }
            }
        }
    }

    fun frame(f: MiniFrame) {
        when (f) {
            MiniFrame.Idle -> Unit
            is MiniFrame.Roll -> {
                motionJob?.cancel()
                motion.rollDir = f.dir
                motion.roll = f.progress
                if (f.haptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            is MiniFrame.Sheet -> {
                if (f.first) {
                    motionJob?.cancel()
                    motion.reset()
                    sheet.travelPx = measureTravel()
                    sheet.held = true
                }
                sheet.dragTo(f.progress)
                if (f.haptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            is MiniFrame.Close -> {
                motionJob?.cancel()
                if (f.sheetReset) sheet.dragTo(f.sheetProgress)
                motion.translateY = f.drag.translateY * dpPx
                motion.scale = f.drag.scale
                motion.alpha = f.drag.alpha
                if (f.haptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .onGloballyPositioned { dockBounds = it.boundsInWindow() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        // Bukan `Crossfade`: kotak Crossfade menaruh anak di kiri-ATAS. Saat disc -> kartu, disc lama masih hidup satu
        // frame (meski durasi 0) di dalam kotak setinggi kartu, sehingga disc tampak melompat/berkedip ke atas sebelum
        // morph. AnimatedContent dengan `contentAlignment = BottomCenter` menjaga disc lama tetap di dasar dock.
        val fadeMs = if (motion.handoff) 0 else MvTheme.motion.ms(220)
        AnimatedContent(
            targetState = displayed,
            contentAlignment = Alignment.BottomCenter,
            transitionSpec = {
                ContentTransform(
                    targetContentEnter = fadeIn(tween(fadeMs)),
                    initialContentExit = fadeOut(tween(fadeMs)),
                    sizeTransform = null,
                )
            },
            label = "miniPresentation",
        ) { shown ->
        Box(contentAlignment = Alignment.BottomCenter) {
        when (shown) {
            MiniPlayerPresentation.Bubble ->
                MiniBubbleLayer(
                    player = player,
                    side = side,
                    widthDp = widthDp,
                    dpPx = dpPx,
                    cover = cover,
                    onToggle = actions.onPlayPause,
                    locked = lockedDisc,
                    onNext = actions.onNext,
                    onPrevious = actions.onPrevious,
                    onDelete = actions.onStop,
                    onExpand = {
                        // Papan ketik terbuka: tutup dulu, kartu membesar sesudahnya (PAR-MINI-04).
                        if (transientDisc) {
                            onOpenPlayer()
                        } else {
                            expandFromDisc()
                        }
                    },
                    onSideChange = onSideChange,
                    haptic = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                    holdHaptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                    angleSink = bubbleAngle,
                    releaseSink = bubbleRelease,
                )
            else -> {
                Box(
                    Modifier
                        .widthIn(max = cardMaxWidth)
                        .fillMaxWidth()
                        .onGloballyPositioned {
                            cardHeightPx = it.size.height.toFloat()
                            cardWindow[0] = it.boundsInWindow()
                            sheet.miniCard = cardWindow[0]
                        }
                        .miniCardPointer(
                            dpPx = dpPx,
                            gate = gate,
                            isBusy = { busy || sheet.closing || sheet.isAnimating },
                            newGesture = {
                                MiniCardGesture(
                                    dockWidth = widthDp,
                                    travel = measureTravel() / dpPx,
                                    sheetBase = if (sheet.held) sheet.progress else 0f,
                                )
                            },
                            onFrame = ::frame,
                            onRelease = ::release,
                        )
                        .graphicsLayer {
                            translationY = motion.translateY
                            scaleX = motion.scale
                            scaleY = motion.scale
                            val e = motion.roll
                            if (e > 0f && motion.rollDir != 0) {
                                // Kartu dipotong (legacy clip-path) mengerut ke pojok disc, isinya memudar; tidak bergeser/mengecil.
                                shape = MiniRollShape(miniRollClip(e, motion.rollDir, widthDp, cardHeightPx / dpPx))
                                clip = true
                                alpha = motion.alpha * miniRollCardAlpha(e)
                            } else if (motion.flying) {
                                // Disc -> kartu: kartu tumbuh dari lingkaran di pojok disc (legacy `card-from-*`).
                                val grow = miniCardGrow(motion.flyMs, if (motion.flySide == MiniSide.Right) 1 else -1, widthDp, cardHeightPx / dpPx, motion.flyDx, motion.flyDy)
                                shape = MiniRollShape(grow.clip)
                                clip = true
                                alpha = motion.alpha * grow.alpha
                            } else {
                                alpha = motion.alpha
                            }
                            // Serah-terima ke lapisan morph pemutar penuh: kartu asli disembunyikan (sentuhannya tetap
                            // hidup, seretan jalan terus) supaya kotak dan isinya tidak tampak ganda dengan salinan morph.
                            if (sheet.progress > SHEET_HANDOFF_AT) alpha = 0f
                        },
                ) {
                    val ghostPlayer by rememberUpdatedState(player)
                    val ghostLyric by rememberUpdatedState(lyricLine)
                    val ghostListeners by rememberUpdatedState(com.musicverse.app.ui.together.rememberTogetherListeners())
                    DisposableEffect(sheet) {
                        sheet.miniGhost = {
                            MvMiniPlayer(
                                title = ghostPlayer.title,
                                artist = ghostPlayer.artist,
                                isPlaying = ghostPlayer.isPlaying,
                                isLoading = ghostPlayer.isLoading,
                                onOpen = {},
                                onPlayPause = {},
                                onNext = {},
                                controlsLocked = rememberGuestLocked(),
                                lyricLine = ghostLyric(),
                                // Sampulnya sudah terbang sendiri; di sini hanya menempati ruang.
                                coverModifier = Modifier.graphicsLayer { alpha = 0f },
                                bare = true,
                                audioFormatBadge = ghostPlayer.audioFormatBadge,
                                togetherListeners = ghostListeners,
                            )
                        }
                        onDispose {
                            sheet.miniGhost = null
                            sheet.miniCover = null
                            sheet.miniCard = null
                            sheet.miniFill = null
                        }
                    }
                    CompositionLocalProvider(LocalMiniMotionFrozen provides frozenProvider) {
                    MvMiniPlayer(
                        title = player.title,
                        artist = player.artist,
                        isPlaying = player.isPlaying,
                        isLoading = player.isLoading,
                        audioFormatBadge = player.audioFormatBadge,
                        onOpen = onOpenPlayer,
                        onPlayPause = actions.onPlayPause,
                        onNext = actions.onNext,
                        onPrevious = actions.onPrevious,
                        controlsLocked = rememberGuestLocked(),
                        togetherListeners = com.musicverse.app.ui.together.rememberTogetherListeners(),
                        lyricLine = lyricLine(),
                        cover = cover,
                        coverUrl = player.coverUrl,
                        onFill = { sheet.miniFill = it },
                        coverModifier =
                            Modifier
                                .onGloballyPositioned { sheet.miniCover = it.boundsInWindow() }
                                // Kotak kosong tempat sampul (legacy `data-mini-slot`): tampil selama sampul sedang dibawa disc.
                                .drawBehind {
                                    val slot = if (motion.flying) miniFlySlot(motion.flyMs) else miniRollSlot(motion.roll)
                                    if (slot.alpha > 0.001f) {
                                        scale(slot.scale, slot.scale, pivot = center) {
                                            val tint = slotTint.copy(alpha = slotTint.alpha * slot.alpha)
                                            val radius = 12.dp.toPx()
                                            drawRoundRect(tint, cornerRadius = CornerRadius(radius))
                                            val line = 1.dp.toPx()
                                            drawRoundRect(
                                                tint,
                                                topLeft = Offset(line / 2f, line / 2f),
                                                size = Size(size.width - line, size.height - line),
                                                cornerRadius = CornerRadius(radius - line / 2f),
                                                style = Stroke(line),
                                            )
                                        }
                                    }
                                }
                                // Sampul sumber tidak boleh tampak ganda dengan sampul yang terbang (legacy `visibility: hidden` saat p > 0,002).
                                .graphicsLayer {
                                    alpha =
                                        if (sheet.progress > 0.002f) {
                                            0f
                                        } else {
                                            if (motion.flying) 0f else miniRollCoverAlpha(motion.roll)
                                        }
                                },
                    )
                    }
                }
                // Disc pratinjau saat kartu menggulir jadi disc (di ATAS kartu, legacy z-10): lahir dari sampul kecil,
                // membesar jadi lingkaran lalu meroda ke pojok. Dibaca di fase gambar.
                // Hanya dipasang selama gulungan (bukan permanen): salinan sampul kedua (bisa berupa video sampul bergerak)
                // tidak boleh hidup terus di belakang kartu.
                if (rolling) {
                    val coverNow = sheet.miniCover
                    val coverDp = (coverNow?.width ?: (44f * dpPx)) / dpPx
                    MvMiniRollDisc(
                        disc = {
                            val cover = sheet.miniCover
                            val card = cardWindow[0]
                            val coverDpNow = (cover?.width ?: (44f * dpPx)) / dpPx
                            miniRollDisc(
                                e = motion.roll,
                                dir = motion.rollDir,
                                w = widthDp,
                                h = cardHeightPx / dpPx,
                                cx = if (cover != null) (cover.center.x - dockBounds.left) / dpPx else 38f,
                                cy = if (cover != null) (cover.center.y - card.top) / dpPx else cardHeightPx / dpPx / 2f,
                                cw = coverDpNow,
                            )
                        },
                        songProgress = progressOf(player),
                        startRadiusDp = if (coverDp > 0f) 12f / (coverDp / BUBBLE_SIZE) else 12f,
                        modifier = Modifier.align(Alignment.BottomStart),
                        paused = player.isPaused,
                        loading = player.isLoading,
                        error = player.isError,
                        cover = cover,
                    )
                }
                // Disc terbang ke sampul di kartu: berangkat dari posisi + sudut disc asli, mendarat tegak di sampul.
                if (motion.flying) {
                    val coverDp = (sheet.miniCover?.width ?: (44f * dpPx)) / dpPx
                    MvMiniRollDisc(
                        disc = {
                            val cover = sheet.miniCover
                            // Frame pertama: kartu baru dipasang dan kotaknya belum terukur (Rect.Zero) sehingga titik awal
                            // dihitung dari 0 dan disc melompat/berkedip. Pakai kotak dock (kartu menempel di dasar dock,
                            // sama dengan posisi disc asli) sampai kotak kartu sungguhan tersedia.
                            val card = cardWindow[0].takeIf { it.width > 0f && it.height > 0f } ?: dockBounds
                            val x0 = (dockBounds.left - card.left) / dpPx + bubbleBaseX(motion.flySide, widthDp) + motion.flyDx
                            val y0 = (dockBounds.bottom - card.bottom) / dpPx + motion.flyDy
                            // Pusat disc = pusat sampul; dibaca tiap frame jadi ikut bila dock bergeser (legacy `place()`).
                            val x1 = if (cover != null) (cover.center.x - card.left) / dpPx - BUBBLE_SIZE / 2f else x0
                            val y1 = if (cover != null) (cover.center.y - card.bottom) / dpPx + BUBBLE_SIZE / 2f else y0
                            miniFlyDisc(motion.flyMs, x0, y0, x1, y1, motion.flyAngle, coverDp)
                        },
                        songProgress = progressOf(player),
                        startRadiusDp = if (coverDp > 0f) 12f / (coverDp / BUBBLE_SIZE) else 12f,
                        modifier = Modifier.align(Alignment.BottomStart),
                        paused = player.isPaused,
                        loading = player.isLoading,
                        error = player.isError,
                        cover = cover,
                    )
                }
            }
        }
        }
        }
    }
}

private fun progressOf(player: ShellPlayerUi): Float =
    if (player.durationMs > 0L) (player.positionMs.toFloat() / player.durationMs).coerceIn(0f, 1f) else 0f

/** Keadaan gerak kartu mini (px untuk translasi; skala/alfa 0..1; [roll] 0..1 arah [rollDir] -1/1). */
@Stable
internal class MiniMotion {
    var translateY by mutableFloatStateOf(0f)
    var scale by mutableFloatStateOf(1f)
    var alpha by mutableFloatStateOf(1f)
    var roll by mutableFloatStateOf(0f)
    var rollDir by mutableIntStateOf(0)

    /** Kartu -> disc selesai: crossfade presentasi dimatikan supaya disc asli menggantikan pratinjau tanpa kedip. */
    var handoff by mutableStateOf(false)

    /** Disc -> kartu sedang berjalan: [flyMs] 0..[MINI_FLY_TOTAL_MS], disc asal di [flySide], sudut piringan awal [flyAngle]. */
    var flying by mutableStateOf(false)

    /** Naik tiap penerbangan baru; kunci penjaga yang membersihkan keadaan terbang yang menggantung. */
    var flightId by mutableIntStateOf(0)
    var flyMs by mutableFloatStateOf(0f)
    var flySide by mutableStateOf(MiniSide.Right)
    var flyAngle: Float = 0f

    /** Pergeseran disc (dp) dari posisi dasar saat dilepas; awal terbang + awal tumbuh kartu. */
    var flyDx: Float = 0f
    var flyDy: Float = 0f

    fun reset() {
        translateY = 0f
        scale = 1f
        alpha = 1f
        roll = 0f
        rollDir = 0
    }
}

/** Area yang tidak boleh membajak gestur kartu (seek bar punya geseran horizontal sendiri, legacy `input[type=range]`). */
@Stable
internal class MiniGestureGate {
    var seek: Rect? = null

    fun excludes(windowPosition: Offset): Boolean = seek?.contains(windowPosition) == true
}

/**
 * Pembaca sentuhan kartu. Tidak membajak sentuhan yang sudah dikonsumsi anak (tombol, seek bar) dan membatalkan diri
 * bila anak mengonsumsinya di tengah jalan. Setelah seretan dimulai, perubahan dikonsumsi sehingga klik anak tidak
 * menyusul saat jari dilepas (padanan `swallowNextClick`).
 *
 * HARUS dipasang SEBELUM (di luar) `graphicsLayer` yang menggerakkan kartu: koordinat sentuh dibaca relatif ke node
 * ini, dan node yang ikut bergeser membuat selisih jari menyusut sendiri.
 */
@Composable
private fun Modifier.miniCardPointer(
    dpPx: Float,
    gate: MiniGestureGate,
    isBusy: () -> Boolean,
    newGesture: () -> MiniCardGesture,
    onFrame: (MiniFrame) -> Unit,
    onRelease: (MiniRelease) -> Unit,
): Modifier {
    val origin = remember { OriginHolder() }
    val busyNow by rememberUpdatedState(isBusy)
    val newNow by rememberUpdatedState(newGesture)
    val frameNow by rememberUpdatedState(onFrame)
    val releaseNow by rememberUpdatedState(onRelease)
    return this
        .onGloballyPositioned { origin.value = it.positionInWindow() }
        .pointerInput(dpPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (busyNow() || gate.excludes(origin.value + down.position)) return@awaitEachGesture
                val g = newNow()
                g.down(down.position.x / dpPx, down.position.y / dpPx, down.uptimeMillis)
                var last: PointerInputChange = down
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        last = change
                        if (change.isConsumed && !g.isActive) return@awaitEachGesture
                        if (change.changedToUpIgnoreConsumed()) {
                            val r = g.up(change.position.x / dpPx, change.position.y / dpPx, change.uptimeMillis, cancelled = false)
                            if (g.dragMode != null) change.consume()
                            releaseNow(r)
                            break
                        }
                        val f = g.move(change.position.x / dpPx, change.position.y / dpPx, change.uptimeMillis)
                        if (g.isActive) change.consume()
                        frameNow(f)
                    }
                } catch (e: CancellationException) {
                    if (g.isActive) {
                        releaseNow(g.up(last.position.x / dpPx, last.position.y / dpPx, last.uptimeMillis, cancelled = true))
                    }
                    throw e
                }
            }
        }
}

private class OriginHolder {
    var value: Offset = Offset.Zero
}

// ---- Gelembung ----

@Composable
private fun BoxScope.MiniBubbleLayer(
    player: ShellPlayerUi,
    side: MiniSide,
    widthDp: Float,
    dpPx: Float,
    cover: (@Composable BoxScope.() -> Unit)?,
    onToggle: () -> Unit,
    locked: Boolean,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onDelete: () -> Unit,
    onExpand: () -> Unit,
    onSideChange: (MiniSide) -> Unit,
    haptic: () -> Unit,
    holdHaptic: () -> Unit,
    angleSink: FloatArray,
    releaseSink: FloatArray,
) {
    val scope = rememberCoroutineScope()
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    // Umpan balik gestur terkunci: disc mengecil perlahan selama ditahan (hapus lagu), lalu mengecil + memudar saat dihapus.
    var holdP by remember { mutableFloatStateOf(0f) }
    var closeP by remember { mutableFloatStateOf(0f) }
    val reduceMotion = MvTheme.motion.reduce
    val targetBaseX = bubbleBaseX(side, widthDp) * dpPx
    // Posisi dasar x meluncur saat berganti karena kunci Pengaturan (kiri -> kanan); pindah sisi oleh seretan pengguna tetap
    // langsung (offset seretan sudah menjaga kontinuitas, lihat `outcome`).
    val baseAnim = remember { Animatable(targetBaseX) }
    val userSideChange = remember { BooleanArray(1) }
    val baseSlideSpec = tween<Float>(MvTheme.motion.ms(340), easing = MvTheme.motion.sheet)
    LaunchedEffect(targetBaseX) {
        if (userSideChange[0] || reduceMotion || dragging) {
            userSideChange[0] = false
            baseAnim.snapTo(targetBaseX)
        } else {
            baseAnim.animateTo(targetBaseX, baseSlideSpec)
        }
    }
    val baseXpx = targetBaseX
    // Pembaca sentuhan terkunci hidup lintas rekomposisi: pegang callback terbaru lewat sini.
    val onToggleNow by rememberUpdatedState(onToggle)
    val onNextNow by rememberUpdatedState(onNext)
    val onPreviousNow by rememberUpdatedState(onPrevious)
    val onDeleteNow by rememberUpdatedState(onDelete)

    fun settleTo(fromX: Float, fromY: Float) {
        settleJob?.cancel()
        settleJob =
            scope.launch {
                animate(0f, 1f, animationSpec = spring(dampingRatio = 0.6f, stiffness = 300f)) { t, _ ->
                    dragX = fromX * (1f - t)
                    dragY = fromY * (1f - t)
                }
                dragX = 0f
                dragY = 0f
            }
    }

    // Catat posisi disc yang tampak (bisa sedang diangkat) sebelum membuka, supaya animasi menyambung dari situ.
    fun expandHere() {
        releaseSink[0] = dragX
        releaseSink[1] = dragY
        onExpand()
    }

    fun outcome(o: BubbleOutcome, dxPx: Float, dyPx: Float) {
        when (o) {
            BubbleOutcome.HoldToggle -> Unit // sudah dijalankan saat timer habis
            BubbleOutcome.Expand -> {
                if (dyPx < -BUBBLE_FLICK_UP_PX * dpPx) haptic()
                expandHere()
            }
            is BubbleOutcome.ChangeSide -> {
                if (o.side != side) {
                    haptic()
                    // Kontinuitas: posisi dasar pindah, jadi offset seretan dikurangi selisih dasar lalu mengendap ke 0.
                    val newBase = bubbleBaseX(o.side, widthDp) * dpPx
                    userSideChange[0] = true
                    onSideChange(o.side)
                    settleTo(dxPx + (baseXpx - newBase), 0f)
                } else {
                    settleTo(dxPx, dyPx)
                }
            }
            BubbleOutcome.Settle -> settleTo(dxPx, dyPx)
        }
    }

    // Urutan modifier penting: posisi dasar (offset) lalu pembaca sentuhan, BARU graphicsLayer seretan. Pembaca sentuhan
    // tidak boleh berada di dalam node yang ikut bergeser selagi diseret (selisih jari akan menyusut sendiri).
    Box(Modifier.fillMaxWidth().height(BUBBLE_SIZE.dp)) {
        Box(
            Modifier
                .offset { IntOffset((if (userSideChange[0]) targetBaseX else baseAnim.value).roundToInt(), 0) }
                .size(BUBBLE_SIZE.dp)
                .then(
                    if (locked) {
                        Modifier.lockedDiscPointer(
                            dpPx = dpPx,
                            scope = scope,
                            onPlayPause = { haptic(); onToggleNow() },
                            onNext = { haptic(); onNextNow() },
                            onPrevious = { haptic(); onPreviousNow() },
                            onHoldProgress = { holdP = it },
                            onDelete = {
                                holdHaptic()
                                scope.launch {
                                    animate(0f, 1f, animationSpec = tween(if (reduceMotion) 0 else LOCKED_DELETE_ANIM_MS)) { v, _ -> closeP = v }
                                    onDeleteNow()
                                    // Bila disc ternyata masih ada (penghapusan gagal), kembalikan ukurannya.
                                    holdP = 0f
                                    closeP = 0f
                                }
                            },
                        )
                    } else {
                        Modifier.bubblePointer(
                            dpPx = dpPx,
                            side = side,
                            widthDp = widthDp,
                            onDrag = { dx, dy ->
                                settleJob?.cancel()
                                dragging = true
                                dragX = dx
                                dragY = dy
                            },
                            onHold = {
                                holdHaptic()
                                onToggle()
                            },
                            onEnd = { o, dx, dy ->
                                dragging = false
                                outcome(o, dx, dy)
                            },
                        )
                    },
                )
                .graphicsLayer {
                    translationX = dragX
                    translationY = dragY
                    val s = (if (dragging) BUBBLE_DRAG_SCALE else 1f) * (1f - 0.1f * holdP) * (1f - 0.4f * closeP)
                    scaleX = s
                    scaleY = s
                    alpha = 1f - closeP
                },
        ) {
            MvMiniBubble(
                progress = progressOf(player),
                title = player.title,
                playing = player.isPlaying,
                loading = player.isLoading,
                paused = player.isPaused,
                error = player.isError,
                cover = cover,
                // Terkunci (Pengaturan): panah kiri/kanan tidak memindah sisi; ketuk/panah atas = putar/jeda (bukan buka kartu).
                onKeySide = if (locked) ({ _: MiniSide -> }) else onSideChange,
                onKeyExpand = if (locked) onToggle else ::expandHere,
                onToggle = onToggle,
                onExpandClick = if (locked) onToggle else ::expandHere,
                angleSink = angleSink,
            )
        }
    }
}

/**
 * Sentuhan gelembung: ketuk (toleransi 8 dp) = buka; tahan 450 ms = putar/jeda; seret = pindah sisi; lempar ke atas
 * > 48 dp = buka. Logika di [BubbleGesture]; timer tahan = `withTimeoutOrNull`.
 */
private fun Modifier.bubblePointer(
    dpPx: Float,
    side: MiniSide,
    widthDp: Float,
    onDrag: (dxPx: Float, dyPx: Float) -> Unit,
    onHold: () -> Unit,
    onEnd: (BubbleOutcome, dxPx: Float, dyPx: Float) -> Unit,
): Modifier =
    pointerInput(dpPx, side, widthDp) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val g = BubbleGesture(side, widthDp)
            g.down(down.position.x / dpPx, down.position.y / dpPx)
            var lastX = down.position.x
            var lastY = down.position.y
            var cancelled = false
            try {
                // Fase 1: tunggu sampai bergeser, lepas, atau timer tahan habis.
                val phase =
                    withTimeoutOrNull(BUBBLE_HOLD_MS) {
                        var result = 0 // 1 = lepas, 2 = bergeser
                        while (result == 0) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull 1
                            lastX = change.position.x
                            lastY = change.position.y
                            if (change.changedToUpIgnoreConsumed()) {
                                result = 1
                            } else if (g.move(lastX / dpPx, lastY / dpPx)) {
                                change.consume()
                                result = 2
                            }
                        }
                        result
                    }
                if (phase == null) {
                    // Tahan: toggle sekarang (legacy: di timer), lalu tunggu jari diangkat.
                    if (g.holdElapsed()) onHold()
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (change.changedToUpIgnoreConsumed()) break
                    }
                    g.up(lastX / dpPx, lastY / dpPx, cancelled = false)
                    return@awaitEachGesture
                }
                if (phase == 2) {
                    // Fase 2: seret.
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        lastX = change.position.x
                        lastY = change.position.y
                        change.consume()
                        if (change.changedToUpIgnoreConsumed()) break
                        g.dragOffset(lastX / dpPx, lastY / dpPx)?.let { (ox, oy) -> onDrag((lastX - down.position.x), oy * dpPx) }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelled = true
                g.up(lastX / dpPx, lastY / dpPx, cancelled = true)
                onEnd(BubbleOutcome.Settle, lastX - down.position.x, 0f)
                throw e
            }
            val o = g.up(lastX / dpPx, lastY / dpPx, cancelled = cancelled) ?: return@awaitEachGesture
            onEnd(o, lastX - down.position.x, (lastY - down.position.y).coerceAtMost(12f * dpPx))
        }
    }

/** Ketukan ke-2 yang datang dalam jeda ini (ms, dari lepas ketukan 1 ke sentuh ketukan 2) = ketuk ganda CEPAT = berikutnya. */
private const val LOCKED_FAST_GAP_MS = 260L

/** Lebih dari jeda cepat tapi masih dalam batas ini = ketuk ganda BERJEDA = sebelumnya. Lewat batas ini = ketuk tunggal (putar/jeda). */
private const val LOCKED_SLOW_GAP_MS = 620L

/** Tahan selama ini = hapus lagu. Lebih lama dari tahan biasa (450 ms) supaya tidak terhapus tanpa sengaja. */
private const val LOCKED_DELETE_HOLD_MS = 900L

private const val LOCKED_DELETE_ANIM_MS = 200

/**
 * Sentuhan disc yang terkunci (Pengaturan): ketuk 1x = [onPlayPause]; ketuk 2x cepat = [onNext]; ketuk 2x dengan jeda di antara
 * ketukan = [onPrevious]; tahan [LOCKED_DELETE_HOLD_MS] = [onDelete]. Tanpa seret/lempar. Ketuk tunggal baru dijalankan setelah
 * [LOCKED_SLOW_GAP_MS] tanpa ketukan kedua (itu harga membedakan 1x / 2x / 2x-berjeda).
 */
private fun Modifier.lockedDiscPointer(
    dpPx: Float,
    scope: CoroutineScope,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onHoldProgress: (Float) -> Unit,
    onDelete: () -> Unit,
): Modifier =
    pointerInput(dpPx) {
        val slop = 12f * dpPx
        var lastUpAt = -1L
        var singleJob: Job? = null
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val gap = if (lastUpAt >= 0L) down.uptimeMillis - lastUpAt else -1L
            val holdAnim =
                scope.launch {
                    animate(0f, 1f, animationSpec = tween(LOCKED_DELETE_HOLD_MS.toInt(), easing = LinearEasing)) { v, _ -> onHoldProgress(v) }
                }
            var upAt = down.uptimeMillis
            val phase =
                withTimeoutOrNull(LOCKED_DELETE_HOLD_MS) {
                    var result = 0 // 1 = lepas, 2 = bergeser/dibatalkan
                    while (result == 0) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            result = 2
                        } else if (change.changedToUpIgnoreConsumed()) {
                            upAt = change.uptimeMillis
                            result = 1
                        } else if ((change.position - down.position).getDistance() > slop) {
                            result = 2
                        }
                    }
                    result
                }
            holdAnim.cancel()
            if (phase != null) onHoldProgress(0f)
            when (phase) {
                null -> {
                    // Tahan lama: hapus lagu, lalu tunggu jari diangkat.
                    singleJob?.cancel()
                    lastUpAt = -1L
                    onDelete()
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (change.changedToUpIgnoreConsumed()) break
                    }
                }
                1 -> {
                    when {
                        gap in 0..LOCKED_FAST_GAP_MS -> {
                            singleJob?.cancel()
                            lastUpAt = -1L
                            onNext()
                        }
                        gap in 0..LOCKED_SLOW_GAP_MS -> {
                            singleJob?.cancel()
                            lastUpAt = -1L
                            onPrevious()
                        }
                        else -> {
                            // Ketukan pertama. Bila ketukan lama masih menunggu (ketukan ini terlalu lambat jadi yang kedua),
                            // ketukan lama itu dijalankan sekarang sebagai putar/jeda, bukan dibuang.
                            singleJob?.cancel()
                            if (lastUpAt >= 0L) onPlayPause()
                            lastUpAt = upAt
                            singleJob =
                                scope.launch {
                                    delay(LOCKED_SLOW_GAP_MS)
                                    lastUpAt = -1L
                                    onPlayPause()
                                }
                        }
                    }
                }
                else -> {
                    // Bergeser: bukan ketukan. Ketukan tunggal yang sedang menunggu tetap dijalankan oleh timernya.
                }
            }
        }
    }

/** Bentuk klip kartu saat menggulir jadi disc ([miniRollClip], satuan dp): `inset(t r b l round radius)`. */
private class MiniRollShape(
    private val clip: MiniRollClip,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val d = density.density
        return Outline.Rounded(
            RoundRect(
                left = clip.left * d,
                top = clip.top * d,
                right = size.width - clip.right * d,
                bottom = size.height - clip.bottom * d,
                cornerRadius = CornerRadius(clip.radius * d),
            ),
        )
    }
}
