package com.musicverse.app.shell

import com.musicverse.app.designsystem.MvCompactTitle
import com.musicverse.app.designsystem.mvRecede
import com.musicverse.app.designsystem.MvRecedeWhile
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.graphics.lerp as mvColorLerp
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.runtime.derivedStateOf
import com.musicverse.shared.playerui.SHEET_GHOST_GONE_AT
import com.musicverse.shared.playerui.SHEET_HANDOFF_AT
import com.musicverse.shared.playerui.sheetGhostAlpha
import com.musicverse.shared.playerui.sheetEdgeAlpha
import com.musicverse.shared.playerui.sheetSurfaceBlend
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.Animatable
import com.musicverse.shared.playerui.BUBBLE_SIZE
import com.musicverse.shared.playerui.MINI_ROLL_SETTLE_MS
import com.musicverse.shared.playerui.DOCK_LIFT_MS
import com.musicverse.shared.playerui.KEYBOARD_MORPH_WAIT_MS
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.CompositionLocalProvider
import com.musicverse.app.designsystem.LocalMvBackdrop
import com.musicverse.app.designsystem.LocalMvPageBackdrop
import com.musicverse.app.designsystem.rememberMvBackdrop
import com.musicverse.app.designsystem.MvWebHost
import com.musicverse.app.designsystem.mvBackdropSource
import android.content.Context
import com.musicverse.app.designsystem.MvSlideUp
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.delay
import com.musicverse.shared.playerui.SCROLL_NEAR_TOP_DP
import com.musicverse.shared.playerui.nextPageOffset
import com.musicverse.shared.playerui.scrollDiscNext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.musicverse.app.ui.player.FullGestureGate
import com.musicverse.app.ui.player.MiniLyric
import com.musicverse.app.ui.player.MvMiniDock
import com.musicverse.app.ui.player.PlayerSheetState
import com.musicverse.app.ui.player.fullSheetDragClose
import com.musicverse.app.ui.player.rememberPlayerSheetState
import com.musicverse.shared.playerui.MiniMode
import com.musicverse.shared.playerui.MiniSide
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.musicverse.shared.playerui.MorphBox
import com.musicverse.shared.playerui.MorphRadii
import com.musicverse.shared.playerui.SheetMorph
import com.musicverse.shared.playerui.sheetBgAlpha
import com.musicverse.shared.playerui.sheetMorph
import com.musicverse.shared.playerui.fullSheetRadius
import com.musicverse.shared.playerui.sheetOffsetY
import kotlinx.coroutines.launch
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.mvGlow
import com.musicverse.shared.designsystem.ResolvedMode
import com.musicverse.app.designsystem.MvSheetSurface
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.ui.player.MvMiniBubble
import com.musicverse.app.ui.player.MvMiniPlayer
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.MiniPlayerPresentation
import com.musicverse.shared.navigation.Overlay
import com.musicverse.shared.navigation.ShellLayout
import com.musicverse.shared.navigation.ShellMetrics
import com.musicverse.shared.navigation.miniPlayerPresentation
import com.musicverse.shared.navigation.shellLayoutFor
import com.musicverse.shared.navigation.visibleTabs

/**
 * Kerangka aplikasi (Fase 20): navigasi adaptif, mini player global, lapisan layar penuh, Kembali, inset sistem.
 *
 * - **< 1024 dp (fisik)**: header HP (tidak di Beranda) di atas, halaman, lalu mini player + bottom nav kaca melayang.
 * - **>= 1024 dp**: [MvSidebar] di kiri, halaman di tengah (maks. 72 rem), mini player di dasar kolom, tanpa
 *   header HP/dok. Panel Antrean = panel kanan 26 rem; di HP = sheet bawah.
 * - Halaman diberi [PaddingValues] (gutter, dan ruang bawah supaya baris terakhir tidak tertutup dok/pemutar);
 *   halaman yang bisa digulir MEMAKAINYA sebagai `contentPadding` sehingga isi tetap lewat di bawah dok kaca.
 * - Kembali (`BackHandler`): tutup lapisan teratas, lalu mundur satu rute; di Beranda tanpa lapisan = sistem.
 *   Sheet, pemutar, dan antrean mendaftarkan `BackHandler` saat dibuka, jadi ditutup lebih dulu.
 *
 * Slot [fullPlayer] dan [queue] diisi Fase 23; [content] diisi Fase 21-24 per rute; [sidebarPlaylists] Fase 22.
 * Tanpa animasi halaman/lapisan di sini: ditunda sampai diprofil (roadmap Fase 19 butir animasi).
 */
@Composable
fun MvAppShell(
    nav: MvNavController,
    player: ShellPlayerUi?,
    playerActions: ShellPlayerActions,
    fullPlayer: @Composable (close: (velocity: Float) -> Unit, sheet: PlayerSheetState, gate: FullGestureGate) -> Unit,
    queue: @Composable (onClose: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    miniMode: MiniMode = MiniMode(),
    onMiniCollapsedChange: (Boolean) -> Unit = {},
    onMiniSideChange: (MiniSide) -> Unit = {},
    sheet: PlayerSheetState = rememberPlayerSheetState(),
    /** Lambda (bukan nilai): dibaca di MvMiniDock saja supaya ganti baris lirik tidak menyusun ulang seluruh shell. */
    lyricLine: () -> MiniLyric? = { null },
    miniCover: (@Composable BoxScope.() -> Unit)? = null,
    /** Bertambah tiap pengguna memutar sesuatu: disc-gulir dilepas supaya mini player tampil sebagai kartu dulu. */
    userPlayTick: Int = 0,
    sidebarPlaylists: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable (route: AppRoute, contentPadding: PaddingValues) -> Unit,
) {
    // Room Listen Together punya pemutar sendiri: mini player/disc disembunyikan (sama seperti "tidak ada lagu").
    // Pemutar penuh tetap bisa dibuka dari room (ketuk sampul di pemutar ringkas room) walau mini player disembunyikan:
    // ketersediaan lagu dicatat SEBELUM `player` dibayangi. Tanpa ini FullPlayerLayer menganggap "tidak ada lagu" dan
    // langsung menutup lapisan yang baru dibuka.
    val hasTrack = player != null
    @Suppress("NAME_SHADOWING")
    val player = if (MvChromeVisibility.miniPlayerHidden) null else player
    val colors = MvTheme.colors
    val state = nav.state
    SystemBarsEffect(isDark = colors.isDark)
    BackHandler(enabled = state.canGoBack) { nav.back() }

    // Cahaya latar (Pengaturan > Tema): semburat aksen dari tepi atas (legacy `mv-glow` di AppShell). Di ponsel digambar DI DEPAN
    // halaman (di bawah dok/bilah navigasi) supaya menyatu dengan sampul/hero yang menutupi latar, bukan berhenti di tepi gambar;
    // di layar lebar tetap di belakang.
    val themeSettings = MvTheme.settings
    val glow: Modifier =
        if (themeSettings.glow) {
            Modifier.mvGlow(themeSettings.glowLevel.alpha(if (colors.isDark) ResolvedMode.Dark else ResolvedMode.Light))
        } else {
            Modifier
        }
    val backdrop = rememberMvBackdrop()
    val pageProbe = remember { PageScrollProbe() }
    CompositionLocalProvider(LocalMvBackdrop provides backdrop, LocalMvPageBackdrop provides backdrop, LocalPageScrollProbe provides pageProbe) {
    BoxWithConstraints(modifier.fillMaxSize().background(colors.bg)) {
        val density = LocalDensity.current
        // Breakpoint CSS tidak ikut skala UI (K1), jadi lebar dikembalikan ke dp fisik.
        val layout = shellLayoutFor(maxWidth.value * MvTheme.settings.textScale.factor)
        // Dibaca di komposisi: getter `WindowInsets.ime` bersifat @Composable, tidak boleh dipanggil dari lambda `offset`.
        val imeInsets = WindowInsets.ime
        val imeOpen = imeInsets.getBottom(density) > 0
        val navInset = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
        // Padding halaman memakai bentuk DASAR (tanpa efek gulir) supaya isi tidak melompat saat kartu <-> disc.
        // Pengaturan (HP): bilah nav menciut jadi satu tombol, pemutar dikunci jadi disc di kanan bawah. Kunci dilepas
        // SETELAH disc naik lagi (lihat efek di bawah), supaya kartu tidak muncul selagi disc masih di baris nav.
        val settingsMode = layout == ShellLayout.BottomBar && (state.top is AppRoute.Settings || MvChromeVisibility.settingsLike)
        var discLock by remember { mutableStateOf(settingsMode) }
        val basePresentation = miniPlayerPresentation(layout, player != null, imeOpen, miniMode.collapsed, lockedDisc = discLock)

        // Gulir vertikal halaman: begitu menjauh dari atas kartu jadi disc dan TETAP disc sampai hampir sampai atas lagi.
        // Kartu yang dibuka pengguna (ketuk disc) dibiarkan sampai gulir berikutnya (lihat `scrollDiscNext`).
        var scrollDisc by remember { mutableStateOf(false) }
        var pageOffsetPx by remember { mutableFloatStateOf(0f) }
        val nearTopPx = with(density) { SCROLL_NEAR_TOP_DP.dp.toPx() }
        val scrollWatcher =
            remember(nearTopPx) {
                object : NestedScrollConnection {
                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                        if (consumed.y != 0f || available.y != 0f) {
                            pageOffsetPx = nextPageOffset(pageOffsetPx, consumed.y, available.y)
                            scrollDisc = scrollDiscNext(scrollDisc, pageOffsetPx, nearTopPx, moved = consumed.y != 0f)
                        }
                        return Offset.Zero
                    }
                }
            }
        // Pengguna mengetuk lagu saat halaman sedang digulir: tampilkan mini player (kartu) dulu, bukan langsung disc.
        // Gulir berikutnya menjadikannya disc lagi. Disc yang dipilih pengguna ([MiniMode.collapsed]) tidak disentuh.
        LaunchedEffect(userPlayTick) {
            if (userPlayTick > 0) scrollDisc = false
        }
        // Halaman baru / ketuk ulang tab (gulir ke atas lewat kode tidak lewat nested-scroll): mulai dari atas.
        LaunchedEffect(state.top, nav.reselectTick) {
            pageOffsetPx = 0f
            scrollDisc = false
        }
        // Halaman melaporkan posisi aslinya sudah dekat atas: koreksi tebakan gulir dan lepas disc-gulir (anti disc nyangkut).
        LaunchedEffect(pageProbe.topTick) {
            if (pageProbe.topTick > 0) {
                pageOffsetPx = minOf(pageOffsetPx, nearTopPx)
                scrollDisc = false
            }
        }
        val unlockedPresentation = miniPlayerPresentation(layout, player != null, imeOpen, miniMode.collapsed, scrollDisc)
        val presentation = miniPlayerPresentation(layout, player != null, imeOpen, miniMode.collapsed, scrollDisc, lockedDisc = discLock)

        // Disc turun ke baris nav (sejajar lingkaran nav di kiri) saat di Pengaturan; naik lagi sebelum kunci dilepas.
        val dockDrop = remember { Animatable(if (settingsMode) 1f else 0f) }
        var wasDiscBeforeSettings by remember { mutableStateOf(false) }
        val reduceMotionForDock = MvTheme.motion.reduce
        // Nilai MvTheme.motion bersifat @Composable: harus dibaca di sini, bukan di dalam LaunchedEffect.
        val dockDownSpec = tween<Float>(MvTheme.motion.ms(340), easing = MvTheme.motion.sheet)
        val dockUpSpec = tween<Float>(MvTheme.motion.ms(280), easing = MvTheme.motion.sheet)
        LaunchedEffect(settingsMode) {
            if (settingsMode) {
                wasDiscBeforeSettings = unlockedPresentation == MiniPlayerPresentation.Bubble
                discLock = true
                // Tadinya kartu: tunggu gulungan kartu -> disc selesai, baru disc turun ke baris nav.
                if (!reduceMotionForDock && unlockedPresentation == MiniPlayerPresentation.Card) delay(MINI_ROLL_SETTLE_MS + 40L)
                if (reduceMotionForDock) {
                    dockDrop.snapTo(1f)
                } else {
                    dockDrop.animateTo(1f, dockDownSpec)
                }
            } else {
                if (reduceMotionForDock) {
                    dockDrop.snapTo(0f)
                } else {
                    dockDrop.animateTo(0f, dockUpSpec)
                }
                // Dari awal sudah disc -> tetap disc setelah keluar (sampai halaman digulir lagi); tadinya kartu -> kartu lagi
                // (disc terbang dari kanan, jadi sisi kartu ikut kanan).
                // Halaman tujuan selalu mulai dari atas, jadi disc-gulir TIDAK dipertahankan (dulu `scrollDisc = true` membuat disc
                // nyangkut di Beranda sampai digulir). Disc yang diciutkan pengguna tetap disc lewat `miniMode.collapsed`.
                if (!wasDiscBeforeSettings && miniMode.side != MiniSide.Right) onMiniSideChange(MiniSide.Right)
                scrollDisc = false
                pageOffsetPx = 0f
                discLock = false
            }
        }

        // Papan ketik membuka saat kartu tampil: dok TETAP di bawah (tertutup papan ketik) selama kartu menggulung jadi
        // disc, baru disc naik ke atas papan ketik. Bila sudah berupa disc (diciutkan / halaman digulir) atau gerak
        // dikurangi, dok langsung ikut naik bersama papan ketik. Saat papan ketik menutup dok selalu ikut turun
        // bersamanya (tinggi papan ketik dibaca langsung), lalu kartu mengembang di bawah.
        val reduceMotion = MvTheme.motion.reduce
        val discBeforeIme = miniPlayerPresentation(layout, player != null, false, miniMode.collapsed, scrollDisc) == MiniPlayerPresentation.Bubble
        val followKeyboardNow = discBeforeIme || reduceMotion
        var dockReleased by remember { mutableStateOf(false) }
        LaunchedEffect(imeOpen, followKeyboardNow) {
            if (!imeOpen) {
                dockReleased = false
            } else if (followKeyboardNow) {
                dockReleased = true
            } else {
                delay(KEYBOARD_MORPH_WAIT_MS)
                dockReleased = true
            }
        }
        val dockLift =
            animateFloatAsState(
                targetValue = if (dockReleased) 1f else 0f,
                animationSpec = if (followKeyboardNow) snap() else tween(MvTheme.motion.ms(220), easing = MvTheme.motion.standard),
                label = "dockLift",
            )
        val gutter = ShellMetrics.contentGutterDp(layout).dp
        // Bilah nav disembunyikan layar (mis. room Listen Together): 0 = tampil, 1 = tersembunyi. Animasi turun yang sama
        // dengan saat pemutar penuh dibuka; padding bawah halaman ikut menyusut ke inset sistem supaya isi melebar.
        val navHideTarget = if (layout == ShellLayout.BottomBar && MvChromeVisibility.navHidden) 1f else 0f
        val navHideState =
            animateFloatAsState(
                targetValue = navHideTarget,
                animationSpec = if (MvTheme.motion.reduce) snap() else tween(MvTheme.motion.ms(320), easing = MvTheme.motion.sheet),
                label = "navHide",
            )
        val normalBottom = ShellMetrics.contentBottomPaddingDp(layout, basePresentation, imeOpen, navInset.value)
        val pagePadding =
            PaddingValues(
                start = gutter,
                end = gutter,
                top = if (layout != ShellLayout.BottomBar) ShellMetrics.WIDE_TOP_PADDING_DP.dp else 0.dp,
                // Padding berpindah langsung (bukan per frame) supaya halaman tidak disusun ulang selama bilah nav meluncur.
                bottom = (if (navHideTarget == 1f) navInset.value else normalBottom).dp,
            )
        val tabs = remember(nav.features) { visibleTabs(nav.features) }
        val openPlayer = { nav.openOverlay(Overlay.FullPlayer) }

        // Card stack: SELURUH kerangka (halaman + mini player + bilah nav) mengecil bersama saat sheet terbuka di atasnya.
        // Canvas di mini player berhenti selama pemutar penuh terbuka / ditarik (dekoder pindah ke sampul terbang + panggung).
        // Pemutar penuh menutup halaman sepenuhnya: tidak ada kartu kaca yang terlihat, jadi rekaman halaman untuk blur dijeda
        // (dibaca di fase gambar; mulai merekam lagi begitu sheet ditarik turun).
        val backdropRecording: () -> Boolean = remember(sheet) { { !(sheet.progress >= 0.999f && !sheet.held) } }
        val miniCanvasActive by remember(sheet) { androidx.compose.runtime.derivedStateOf { sheet.progress <= 0.001f && !sheet.held } }
        androidx.compose.runtime.CompositionLocalProvider(com.musicverse.app.ui.player.LocalMiniCanvasActive provides miniCanvasActive) {
        Box(Modifier.fillMaxSize().mvRecede()) {
        when (layout) {
            ShellLayout.BottomBar -> {
                CompositionLocalProvider(LocalMvBackdrop provides null) {
                Column(Modifier.fillMaxSize().mvBackdropSource(backdrop, active = backdropRecording)) {
                    PageArea(
                        state.top,
                        state.stack.size,
                        pagePadding,
                        content,
                        Modifier
                            .weight(1f)
                            .nestedScroll(scrollWatcher),
                        // Tanpa header: jarak bilah status dipasang PER HALAMAN (bukan di shell), supaya saat transisi dari/ke
                        // Beranda tata letak halaman lama dan baru tidak ikut melompat.
                        pageModifier = { route ->
                            if (route == AppRoute.Home || MvChromeVisibility.headerHidden) {
                                Modifier // Beranda & layar penuh mengatur jarak bilah statusnya sendiri.
                            } else {
                                Modifier
                                    .statusBarsPadding()
                                    .padding(top = PAGE_TOP_GAP_DP.dp)
                                    .clipToBounds()
                                    // Offscreen + DstIn membuat WebView (login Spotify) kosong: lewati selama ada WebView.
                                    .then(if (MvWebHost.active) Modifier else Modifier.mvTopEdgeFade(fadeHeight = TOP_FADE_DP.dp, color = colors.bg, scrolledPx = { pageOffsetPx }))
                            }
                        },
                    )
                }
                }
                val compactAfterPx = with(density) { 56.dp.toPx() }
                val titleScrolled by remember(compactAfterPx) { androidx.compose.runtime.derivedStateOf { pageOffsetPx > compactAfterPx } }
                MvCompactTitle(
                    title =
                        when (val r = state.top) {
                            AppRoute.Library -> stringResource(R.string.nav_library)
                            AppRoute.Downloads -> stringResource(R.string.nav_downloads)
                            is AppRoute.Settings -> if (r.section == null) stringResource(R.string.nav_settings) else null
                            else -> null
                        },
                    scrolled = titleScrolled,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                // Cahaya di depan halaman; tidak menangkap sentuhan (hanya menggambar).
                Box(Modifier.fillMaxSize().then(glow))
                Column(
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            // Pengganti `imePadding()`: naik setinggi papan ketik x [dockLift] (dibaca di fase layout saja).
                            .offset {
                                val ime = imeInsets.getBottom(this).toFloat()
                                val f = if (followKeyboardNow) 1f else dockLift.value
                                IntOffset(0, -(ime * f).toInt())
                            }
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .padding(start = 12.dp, end = 12.dp, bottom = if (imeOpen) (if (player != null) 0.dp else 8.dp) else maxOf(12.dp, navInset)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Spanduk koneksi (seperti Spotify): tanpa internet / koneksi lemah. Urutan dari atas: mini player/disc,
                    // spanduk, bilah nav, jadi spanduk SELALU tepat di atas bilah nav dan mini player/disc yang terdorong naik.
                    // Jarak antar-anak tidak lagi lewat spacedBy (anak spanduk yang tinggi 0 tetap menambah jarak 8 dp = loncatan);
                    // tiap anak membawa jarak bawahnya sendiri, spanduk di dalam bagian yang ikut menciut.
                    // State dibaca di MvConnectionBannerSlot (bukan di sini) supaya perubahan koneksi tidak menyusun ulang seluruh dok.
                    val connState = rememberConnectionState(loading = player?.isLoading == true)
                    // Animasi spanduk hanya di fase layer: tata letak berubah sekali, mini player/disc digeser lewat graphicsLayer.
                    val bannerSlot = remember { BannerSlotState() }
                    if (player != null) {
                        val dockDropPx = with(density) { (64f + 8f + (BUBBLE_SIZE - 64f) / 2f).dp.toPx() }
                        MvMiniDock(
                            presentation = presentation,
                            player = player,
                            actions = playerActions,
                            side = if (discLock) MiniSide.Right else miniMode.side,
                            lockedDisc = discLock,
                            modifier =
                                Modifier
                                    .padding(bottom = 8.dp)
                                    .graphicsLayer {
                                        // Papan ketik terbuka = bilah nav tersembunyi, disc tidak turun.
                                        translationY =
                                            (if (imeOpen) 0f else dockDrop.value * (dockDropPx + bannerSlot.visualPx())) +
                                                bannerSlot.compensationPx()
                                    },
                            sheet = sheet,
                            onOpenPlayer = openPlayer,
                            // Ketuk disc sementara (gulir) = buka kartu; gulir berikutnya menjadikannya disc lagi.
                            onExpand = {
                                scrollDisc = false
                                onMiniCollapsedChange(false)
                            },
                            onCollapse = { side ->
                                onMiniSideChange(side)
                                onMiniCollapsedChange(true)
                            },
                            onSideChange = onMiniSideChange,
                            cardMaxWidth = 448.dp,
                            lyricLine = lyricLine,
                            cover = miniCover,
                        )
                    }
                    MvConnectionBannerSlot(connState, bannerSlot)
                    // Bilah navigasi turun/naik mulus saat papan ketik dibuka/ditutup.
                    MvSlideUp(
                        visible = !imeOpen,
                        // Navbar ikut TURUN keluar layar mengikuti progres pemutar penuh (seret dari mini atau ketuk), dan
                        // naik lagi saat pemutar ditutup. Hanya dibaca di fase gambar, jadi tanpa recomposition per frame.
                        modifier =
                            Modifier.graphicsLayer {
                                val p = maxOf(sheet.progress.coerceIn(0f, 1f), navHideState.value)
                                if (p > 0f) {
                                    translationY = p * (size.height + maxOf(12.dp, navInset).toPx() + 16.dp.toPx())
                                    alpha = 1f - 0.6f * p
                                }
                            },
                    ) {
                        MvBottomNav(
                            tabs = tabs,
                            selected = state.selectedTab,
                            onSelect = nav::selectTab,
                            // Pengaturan: tinggal tombol tab tempat terakhir masuk (selectedTab = tab pemilik rute di bawah Pengaturan).
                            collapsed = settingsMode,
                            iconsOnly = MvChromeVisibility.navIconsOnly,
                        )
                    }
                }
            }
            // Sidebar (>= 1024) dan Rail tablet (600..1023) berbagi satu kerangka: navigasi di kiri, halaman + mini player di kanan.
            ShellLayout.Sidebar, ShellLayout.Rail -> {
                Box(Modifier.fillMaxSize().then(glow))
                Row(Modifier.fillMaxSize()) {
                    if (layout == ShellLayout.Rail) {
                        MvNavRail(
                            tabs = tabs,
                            top = state.top,
                            selectedTab = state.selectedTab,
                            onSelectTab = nav::selectTab,
                            onNavigate = nav::navigate,
                            showSettings = nav.features.settings,
                        )
                    } else {
                        MvSidebar(
                            tabs = tabs,
                            top = state.top,
                            selectedTab = state.selectedTab,
                            onSelectTab = nav::selectTab,
                            onNavigate = nav::navigate,
                            showSettings = nav.features.settings,
                            playlists = sidebarPlaylists,
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        CompositionLocalProvider(LocalMvBackdrop provides null) {
                            PageArea(
                                route = state.top,
                                depth = state.stack.size,
                                padding = pagePadding,
                                content = content,
                                modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars).mvBackdropSource(backdrop, active = backdropRecording),
                            )
                        }
                        if (player != null) {
                            MvMiniDock(
                                presentation = presentation,
                                player = player,
                                actions = playerActions,
                                side = miniMode.side,
                                sheet = sheet,
                                onOpenPlayer = openPlayer,
                                onExpand = { onMiniCollapsedChange(false) },
                                onCollapse = { side ->
                                    onMiniSideChange(side)
                                    onMiniCollapsedChange(true)
                                },
                                onSideChange = onMiniSideChange,
                                modifier =
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .windowInsetsPadding(WindowInsets.navigationBars)
                                        .padding(horizontal = gutter, vertical = 16.dp),
                                cardMaxWidth = ShellMetrics.CONTENT_MAX_WIDTH_DP.dp,
                                lyricLine = lyricLine,
                                cover = miniCover,
                            )
                        }
                    }
                }
            }
        }
        }
        }

        FullPlayerLayer(
            open = Overlay.FullPlayer in state.overlays,
            topIsFull = state.overlays.lastOrNull() == Overlay.FullPlayer,
            hasPlayer = hasTrack,
            sheet = sheet,
            fallbackTravelPx = with(density) { maxHeight.toPx() } * 0.88f,
            onClosed = { nav.closeOverlay(Overlay.FullPlayer) },
            content = fullPlayer,
        )

        state.overlays.forEach { overlay ->
            key(overlay) {
                val close = { nav.closeOverlay(overlay) }
                when (overlay) {
                    Overlay.FullPlayer -> Unit // digambar oleh FullPlayerLayer (ikut progres sheet)
                    Overlay.Queue ->
                        if (layout == ShellLayout.Sidebar) {
                            BackHandler { close() }
                            QueuePanel(content = { queue(close) })
                        } else {
                            QueueSheet(
                                maxSheetHeight = maxHeight * 0.85f,
                                bottomInset = maxOf(12.dp, navInset),
                                onDismiss = close,
                                content = { animatedClose -> queue(animatedClose) },
                            )
                        }
                }
            }
        }
    }
    }
}


/** Jarak kecil antara bilah status dan isi halaman (sama dengan kepala Beranda). */
private const val PAGE_TOP_GAP_DP = 8

/** Tinggi fade tepi atas halaman di bawah bilah status (isi yang tergulir keluar memudar, bukan terpotong keras). */
private const val TOP_FADE_DP = 20

/**
 * Memudarkan tepi atas isi supaya baris yang tergulir ke bawah header tidak terlihat terpotong tajam.
 * Panjang fade ikut jarak gulir ([scrolledPx], dibaca di fase gambar): di posisi paling atas tidak ada fade,
 * jadi item pertama tetap terlihat penuh; makin jauh digulir makin penuh fade-nya.
 *
 * Dulu memakai lapisan Offscreen + `BlendMode.DstIn` untuk SELURUH area halaman: tiap frame gulir GPU membuat buffer
 * layar penuh lalu menggabungkannya lagi (mahal, apalagi di GPU tile seperti Mali/Adreno kelas menengah) di SEMUA halaman.
 * Latar di belakang halaman selalu warna [color] (`colors.bg` polos), jadi memudar ke warna itu dengan gradasi biasa
 * di atas isi tampilannya identik, tanpa buffer tambahan.
 */
private fun Modifier.mvTopEdgeFade(fadeHeight: Dp, color: Color, scrolledPx: () -> Float): Modifier =
    this.drawWithCache {
        val fullPx = fadeHeight.toPx()
        // Brush penuh dibuat SEKALI per ukuran/warna; hanya 20 dp pertama gulir yang membuat brush pendek per frame.
        val fullBrush = Brush.verticalGradient(0f to color, 1f to Color.Transparent, startY = 0f, endY = fullPx)
        onDrawWithContent {
            drawContent()
            val h = minOf(fullPx, scrolledPx())
            if (h > 0.5f) {
                val brush =
                    if (h >= fullPx) fullBrush else Brush.verticalGradient(0f to color, 1f to Color.Transparent, startY = 0f, endY = h)
                drawRect(brush = brush, size = androidx.compose.ui.geometry.Size(size.width, h))
            }
        }
    }

/**
 * Lapisan pemutar penuh. Tampil bila entri overlay ada ([open]) ATAU sedang ditarik dari mini player (`sheet.held`).
 * Posisi/latar/sudut mengikuti `sheet.progress` di fase gambar (23.3). Ditutup dari mana pun (tombol turun, seret,
 * Escape, Kembali) lewat pegas ke 0 yang melanjutkan kecepatan jari, baru entri overlay dilepas: penutupan tidak
 * pernah memicu logika audio. Pembaca seret-tutup ada di pembungkus luar yang tidak ikut bergeser.
 */
@Composable
private fun FullPlayerLayer(
    open: Boolean,
    topIsFull: Boolean,
    hasPlayer: Boolean,
    sheet: PlayerSheetState,
    fallbackTravelPx: Float,
    onClosed: () -> Unit,
    content: @Composable (close: (Float) -> Unit, sheet: PlayerSheetState, gate: FullGestureGate) -> Unit,
) {
    val reduce = MvTheme.motion.reduce
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val gate = remember { FullGestureGate() }
    val onClosedNow by rememberUpdatedState(onClosed)
    sheet.fallbackTravelPx = fallbackTravelPx

    val close: (Float) -> Unit = { velocity ->
        if (!sheet.closing) {
            sheet.closing = true
            scope.launch {
                try {
                    sheet.settle(0f, velocity, reduce)
                } finally {
                    onClosedNow()
                    sheet.closing = false
                    sheet.jumpTo(0f)
                }
            }
        }
    }

    // Dibuka (ketuk, notifikasi): pegas 0 -> 1. Dibuka lewat seretan dari mini: seretan itu sendiri yang menggerakkan.
    LaunchedEffect(open) {
        if (open && !sheet.held && !sheet.closing && sheet.progress < 1f) sheet.settle(1f, 0f, reduce)
    }
    // Jaring pengaman: pegas buka/batal dari mini player berjalan di coroutine MiniDock. Bila MiniDock keluar dari
    // komposisi di tengah jalan (mis. berganti presentasi saat papan ketik muncul), pegas itu dibatalkan dan lapisan
    // ini tertinggal setengah terbuka (latar transparan, sampul besar, menelan semua sentuhan). Bila progres diam
    // beberapa bingkai berturut-turut sementara `held` masih menyala, selesaikan sendiri ke 1 (terbuka) / 0 (tertutup).
    LaunchedEffect(open, sheet.held) {
        if (!sheet.held) return@LaunchedEffect
        var idleTicks = 0
        while (sheet.held) {
            delay(120)
            idleTicks = if (sheet.isIdle && !sheet.closing) idleTicks + 1 else 0
            if (idleTicks >= 4) {
                if (open) {
                    sheet.settle(1f, 0f, reduce)
                } else {
                    sheet.settle(0f, 0f, reduce)
                    sheet.jumpTo(0f)
                }
                sheet.held = false
            }
        }
    }
    // Pemutar dikosongkan saat layar terbuka: tutup tanpa animasi.
    LaunchedEffect(hasPlayer) {
        if (!hasPlayer && open) {
            sheet.jumpTo(0f)
            onClosedNow()
        }
    }
    if (!(open || sheet.held) || !hasPlayer) return
    // Didaftarkan saat pemutar muncul (setelah handler halaman), sebelum handler di dalam pemutar.
    BackHandler(enabled = open && topIsFull && !sheet.closing) { close(0f) }
    run {
        // Pemutar penuh mengikuti tema aplikasi (terang / gelap), tidak lagi dipaksa gelap.
        val bgColor = MvTheme.colors.bg
        // Warna kotak morph di posisi mini: sama dengan kartu, supaya kotaknya kelihatan di atas halaman gelap.
        val cardColor = MvTheme.colors.raised.compositeOver(bgColor)
        val edgeColor = MvTheme.colors.ink.copy(alpha = 0.16f)
        // Semburat dan garis aksen kartu mini asli: kotak morph memulai dengan tampilan yang sama lalu menyatu ke latar.
        val accent = MvTheme.colors.accent
        Box(
            Modifier
                .fillMaxSize()
                // Card stack: saat ada sheet (menu lagu, antrean, dll.) terbuka DI ATAS pemutar penuh, pemutarnya ikut
                // mengecil + sudutnya membulat seperti halaman biasa. Sebelumnya hanya area halaman yang punya efek ini.
                .mvRecede()
                // Penelan sentuhan di LUAR pembaca seret: fase Main berjalan dari anak ke induk, jadi pembaca seret
                // melihat sentuhan lebih dulu dan baru kemudian ditelan.
                .blockPointerInput()
                .fullSheetDragClose(
                    sheet = sheet,
                    density = density,
                    gate = gate,
                    onHaptic = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                    onClose = close,
                    onStay = { v -> scope.launch { sheet.settle(1f, v, reduce) } },
                ),
        ) {
            // Morph kotak: klip ke persegi panjang yang berinterpolasi dari kartu mini (progres 0) ke layar penuh (1),
            // lengkap dengan sudut daun mini yang meluruskan diri. Latar digambar di kotak ini (tidak ikut bergeser);
            // di progres <= SHEET_HANDOFF_AT hanya kartu mini asli yang tampil (latar morph tidak digambar); sesudahnya kartu
            // asli disembunyikan dan kotak ini pekat dengan rupa kartu, jadi tidak pernah ada dua kotak sekaligus.
            val origin = remember { floatArrayOf(0f, 0f) }
            val morphShapes = remember { SheetMorphShapeCache() }
            Box(
                Modifier
                    .fillMaxSize()
                    .onGloballyPositioned {
                        val o = it.positionInWindow()
                        origin[0] = o.x
                        origin[1] = o.y
                    }
                    .graphicsLayer {
                        val travel = if (sheet.travelPx > 0f) sheet.travelPx else fallbackTravelPx
                        // Diam penuh terbuka: tanpa klip sama sekali (nol biaya); klip bentuk hanya saat bergerak.
                        val moving = sheet.progress < 1f
                        shape =
                            if (moving) {
                                morphShapes.shape(
                                    progress = sheet.progress,
                                    mini = sheet.miniCard,
                                    originX = origin[0],
                                    originY = origin[1],
                                    width = size.width,
                                    height = size.height,
                                    travel = travel,
                                    density = density,
                                    cornerDp = sheet.miniCornerDp,
                                )
                            } else {
                                androidx.compose.ui.graphics.RectangleShape
                            }
                        clip = moving
                    }
                    .drawBehind {
                        val hasCard = sheet.miniCard != null
                        // Warna awal kotak = warna kartu mini yang sebenarnya (dari sampul), bukan permukaan abu-abu tema: kalau tidak,
                        // saat kartu asli disembunyikan warnanya melompat ke abu-abu lalu kembali ke warna sampul (kedip aksen).
                        val fillNow = sheet.miniFill
                        val card = if (fillNow != null) fillNow.compositeOver(bgColor) else cardColor
                        val color = if (hasCard) mvColorLerp(card, bgColor, sheetSurfaceBlend(sheet.progress)) else bgColor
                        val bgAlpha =
                            if (hasCard) {
                                if (sheet.progress > SHEET_HANDOFF_AT) 1f else 0f
                            } else {
                                sheetBgAlpha(sheet.progress, false)
                            }
                        drawRect(color, alpha = bgAlpha)
                        val mini = sheet.miniCard
                        val veil = 1f - sheetSurfaceBlend(sheet.progress)
                        if (hasCard && mini != null && bgAlpha > 0f && veil > 0f) {
                            drawRect(
                                Brush.linearGradient(
                                    colors =
                                        if (fillNow != null) {
                                            // Sama dengan kilau kartu mini berwarna sampul.
                                            listOf(Color.White.copy(alpha = 0.10f * veil), Color.Transparent, Color.Black.copy(alpha = 0.12f * veil))
                                        } else {
                                            listOf(accent.copy(alpha = 0.10f * veil), Color.Transparent, accent.copy(alpha = 0.14f * veil))
                                        },
                                    start = Offset(mini.left - origin[0], mini.top - origin[1]),
                                    end = Offset(mini.right - origin[0], mini.bottom - origin[1]),
                                ),
                            )
                        }
                    }
                    .drawWithContent {
                        drawContent()
                        // Garis tepi mengikuti kotak selama morph, lalu memudar menjelang layar penuh.
                        val mini = sheet.miniCard ?: return@drawWithContent
                        // Progres 0 = kartu mini asli yang tampil (bisa sedang ditarik ke bawah): jangan gambar garis di posisi lamanya.
                        if (sheet.progress <= SHEET_HANDOFF_AT) return@drawWithContent
                        val alpha = sheetEdgeAlpha(sheet.progress)
                        if (alpha <= 0f) return@drawWithContent
                        val outline =
                            morphShapes.shape(
                                progress = sheet.progress,
                                mini = mini,
                                originX = origin[0],
                                originY = origin[1],
                                width = size.width,
                                height = size.height,
                                travel = if (sheet.travelPx > 0f) sheet.travelPx else fallbackTravelPx,
                                density = this.density,
                                cornerDp = sheet.miniCornerDp,
                            ).createOutline(size, layoutDirection, this)
                        // Separuh garis terpotong klip, jadi 2 dp tampak sebagai 1 dp.
                        val edgeStart = if (sheet.miniFill != null) Color.White.copy(alpha = 0.16f) else accent.copy(alpha = 0.25f)
                        val edge = mvColorLerp(edgeStart, edgeColor, sheetSurfaceBlend(sheet.progress))
                        drawOutline(outline, edge, alpha = alpha, style = Stroke(2.dp.toPx()))
                    },
            ) {
                // Isi tetap meluncur seperti sebelumnya; sampul terbang dan elemen memudar masuk/keluar sendiri.
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val travel = if (sheet.travelPx > 0f) sheet.travelPx else fallbackTravelPx
                            translationY = sheetOffsetY(sheet.progress, travel)
                        },
                ) {
                    content(close, sheet, gate)
                }
                MiniGhostLayer(sheet, origin)
            }
        }
    }
}

/** Isi kartu mini yang menempel di puncak kotak morph dan memudar di awal gerak. */
@Composable
private fun MiniGhostLayer(
    sheet: PlayerSheetState,
    origin: FloatArray,
) {
    val visible by remember(sheet) { derivedStateOf { sheet.progress < SHEET_GHOST_GONE_AT } }
    val ghost = sheet.miniGhost
    if (!visible || ghost == null || sheet.miniCard == null) return
    Box(
        Modifier
            .layout { measurable, constraints ->
                val width = sheet.miniCard?.width?.roundToInt() ?: constraints.maxWidth
                val placeable = measurable.measure(Constraints(minWidth = width, maxWidth = width))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
            }
            .graphicsLayer {
                val mini = sheet.miniCard
                if (mini == null) {
                    alpha = 0f
                } else {
                    translationX = mini.left - origin[0]
                    translationY = (mini.top - origin[1]) * (1f - sheet.progress)
                    // Di bawah ambang serah-terima kartu asli yang tampil; salinan isi ini baru muncul sesudahnya.
                    alpha = if (sheet.progress > SHEET_HANDOFF_AT) sheetGhostAlpha(sheet.progress) else 0f
                }
            }
            .clearAndSetSemantics { },
    ) {
        ghost()
    }
}

/** Klip lapisan pemutar penuh: persegi panjang bersudut empat yang dihitung `sheetMorph` (px). */
private class SheetMorphShape(private val m: SheetMorph) : Shape {
    // Outline tidak bergantung pada ukuran (kotak sudah dalam px), hanya pada arah tata letak: simpan satu per arah.
    private var cachedDirection: LayoutDirection? = null
    private var cachedOutline: Outline? = null

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val cached = cachedOutline
        if (cached != null && cachedDirection == layoutDirection) return cached
        return buildOutline(layoutDirection).also {
            cachedOutline = it
            cachedDirection = layoutDirection
        }
    }

    private fun buildOutline(layoutDirection: LayoutDirection): Outline {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val rs = if (rtl) m.radii.topEnd else m.radii.topStart
        val re = if (rtl) m.radii.topStart else m.radii.topEnd
        val bs = if (rtl) m.radii.bottomEnd else m.radii.bottomStart
        val be = if (rtl) m.radii.bottomStart else m.radii.bottomEnd
        return Outline.Rounded(
            RoundRect(
                left = m.box.left,
                top = m.box.top,
                right = m.box.right,
                bottom = m.box.bottom,
                topLeftCornerRadius = CornerRadius(rs),
                topRightCornerRadius = CornerRadius(re),
                bottomRightCornerRadius = CornerRadius(be),
                bottomLeftCornerRadius = CornerRadius(bs),
            ),
        )
    }
}

/**
 * Satu bentuk klip per kombinasi masukan (pola `PlayerSheetOutlineCache` Metrolist). Selama masukan sama persis,
 * instans [Shape] yang sama dikembalikan: Compose tidak menganggap bentuk berubah (tanpa alokasi `SheetMorph`,
 * `MorphBox`, `SheetMorphShape`, dan `Outline` baru, tanpa membangun ulang jalur klip lapisan). Saat progres
 * berubah tiap frame, bentuk tetap dihitung ulang (memang harus); penghematan ada pada frame dengan masukan sama
 * (mis. lapisan digambar ulang oleh pembaca lain saat sheet berhenti sesaat atau saat seretan tertahan).
 */
private class SheetMorphShapeCache {
    private var progress = Float.NaN
    private var mini: androidx.compose.ui.geometry.Rect? = null
    private var originX = Float.NaN
    private var originY = Float.NaN
    private var width = Float.NaN
    private var height = Float.NaN
    private var travel = Float.NaN
    private var density = Float.NaN
    private var cornerDp: Float? = null
    private var shape: Shape? = null

    fun shape(
        progress: Float,
        mini: androidx.compose.ui.geometry.Rect?,
        originX: Float,
        originY: Float,
        width: Float,
        height: Float,
        travel: Float,
        density: Float,
        cornerDp: Float? = null,
    ): Shape {
        val cached = shape
        if (cached != null &&
            this.progress == progress && this.mini == mini &&
            this.originX == originX && this.originY == originY &&
            this.width == width && this.height == height &&
            this.travel == travel && this.density == density && this.cornerDp == cornerDp
        ) {
            return cached
        }
        val m =
            sheetMorph(
                p = progress,
                mini = mini?.let { MorphBox(it.left - originX, it.top - originY, it.right - originX, it.bottom - originY) },
                miniRadii =
                    cornerDp?.let { MorphRadii(it * density, it * density, it * density, it * density) }
                        ?: MorphRadii(30.4f * density, 14.4f * density, 30.4f * density, 14.4f * density),
                width = width,
                height = height,
                travel = travel,
                density = density,
            )
        this.progress = progress
        this.mini = mini
        this.originX = originX
        this.originY = originY
        this.width = width
        this.height = height
        this.travel = travel
        this.density = density
        this.cornerDp = cornerDp
        return SheetMorphShape(m).also { shape = it }
    }
}

@Composable
private fun PageArea(
    route: AppRoute,
    depth: Int,
    padding: PaddingValues,
    content: @Composable (AppRoute, PaddingValues) -> Unit,
    modifier: Modifier = Modifier,
    pageModifier: @Composable (AppRoute) -> Modifier = { Modifier },
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = ShellMetrics.CONTENT_MAX_WIDTH_DP.dp).fillMaxSize()) {
            PageTransition(route = route, depth = depth, padding = padding, content = content, modifier = Modifier.fillMaxSize(), pageModifier = pageModifier)
        }
    }
}

/** Antrean >= `lg`: panel kanan penuh tinggi 26 rem, garis kiri, tanpa scrim (03 §9.6). */
@Composable
private fun BoxScope.QueuePanel(content: @Composable () -> Unit) {
    val c = MvTheme.colors
    Box(
        Modifier
            .align(Alignment.CenterEnd)
            .width(ShellMetrics.QUEUE_PANEL_WIDTH_DP.dp)
            .fillMaxHeight()
            .background(c.card)
            .drawBehind { drawLine(c.line, Offset(0.5f, 0f), Offset(0.5f, size.height), 1.dp.toPx()) }
            .windowInsetsPadding(
                WindowInsets.systemBars.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.End,
                ),
            )
            .blockPointerInput(),
    ) { content() }
}

/**
 * Antrean di HP: sheet bawah maks. 85% tinggi (03 §9.6), scrim hitam 60% menutup bila diketuk.
 * Bisa ditutup dengan menarik ke bawah dari MANA SAJA: pegangan/judul (seret langsung) dan daftar lagu (lewat nested
 * scroll: saat daftar sudah di paling atas, tarikan ke bawah menggeser sheet; menarik ke atas lagi menggulir daftar
 * setelah sheet kembali ke posisi awal). Lepas melewati 30% tinggi atau lemparan cepat = tutup, selain itu kembali.
 */
@Composable
private fun BoxScope.QueueSheet(
    maxSheetHeight: Dp,
    bottomInset: Dp,
    onDismiss: () -> Unit,
    content: @Composable (close: () -> Unit) -> Unit,
) {
    MvRecedeWhile(true)
    val label = stringResource(R.string.action_close)
    val motion = MvTheme.motion
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val currentDismiss by rememberUpdatedState(onDismiss)
    var sheetHeight by remember { mutableFloatStateOf(0f) }
    // Mulai di luar layar (tinggi maks.) lalu meluncur naik ke 0: animasi MASUK. Scrim ikut memudar lewat dragY.
    var dragY by remember { mutableFloatStateOf(with(density) { maxSheetHeight.toPx() }) }
    var closing by remember { mutableStateOf(false) }
    val travel = if (sheetHeight > 0f) sheetHeight else with(density) { maxSheetHeight.toPx() }

    LaunchedEffect(Unit) {
        animate(dragY, 0f, 0f, com.musicverse.app.designsystem.MochyMotion.sheet()) { v, _ ->
            dragY = v
        }
    }

    // Tutup dengan animasi KELUAR (ketuk scrim, tombol tutup, Kembali), baru entri overlay dilepas.
    val requestClose: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                animate(dragY, travel, 0f, tween(motion.ms(220), easing = motion.standard)) { v, _ -> dragY = v }
                currentDismiss()
            }
        }
    }
    // Terdaftar setelah BackHandler shell, jadi lebih dulu menangkap tombol Kembali.
    BackHandler(enabled = !closing) { requestClose() }

    // Lepas: tutup bila cukup jauh/cepat, kalau tidak pegas balik ke 0. Dipanggil dari seret langsung dan dari fling.
    suspend fun settle(velocityY: Float) {
        if (dragY > travel * 0.3f || velocityY > 1500f) {
            closing = true
            animate(dragY, travel, velocityY.coerceAtLeast(0f), tween(motion.ms(180), easing = motion.standard)) { v, _ -> dragY = v }
            currentDismiss()
        } else {
            animate(dragY, 0f, 0f, spring(dampingRatio = 0.92f, stiffness = Spring.StiffnessMedium)) { v, _ -> dragY = v }
        }
    }

    val connection =
        remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    // Sheet sedang turun lalu jari naik: kembalikan sheet dulu sebelum daftar boleh menggulir.
                    if (available.y < 0f && dragY > 0f) {
                        val target = (dragY + available.y).coerceAtLeast(0f)
                        val used = target - dragY
                        dragY = target
                        return Offset(0f, used)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    // Daftar sudah di paling atas dan jari masih turun: sisa gerakan menarik sheet.
                    if (available.y > 0f && source == NestedScrollSource.Drag) {
                        dragY += available.y
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (dragY > 0f) {
                        settle(available.y)
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f * (1f - (dragY / travel).coerceIn(0f, 1f))))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = label,
                role = Role.Button,
                onClick = requestClose,
            ),
    )
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .widthIn(max = 448.dp)
            .fillMaxWidth()
            .heightIn(max = maxSheetHeight)
            .onSizeChanged { sheetHeight = it.height.toFloat() }
            .blockPointerInput()
            .nestedScroll(connection)
            // Seret langsung di bagian yang tidak menggulir (pegangan, judul, area kosong). Harus SEBELUM graphicsLayer
            // supaya koordinat sentuh tidak ikut bergeser bersama sheet.
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta -> dragY = (dragY + delta).coerceAtLeast(0f) },
                onDragStopped = { velocity -> settle(velocity) },
            )
            .graphicsLayer { translationY = dragY },
    ) {
        MvSheetSurface(bottomPadding = bottomInset) { content(requestClose) }
    }
}

/**
 * Mencegah sentuhan di area ini tembus ke lapisan di belakang (z-order Compose = sibling). Cukup menjadi sasaran sentuh
 * (ketukan di area kosong ditelan); gerakan geser SENGAJA tidak dikonsumsi di sini: induk yang mengonsumsi gerakan
 * sebelum melewati ambang geser membuat gulir anak (daftar antrean) dibatalkan, sehingga daftar tidak bisa digulir.
 */
private fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) { detectTapGestures { } }

/**
 * Tepi-ke-tepi dengan ikon bilah status/navigasi mengikuti terang/gelap TEMA aplikasi (bukan sistem). Dipanggil lagi
 * saat mode berubah; [enableEdgeToEdge] aman dipanggil berulang.
 */
@Composable
private fun SystemBarsEffect(isDark: Boolean) {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity, isDark) {
        val transparent = android.graphics.Color.TRANSPARENT
        activity.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(transparent, transparent) { isDark },
            navigationBarStyle = SystemBarStyle.auto(transparent, transparent) { isDark },
        )
        onDispose { }
    }
}

private tailrec fun Context.findActivity(): ComponentActivity? =
    when (this) {
        is ComponentActivity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
