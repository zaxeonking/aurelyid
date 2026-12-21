package com.musicverse.app.ui.player

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import com.musicverse.app.designsystem.mvAnimatedColor
import com.musicverse.app.designsystem.mvPressScale
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.statusBars
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import com.musicverse.app.ui.together.TogetherNoticeLine
import com.musicverse.app.ui.together.rememberTogetherNotice
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import kotlin.math.roundToInt
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvCoverArt
import com.musicverse.app.designsystem.MvMarqueeText
import com.musicverse.app.designsystem.MvDarkScope
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvIconFx
import com.musicverse.app.designsystem.mvIconFx
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.playback.PlaybackHost
import com.musicverse.app.shell.ShellPlayerActions
import com.musicverse.app.shell.ShellPlayerUi
import com.musicverse.app.ui.image.AnimatedCoverStage
import com.musicverse.app.ui.image.CANVAS_SETTLE_MS
import com.musicverse.app.ui.image.CoverAccentSync
import com.musicverse.shared.domain.player.UserAction
import com.musicverse.shared.playerui.SHEET_HANDOFF_AT
import com.musicverse.shared.playerui.CoverBox
import com.musicverse.shared.playerui.FullDragFrame
import com.musicverse.shared.playerui.FullDragRelease
import com.musicverse.shared.playerui.FullSheetDrag
import com.musicverse.shared.playerui.coverFadeAlpha
import com.musicverse.shared.playerui.coverFlight
import com.musicverse.shared.playerui.fullBackdropAlpha
import com.musicverse.shared.playerui.fullBgAlpha
import com.musicverse.shared.playerui.fullItemReveal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.animate
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Indeks tahap kemunculan (23.3, `.fp-item` legacy): header lalu sampul/lirik, judul, seek, kontrol, baris bawah. */
private object Stage {
    const val Header = 0
    const val Art = 1
    const val Title = 2
    const val Seek = 3
    const val Controls = 4
    const val Tools = 5
}

/**
 * Pemutar penuh (PAR-FULL-01..04). Dibungkus [MvDarkScope] oleh pemanggil. Memakai state yang sama dengan mini
 * player (host), jadi keduanya selalu sinkron. Animasi buka/tutup hanya membaca [PlayerSheetState] di fase gambar dan
 * tidak pernah memicu logika audio.
 *
 *  - Seret ke bawah dari mana saja yang tidak dimiliki anak (seek bar, daftar lirik yang menggulir) = lapisan ikut
 *    turun 1:1, lepas melewati proyeksi 0,8 = tutup (keputusan di `FullSheetDrag`, dites). Pembaca sentuhannya
 *    ([fullSheetDragClose]) dipasang shell di pembungkus yang TIDAK ikut bergeser; jika dipasang di dalam lapisan yang
 *    bergeser, selisih jari menyusut sendiri.
 *  - Escape (papan ketik fisik) menutup; fokus awal masuk ke panel.
 *  - Sampul: cahaya aksen dari warna sampul (`MvTheme` sudah memakai aksen dinamis bila diaktifkan).
 *
 * Sampul "terbang" dari kotak sampul mini ke kotaknya di sini (D23-6): kedua kotak diukur di jendela
 * ([PlayerSheetState.miniCover], [PlayerSheetState.fullCover]) dan `coverFlight` menghitung skala + geser tiap bingkai
 * dari progres sheet, jadi ikut seretan jari dan pegas buka/tutup. Tanpa kotak mini (kartu menciut/tersembunyi)
 * sampul memudar masuk seperti elemen lain. Rumus dites; pengukurannya HANYA bisa dinilai di perangkat.
 * Seretan dari area lirik yang sedang bergulir tidak menutup layar (legacy: boleh bila `scrollTop` 0).
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MvFullPlayer(
    host: PlaybackHost,
    player: ShellPlayerUi,
    actions: ShellPlayerActions,
    sheets: PlayerSheets,
    sheet: PlayerSheetState,
    onClose: (velocity: Float) -> Unit,
    /** Permintaan satu kali (lirik melayang): buka panel lirik. Setelah dipakai, [onOpenLyricsHandled] dipanggil. */
    openLyricsRequested: Boolean = false,
    onOpenLyricsHandled: () -> Unit = {},
    onOpenQueue: () -> Unit,
    onShare: () -> Unit,
    /** Menu titik tiga; sementara jatuh ke berbagi sampai menu dipasang. */
    onMore: () -> Unit = onShare,
    /** Menutup pemutar lalu membuka Pengaturan > Equalizer (dipakai sheet "Pengaturan suara"). */
    onOpenEqualizer: () -> Unit = {},
    /** Menekan pil room di atas pemutar: menutup pemutar lalu membuka halaman Together (langsung ke room yang sedang diikuti). */
    onOpenTogether: () -> Unit = {},
    /** Membuka mode ambient (layar penuh gelap: sampul bertab, jam, baterai, jaringan, volume); dipasang di atas semuanya oleh AppRoot. */
    onOpenAmbient: () -> Unit = {},
    /** Lagu aktif ada di Lagu Disukai; hati di sebelah judul terisi. */
    liked: Boolean = false,
    /** Suka / batal suka lagu aktif (Lagu Disukai). */
    onToggleLike: () -> Unit = {},
    /** Menekan nama artis di bawah judul: menutup pemutar dan membuka halaman artis itu (menerima nama asli satu artis). */
    onOpenArtist: (String) -> Unit = {},
    /** Dibagi dengan pembungkus seret-tutup di shell ([fullSheetDragClose]): seek bar melaporkan kotaknya ke sini. */
    gate: FullGestureGate,
    lyrics: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    cover: (@Composable BoxScope.() -> Unit)? = null,
    /** Mode Video (episode podcast / klip resmi): null = tanpa video. Lihat [VideoModeState]. */
    video: VideoModeState? = null,
    /** Sampul diam polos (tanpa pil) untuk latar buram panggung video. */
    videoBackdrop: (@Composable BoxScope.() -> Unit)? = null,
    /** Baris lirik aktif (satu baris tepat di atas seek bar, di mode Audio maupun Video); null = tanpa lirik. */
    videoLyric: MiniLyric? = null,
    /** Klip sampul bergerak (Canvas) lagu aktif; non-null = digelar selebar layar menggantikan sampul persegi. */
    canvasUrl: String? = null,
    /** false (episode podcast): tanpa tombol lirik dan panel lirik tidak bisa dibuka. */
    lyricsEnabled: Boolean = true,
) {
    val c = MvTheme.colors
    // Warna sampul lagu aktif (tidak bergantung pada opsi "aksen ikut sampul" di Tema): dipakai rona latar dan cahaya sampul.
    var coverHex by remember { mutableStateOf<String?>(null) }
    CoverAccentSync(coverUrl = player.coverUrl, enabled = true, onAccent = { coverHex = it })
    val coverTint = animateColorAsState(
        coverHex?.toCoverTint() ?: c.accent,
        if (MvTheme.motion.reduce) snap() else MvTheme.motion.effects(),
        label = "coverTint",
    )
    val snapshot by host.snapshot.collectAsState()
    val queueState = snapshot.queueState
    val sleepEndsAt by host.sleepTimer.endsAtMs.collectAsState()
    // Dipakai oleh kontrol seek/transport dan kontrol shuffle/ulang di dua bagian layout.
    // Deklarasikan di scope composable utama agar tetap tersedia setelah blok transport ditutup.
    val togetherModel = (androidx.compose.ui.platform.LocalContext.current.applicationContext as com.musicverse.app.MusicVerseApp).togetherModel
    val guestLocked by togetherModel.guestLocked.collectAsState()
    val togetherStatus by togetherModel.status.collectAsState()
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }
    var fullLyrics by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openLyricsRequested) {
        if (openLyricsRequested) {
            if (lyricsEnabled) lyricsOpen = true
            onOpenLyricsHandled()
        }
    }
    LaunchedEffect(lyricsEnabled) { if (!lyricsEnabled) lyricsOpen = false }
    // Menu titik tiga "Lyrics source" perlu layar lirik terbuka (pill sumber ada di sana).
    val lyricsEnabledNow by androidx.compose.runtime.rememberUpdatedState(lyricsEnabled)
    androidx.compose.runtime.DisposableEffect(Unit) {
        LyricsSourceUi.showLyrics = { if (lyricsEnabledNow) lyricsOpen = true }
        onDispose { LyricsSourceUi.showLyrics = null }
    }
    // Legacy: `if (!showLyrics) setLyricsFull(false)`.
    LaunchedEffect(lyricsOpen) { if (!lyricsOpen) fullLyrics = false }
    // Panggung video: video dipilih dan panel lirik besar tertutup (lirik besar menggantikan sampul/video).
    val videoStage = video != null && video.wantVideo && !lyricsOpen
    // Video dipilih SAAT pemutar sudah terbuka penuh (ketuk pil Video): sampul penuh (tepi ke tepi) tetap di tempatnya dan
    // melebur langsung ke video, tanpa berganti dulu ke sampul bulat kecil. Dihitung sekali per perubahan pilihan (key = wantVideo),
    // progres dibaca tanpa observasi supaya pemutar penuh tidak ikut rekomposisi tiap frame animasi sheet.
    val wantVideoNow = video?.wantVideo == true
    val swapInPlace = remember(wantVideoNow) { wantVideoNow && Snapshot.withoutReadObservation { sheet.progress } >= SHEET_SETTLED_AT }
    // Panggung video (pemutar ExoPlayer, latar blur, lapisan feather) BARU dipasang saat sheet hampir terbuka. Sebelumnya semuanya
    // dibuat di frame pertama animasi buka (ExoPlayer.build + prepare di thread utama) sehingga animasi tersendat di awal. Sekali
    // terpasang ia bertahan sampai pemutar penuh ditutup, jadi seretan batal / tutup tidak membongkar-pasang ulang video.
    var stageLatched by remember { mutableStateOf(false) }
    LaunchedEffect(videoStage) {
        if (videoStage && !stageLatched) {
            snapshotFlow { sheet.progress }.first { it >= STAGE_LATCH_AT }
            stageLatched = true
        }
    }
    // Sampul -> video: sampul TETAP tampil sampai bingkai video pertama benar-benar sudah tergambar (`frameShown`), baru
    // keduanya bertukar halus. Sebelumnya sampul memudar duluan selagi video masih memuat, jadi sempat kosong lalu video
    // muncul mendadak. Dibaca di fase gambar (graphicsLayer), tanpa rekomposisi per frame.
    val videoReveal =
        animateFloatAsState(
            if (videoStage && stageLatched && video?.frameShown == true) 1f else 0f,
            if (MvTheme.motion.reduce) snap() else tween(480, easing = MvTheme.motion.standard),
            label = "videoReveal",
        )
    // Video sudah menutupi sampul penuh: sampul penuh boleh dilepas (komposisi berubah SEKALI, bukan tiap frame animasi).
    val videoCovered by remember { androidx.compose.runtime.derivedStateOf { videoReveal.value >= 0.995f } }
    // Sampul penuh dipasang selama video belum menutupinya (hanya pada jalur ketuk-di-tempat); pada jalur buka-dengan-video
    // sampul bulat penerbang yang bekerja seperti sebelumnya.
    val flagshipContent = !(videoStage && (!swapInPlace || videoCovered))
    val playerNow = rememberUpdatedState(player)
    // Layar penuh video digambar terpisah (miring) oleh [MvVideoFullscreen] di AppRoot.
    val exitFull: () -> Unit = { fullLyrics = false }
    // Legacy `Collapse` / `transition-[padding] duration-500 ease-[cubic-bezier(0.22,1,0.36,1)]`: satu progres 0..1 yang
    // menggerakkan semuanya (header, kontrol, bar Berikutnya mengecil; lirik membesar). Dibaca di fase layout/gambar saja.
    val fsState = animateFloatAsState(
        if (fullLyrics && lyricsOpen) 1f else 0f,
        if (MvTheme.motion.reduce) snap() else MvTheme.motion.spatial(),
        label = "fullLyricsProgress",
    )
    val fsP: () -> Float = { fsState.value }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val focus = remember { FocusRequester() }
    val closeNow by rememberUpdatedState(onClose)

    // Ganti lagu: sampul geser keluar/masuk. Arah diset sebelum lagu berganti (tombol atau geser sampul);
    // sebab lain (otomatis lanjut, pilih dari antrean) selalu maju. Geseran jari diikuti sampul lewat [coverDragPx].
    val coverScope = rememberCoroutineScope()
    var coverDragPx by remember { mutableFloatStateOf(0f) }
    var coverDragJob by remember { mutableStateOf<Job?>(null) }
    val coverTrackKey = player.title + "\u0000" + player.artist
    // Arah geser sampul ([CoverSlide]) diset oleh aksi Berikutnya/Sebelumnya itu sendiri (lihat rememberShellPlayer), jadi
    // tombol di mini player, tombol di sini, dan geser sampul semuanya searah. Sebelumnya hanya pemutar penuh yang tahu.
    val goNext: () -> Unit = { actions.onNext() }
    val goPrevious: () -> Unit = { actions.onPrevious() }
    // Sampul kecil di baris judul saat lirik terbuka (dan di baris info lirik layar penuh): ikut animasi ganti lagu yang sama dan
    // tetap memutar video/Canvas (sampul besar dilepas begitu lirik terbuka, jadi tanpa ini klipnya berhenti). Memakai sampul
    // diam polos (tanpa pil Audio | Video, yang tidak muat di 48 dp).
    val thumbCover: (@Composable BoxScope.() -> Unit)? =
        (videoBackdrop ?: cover)?.let { still ->
            val slot: @Composable BoxScope.() -> Unit = {
                CoverSwap(coverTrackKey) {
                    still()
                    MovingCoverLayer(
                        video = video,
                        canvasUrl = canvasUrl,
                        isPlaying = { playerNow.value.isPlaying },
                        canvasSettleMs = 0L,
                    )
                }
            }
            slot
        }
    val releaseCover: () -> Unit = {
        coverDragJob?.cancel()
        coverDragJob = coverScope.launch {
            animate(coverDragPx, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = COVER_STIFFNESS)) { v, _ -> coverDragPx = v }
        }
    }

    // Seret ke bawah di panel lirik: daftar lirik menelan seretan lebih dulu, jadi sisa seretan (saat daftar sudah di
    // paling atas) dipakai menurunkan lapisan; dilepas melewati proyeksi 0,8 = tutup ke mini player.
    val lyricsReduce = MvTheme.motion.reduce
    val lyricsCloseConn = remember(sheet, lyricsReduce) {
        object : NestedScrollConnection {
            var active = false
            fun travel(): Float = if (sheet.travelPx > 0f) sheet.travelPx else sheet.fallbackTravelPx.takeIf { it > 0f } ?: 1f

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!active || source != NestedScrollSource.Drag || available.y >= 0f) return Offset.Zero
                // Jari naik lagi saat lapisan masih turun: naikkan lapisan dulu, baru daftar boleh menggulir.
                val t = travel()
                val p = sheet.progress
                val np = (p - available.y / t).coerceAtMost(1f)
                sheet.dragTo(np)
                return Offset(0f, (p - np) * t)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.Drag || available.y <= 0f) return Offset.Zero
                if (!active) {
                    if (sheet.closing || sheet.isAnimating || sheet.progress < 1f) return Offset.Zero
                    active = true
                }
                sheet.dragTo(sheet.progress - available.y / travel())
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!active) return Velocity.Zero
                active = false
                val pv = -available.y / travel()
                if (sheet.progress + pv * 0.18f < com.musicverse.shared.playerui.FULL_CLOSE_PROJECTION) {
                    closeNow(pv)
                } else {
                    sheet.settle(1f, pv, lyricsReduce)
                }
                return available
            }
        }
    }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // Kembali saat panel lirik terbuka = tutup lirik dulu, baru pemutarnya.
    BackHandler(enabled = lyricsOpen) { lyricsOpen = false }
    // Kembali di layar penuh lirik = kembali ke pemutar biasa (terdaftar setelah BackHandler shell, jadi dieksekusi lebih dulu).
    BackHandler(enabled = fullLyrics) { exitFull() }

    // Lirik dibiarkan = kontrol sembunyi sendiri (lirik layar penuh); sentuhan apa pun memunculkannya lagi.
    // Layar penuh yang dibuka manual lewat tombol tetap bertahan. Dimatikan saat TalkBack aktif.
    var touching by remember { mutableStateOf(false) }
    var touchCount by remember { mutableIntStateOf(0) }
    var autoHidden by rememberSaveable { mutableStateOf(false) }
    // Disetel tombol titik tiga di baris info layar penuh saat ia disentuh: sentuhan itu membuka menu dan TIDAK boleh
    // ikut menutup layar penuh lirik (sentuhan lain tetap memunculkan kontrol seperti biasa).
    val keepFullOnTouch = remember { booleanArrayOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(fullLyrics) { if (!fullLyrics) autoHidden = false }
    LaunchedEffect(lyricsOpen, fullLyrics, touching, touchCount) {
        val talkBack = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
        if (lyricsOpen && !fullLyrics && !touching && !talkBack) {
            delay(LYRICS_IDLE_MS)
            autoHidden = true
            fullLyrics = true
        }
    }

    SharedTransitionLayout {
    Box(
        modifier.fillMaxSize().pointerInput(Unit) {
            // Fase Initial dan tidak mengonsumsi: ketuk baris, gulir, dan tombol tetap bekerja.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touching = true
                try {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.changes.any { it.pressed })
                    // Dimunculkan sesudah jari diangkat supaya tata letak tidak bergeser di tengah gestur.
                    if (autoHidden && !keepFullOnTouch[0]) fullLyrics = false
                } finally {
                    keepFullOnTouch[0] = false
                    touching = false
                    touchCount++
                }
            }
        },
    ) {
    // AnimatedVisibility hanya untuk buka/tutup lirik. Pergantian sampul <-> video diatur alpha [flagshipAlpha] (dibaca di fase
    // gambar) dan pemasangan [flagshipContent]: sampul tetap OPAK sampai video hampir penuh, jadi tidak ada celah tembus di tengah
    // peleburan (dulu sampul memudar bersamaan video = latar sempat terlihat = kedip). Kembali ke Audio: sampul langsung opak di bawah video.
    val flagship = !lyricsOpen
    AnimatedVisibility(
        flagship,
        enter = fadeIn(tween(MvTheme.motion.ms(if (wantVideoNow) 160 else 400))),
        exit = fadeOut(tween(MvTheme.motion.ms(250))),
    ) {
        val visScope = this
        if (flagshipContent) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = flagshipAlpha(videoReveal.value) }) {
                FlagshipCover(
                    player.title, cover, videoBackdrop, coverTint.value, sheet, canvasUrl, video,
                    trackKey = coverTrackKey,
                    isPlaying = { playerNow.value.isPlaying },
                    dragX = { coverDragPx },
                    sharedTransitionScope = this@SharedTransitionLayout,
                    visibilityScope = visScope,
                )
            }
        }
    }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .focusRequester(focus)
                .focusable()
                .onKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.Escape) {
                        closeNow(0f)
                        true
                    } else {
                        false
                    }
                }
                // Rona warna sampul dari atas, di semua mode (sampul, lirik, lirik layar penuh); dibaca di fase gambar.
                .drawBehind {
                    // Ikut memudar bersama latar lapisan (legacy: gradient + blur ada DI DALAM `fp-bg` yang memudar).
                    drawRect(
                        Brush.verticalGradient(
                            // Rona sampul lebih terasa di bagian atas layar lirik, lalu larut ke hitam.
                            0f to coverTint.value.copy(alpha = 0.56f),
                            0.48f to coverTint.value.copy(alpha = 0.16f),
                            0.78f to Color.Transparent,
                        ),
                        alpha = fullBgAlpha(sheet.progress),
                    )
                }
                .statusBarsPadding(),
    ) {
      // Isi pemutar: diberi jarak samping; bar "Berikutnya" di bawah sengaja di luar jarak ini supaya menempel.
      Column(
        modifier =
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp)
                .fsPadding(fsP, topFrom = 8.dp, topTo = 0.dp, bottomFrom = 20.dp, bottomTo = 16.dp + navBottom),
      ) {
        // Blok atas (header, sampul/video, judul): latar video buram menutupinya sampai tepi layar.
        Box(Modifier.weight(1f).fillMaxWidth()) {
        if (video != null) {
            val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            androidx.compose.animation.AnimatedVisibility(
                visible = videoStage && stageLatched,
                enter = fadeIn(tween(if (MvTheme.motion.reduce) 0 else 300)),
                exit = fadeOut(tween(if (MvTheme.motion.reduce) 0 else 300)),
                modifier = Modifier.matchParentSize().graphicsLayer { alpha = stageReveal(sheet.progress) * videoReveal.value },
            ) {
                VideoBackdrop(tint = coverTint.value, still = videoBackdrop, bleedTop = statusTop + 8.dp, modifier = Modifier.fillMaxSize())
            }
        }
        Column(Modifier.fillMaxSize()) {
        // Header (chevron, "Sedang diputar", titik tiga) dihapus: titik tiga pindah ke samping tombol suka di baris info.

        // Pil room Listen Together di atas tengah (musik dan video). Berada di alur Column, jadi sampul/video turun sendiri.
        val roomStatus = togetherStatus as? com.musicverse.shared.together.TogetherStatus.InRoom
        androidx.compose.animation.AnimatedVisibility(
            visible = roomStatus != null,
            enter = fadeIn(tween(MvTheme.motion.ms(220))) + androidx.compose.animation.expandVertically(tween(MvTheme.motion.ms(220))),
            exit = fadeOut(tween(MvTheme.motion.ms(160))) + androidx.compose.animation.shrinkVertically(tween(MvTheme.motion.ms(160))),
        ) {
            // Nilai terakhir dipertahankan selama animasi keluar supaya teks tidak kosong sesaat.
            val shown = remember { androidx.compose.runtime.mutableStateOf(roomStatus) }
            if (roomStatus != null) shown.value = roomStatus
            // Pil ikut animasi buka/tutup seperti elemen lain (fpItem, slot Header): memudar + naik tipis mengikuti progres sheet,
            // sudah transparan sebelum kartu menyusut ke mini player. Tanpa ini pil tetap solid dan menempel di atas kartu yang menyusut.
            shown.value?.let { com.musicverse.app.ui.together.TogetherRoomChip(it, modifier = Modifier.fpItem(sheet, Stage.Header), onClick = onOpenTogether) }
        }

        Box(
            Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Sampul <-> lirik: bukan ganti mendadak. Sampul mengecil + memudar sambil lirik naik tipis dari bawah dan
            // memudar masuk serempak; sebaliknya sampul "mekar" kembali dari 0,86.
            // MvTheme.motion itu @Composable; transitionSpec bukan, jadi dibaca di luar.
            val motion = MvTheme.motion
            val lyricsScrimActive = remember { androidx.compose.runtime.mutableStateOf(false) }
            val swapMs = if (MvTheme.motion.reduce) 0 else 420
            val swapDensity = androidx.compose.ui.platform.LocalDensity.current
            AnimatedContent(
                targetState = lyricsOpen,
                // Dipotong di tepi area supaya lirik yang turun tidak menimpa judul dan tombol.
                // Tidak dipotong saat scrim dropdown sumber lirik tampil, supaya redupnya sampai ke tepi layar.
                modifier = Modifier.fillMaxSize().then(if (videoStage || lyricsScrimActive.value) Modifier else Modifier.clipToBounds()),
                transitionSpec = {
                    // Acuan Mochy `PlayerPageTransition`: buka = pegas 0,84 / 290 (mendarat sedikit memantul), tutup = pegas 0,96 / 340.
                    (if (swapMs == 0) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else if (targetState) {
                        (
                            fadeIn(if (swapMs == 0) snap() else motion.effects()) +
                                scaleIn(spring(dampingRatio = 0.84f, stiffness = 290f), initialScale = 0.94f) +
                                slideInVertically(spring(dampingRatio = 0.84f, stiffness = 290f)) { with(swapDensity) { 28.dp.roundToPx() } }
                        ) togetherWith (
                            fadeOut(motion.effects()) +
                                scaleOut(spring(dampingRatio = 0.96f, stiffness = 340f), targetScale = 0.88f)
                        )
                    } else {
                        // Tutup lirik: liriknya turun lurus sambil memudar (tanpa skala), sampul memudar masuk.
                        fadeIn(tween(swapMs, easing = motion.standard)) togetherWith (
                            fadeOut(tween(240, easing = motion.standard)) +
                                slideOutVertically(tween(swapMs, easing = motion.standard)) { it / 4 }
                        )
                    }).using(SizeTransform(clip = false) { _, _ -> snap() })
                },
                label = "coverLyricsSwap",
            ) { showLyrics ->
                // Wajib seukuran penuh: isi "sampul" bisa kosong (mode flagship); tanpa ini ukurannya 0 dan lirik bergeser.
                // Gestur di sampul: geser kiri/kanan = lagu berikutnya/sebelumnya (sampul ikut jari). Tahan lama tidak
                // melakukan apa-apa; menu aksi hanya dari tombol titik tiga.
                val coverGestures =
                    if (showLyrics) {
                        Modifier
                    } else {
                        Modifier
                            .pointerInput(guestLocked, queueState, actions) {
                                var dx = 0f
                                val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        dx = 0f
                                        tracker.resetTracking()
                                        coverDragJob?.cancel()
                                    },
                                    onDragEnd = {
                                        // Lewat setengah lebar atau disentak = pindah lagu.
                                        val limit = size.width / 2f
                                        val speed = tracker.calculateVelocity().x
                                        val fling = 400.dp.toPx()
                                        if (!guestLocked) {
                                            if ((dx < -limit || speed < -fling) && dx < 0f && queueState.hasNext) goNext()
                                            if ((dx > limit || speed > fling) && dx > 0f && queueState.hasPrevious) goPrevious()
                                        }
                                        releaseCover()
                                    },
                                    onDragCancel = { releaseCover() },
                                ) { change, amount ->
                                    tracker.addPosition(change.uptimeMillis, change.position)
                                    dx += amount
                                    val can = !guestLocked && (if (dx < 0f) queueState.hasNext else queueState.hasPrevious)
                                    // Ada lagu tujuan: ikut jari; tidak ada: tertahan (karet).
                                    coverDragPx = dx * (if (can) 1f else 0.3f)
                                }
                            }
                    }
                Box(Modifier.fillMaxSize().then(coverGestures)) {
                    if (showLyrics) {
                        androidx.compose.runtime.CompositionLocalProvider(
                            LocalLyricsImmersive provides fullLyrics,
                            LocalLyricsScrimActive provides lyricsScrimActive,
                        ) {
                            lyrics(Modifier.fillMaxSize().nestedScroll(lyricsCloseConn).fpItem(sheet, Stage.Art))
                        }
                    } else if (videoStage) {
                        // Bukan `!flagship`: `flagship` ikut false begitu lirik dibuka, jadi cabang "sampul" yang sedang KELUAR
                        // ikut menggambar kartu sampul bulat sebagai bayangan pudar di belakang lirik. Syaratnya hanya mode video.
                        CoverWithGlow(
                            title = player.title,
                            cover = cover,
                            sheet = sheet,
                            glow = { coverTint.value },
                            video = video,
                            videoStage = videoStage,
                            stageLatched = stageLatched,
                            videoReveal = videoReveal,
                            inPlace = swapInPlace,
                            canvasUrl = canvasUrl,
                            // Posisi HIDUP mesin audio (bukan tick 250 ms) supaya video tidak salah menilai selisih.
                            positionMs = { (host.livePositionSeconds() * 1000).toLong() },
                            isPlaying = { playerNow.value.isPlaying },
                        )
                    }
                }
            }
        }

        // Baris info memudar + naik 14 px + membesar dari 0,97; tinggi baris (judul 2 baris <-> sampul kecil)
        // memakai spring teredam yang sama keluarga waktunya dengan gerak fullscreen.
        // MvTheme.motion itu @Composable; transitionSpec bukan, jadi dibaca di luar.
        val motion = MvTheme.motion
        val infoDensity = androidx.compose.ui.platform.LocalDensity.current
        AnimatedContent(
            targetState = fullLyrics && lyricsOpen,
            // `fpItem(Stage.Title)` TIDAK di pembungkus ini: sampul kecil di baris ini terbang ke mini player (tidak ikut
            // memudar), jadi hanya bagian teks/tombol yang memakainya.
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            transitionSpec = {
                val enter =
                    if (motion.reduce) {
                        EnterTransition.None
                    } else {
                        fadeIn(motion.effects()) +
                            slideInVertically(motion.spatial()) { with(infoDensity) { 14.dp.roundToPx() } } +
                            scaleIn(motion.spatial(), initialScale = 0.97f)
                    }
                val exit = if (motion.reduce) ExitTransition.None else fadeOut(motion.effects())
                (enter togetherWith exit).using(
                    SizeTransform(clip = false) { _, _ ->
                        if (motion.reduce) snap() else spring(dampingRatio = 0.96f, stiffness = 340f)
                    },
                )
            },
            label = "fullInfoRow",
        ) contentScope@{ full ->
            if (full) {
                FullInfoRow(player = player, cover = thumbCover, coverModifier = Modifier.coverFlightLayer(sheet), restModifier = Modifier.fpItem(sheet, Stage.Title), onExit = exitFull, onMore = onMore, onMoreTouch = { keepFullOnTouch[0] = true }, onOpenArtist = onOpenArtist)
            } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AnimatedVisibility(
                    lyricsOpen,
                    enter = fadeIn(tween(MvTheme.motion.ms(220))) + expandHorizontally(tween(MvTheme.motion.ms(320))),
                    exit = fadeOut(tween(MvTheme.motion.ms(320))) + shrinkHorizontally(tween(MvTheme.motion.ms(320))),
                ) {
                    // Jarak sampul-teks ikut di dalam: tanpa ini judul tertimpa sampul.
                    Box(Modifier.padding(end = 14.dp)) {
                        MvCoverArt(
                            modifier = Modifier
                                .clickable(role = Role.Button) { lyricsOpen = false }
                                // Tutup sheet saat lirik terbuka: sampul kecil ini terbang ke sampul mini player (bukan lenyap).
                                .coverFlightLayer(sheet),
                            size = 48.dp,
                            contentDescription = stringResource(R.string.player_cover, player.title),
                            shape = RoundedCornerShape(8.dp),
                            image = thumbCover,
                        )
                    }
                }
                Column(Modifier.weight(1f).fpItem(sheet, Stage.Title), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    // Baris judul selebar penuh; lencana format ada di bawah seek bar.
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MvMarqueeText(
                            text = player.title,
                            style = MvTheme.type.sectionTitle.copy(color = c.ink, fontSize = 22.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, letterSpacing = 0.em),
                            active = true,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    PlayerArtistLine(
                        artist = player.artist,
                        style = MvTheme.type.rowTitle.copy(color = Color.White.copy(alpha = 0.72f)),
                        onOpenArtist = onOpenArtist,
                    )
                }
                Row(Modifier.fpItem(sheet, Stage.Title), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Dua tombol bulat: suka dan titik tiga (menu trek).
                    Box(Modifier.clip(CircleShape).background(c.veil(0.18f))) {
                        MvIconButton(
                            if (liked) PlayerIcons.HeartFilled else MvIcons.Heart,
                            stringResource(if (liked) R.string.player_unlike else R.string.player_like),
                            onToggleLike,
                            tint = mvAnimatedColor(if (liked) c.accent else c.ink).value,
                            boxSize = 52.dp,
                            iconSize = 24.dp,
                            fx = MvIconFx.Pop,
                        )
                    }
                    Box(Modifier.clip(CircleShape).background(c.veil(0.18f))) {
                        MvIconButton(
                            PlayerIcons.MoreVertical,
                            stringResource(R.string.player_more),
                            onMore,
                            tint = c.ink,
                            boxSize = 52.dp,
                            iconSize = 24.dp,
                            fx = MvIconFx.SpreadVertical,
                        )
                    }
                }
            }
            }
        }

        }
        }

        // Tamu Dengar bareng: putar/jeda, sebelumnya/berikutnya, bar progres, acak, dan ulang dikunci (hanya host yang mengatur).
        FlagshipSeekBar(
            badge = player.audioFormatBadge?.takeIf { !lyricsOpen },
            onBadgeClick = { sheets.streamInfo() },
            positionMs = player.positionMs,
            durationMs = player.durationMs,
            onSeek = actions.onSeek,
            enabled = !guestLocked,
            modifier =
                Modifier
                    .padding(top = 12.dp)
                    .fpItem(sheet, Stage.Seek)
                    .onGloballyPositioned { gate.seek = it.boundsInWindow() },
        )

        // Status kecil di bawah seek bar; tinggi dicadangkan supaya tata letak tidak melompat.
        // Di panggung video baris status dilipat: bar seek + waktu turun mengisi tempatnya.
        // Peringatan Dengar bareng (tidak sinkron + Sinkron lagi, lagu tidak tersedia, koneksi lemah, menyambung ulang) memakai
        // slot ini menggantikan "Memuat/Dijeda"; tinggi dicadangkan 36 dp hanya bila ada tombol. Ikut terlipat di panggung video.
        val togetherNotice = rememberTogetherNotice(togetherModel).takeIf { !videoStage }
        // Muat/jeda sudah terlihat di tombol putar; slot ini hanya muncul untuk peringatan Dengar bareng.
        val statusHeight by animateDpAsState(
            if (togetherNotice != null) 16.dp else 0.dp,
            if (MvTheme.motion.reduce) snap() else spring(dampingRatio = 0.96f, stiffness = 500f),
            label = "statusHeight",
        )
        Box(Modifier.fillMaxWidth().height(statusHeight).fpItem(sheet, Stage.Seek), contentAlignment = Alignment.Center) {
            if (togetherNotice != null) TogetherNoticeLine(togetherNotice)
        }

        FlagshipTransport(
            isPlaying = player.isPlaying,
            isLoading = player.isLoading,
            onPrevious = goPrevious,
            onPlayPause = actions.onPlayPause,
            onNext = goNext,
            canGoPrevious = queueState.hasPrevious || player.positionMs > 3_000L,
            canGoNext = queueState.hasNext,
            locked = guestLocked,
            modifier = Modifier.fsCollapse(fsP, gap = 24.dp).padding(bottom = 16.dp).fpItem(sheet, Stage.Controls),
        )

        // Toast Dengar bareng (jawaban saran, kontrol tamu). Tanpa tampilan; banner status lama sudah dihapus.
        com.musicverse.app.ui.together.TogetherToasts(togetherModel)

        // Kotak lirik terpisah: berada di tengah antara tombol putar (atas) dan dok alat (bawah), punya latar sendiri.
        AnimatedVisibility(
            !lyricsOpen && lyricsEnabled, // mode sampul maupun video: posisi lirik sama
            enter = fadeIn(tween(MvTheme.motion.ms(320))) + expandVertically(tween(MvTheme.motion.ms(320))),
            exit = fadeOut(tween(MvTheme.motion.ms(180))) + shrinkVertically(tween(MvTheme.motion.ms(320))),
        ) {
            val lyricShape = RoundedCornerShape(20.dp)
            Box(
                Modifier
                    .fsCollapse(fsP)
                    .fillMaxWidth()
                    .fpItem(sheet, Stage.Tools)
                    .clip(lyricShape)
                    .background(c.veil(0.08f))
                    .clickable(role = Role.Button) { lyricsOpen = true }
                    .padding(horizontal = 20.dp)
                    .height(52.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (videoLyric != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        MiniLyricStrip(videoLyric, playing = player.isPlaying, fontSize = 17.sp)
                    }
                } else {
                    BasicText(stringResource(R.string.player_no_lyrics_short), style = MvTheme.type.rowTitle.copy(color = Color.White.copy(alpha = 0.55f), fontSize = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

      }

        // Dok alat: kotak sendiri, mentok kanan-kiri layar (tanpa jarak samping). Lirik satu baris dipisah ke kotaknya
        // sendiri di antara tombol putar dan dok ini.
        val cardShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(Modifier.fsCollapse(fsP).fillMaxWidth().fpItem(sheet, Stage.Tools)) {
        Column(Modifier.fillMaxWidth().clip(cardShape).background(c.veil(0.08f)).navigationBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Toolbar utama sengaja ringkas: Antrean, Timer, lalu menu kontrol lainnya.
            MvTransportButton(
                icon = PlayerIcons.ListMusic,
                contentDescription = stringResource(R.string.player_open_queue),
                onClick = onOpenQueue,
                size = PlayerControlSize.Dock,
                fx = MvIconFx.Pop,
            )
            val sleepActive = sleepEndsAt != null || queueState.stopAfterTrack
            MvToggleControl(
                icon = PlayerIcons.AlarmClock,
                label = stringResource(R.string.player_sleep_button),
                stateText = if (sleepActive) stringResource(R.string.player_state_on) else stringResource(R.string.player_state_off),
                active = sleepActive,
                onClick = sheets::sleepTimer,
                size = PlayerControlSize.Dock,
                activeColor = c.accent,
                idleColor = c.ink,
                fx = MvIconFx.Wiggle,
            )
            MvTransportButton(
                icon = PlayerIcons.Menu,
                contentDescription = stringResource(R.string.player_more),
                onClick = { sheets.moreControls(onOpenEqualizer, onOpenAmbient) },
                size = PlayerControlSize.Dock,
                fx = MvIconFx.SpreadVertical,
            )
        }
        }
        }
    }
    // Pil Audio | Video digambar PALING ATAS. Bila ikut di lapisan sampul, ketukannya ditelan area geser sampul di Column.
    // Ukuran kotaknya sama dengan bingkai sampul di [FlagshipCover], jadi posisinya tidak berubah.
    if (video != null) {
        // Pil tetap tampil selama video memuat pada jalur ketuk-di-tempat (segmen Video berputar) dan baru pudar saat bingkai pertama
        // tiba; jadi ketukan Video langsung dijawab, bukan pil lenyap lalu layar diam.
        val pillOn = flagship && !(videoStage && (!swapInPlace || video.frameShown))
        AnimatedVisibility(pillOn, enter = fadeIn(tween(MvTheme.motion.ms(400))), exit = fadeOut(tween(MvTheme.motion.ms(250)))) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(0.56f)) {
                Box(Modifier.fillMaxWidth().fillMaxHeight(0.96f).fpItem(sheet, Stage.Art)) { VideoModePill(video, whileLoading = true) }
            }
        }
    }
    }
    }
}

/** Sampul selebar layar sampai balik bilah status, melebur ke latar buram. Kotaknya tetap persegi agar animasi terbang utuh. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun FlagshipCover(
    title: String,
    cover: (@Composable BoxScope.() -> Unit)?,
    backdrop: (@Composable BoxScope.() -> Unit)?,
    tint: Color,
    sheet: PlayerSheetState,
    canvasUrl: String?,
    video: VideoModeState?,
    trackKey: String,
    isPlaying: () -> Boolean,
    dragX: () -> Float,
    sharedTransitionScope: SharedTransitionScope,
    visibilityScope: AnimatedVisibilityScope,
) {
    Box(Modifier.fillMaxSize()) {
        VideoBackdrop(tint = tint, still = backdrop, bleedTop = 0.dp, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = fullBackdropAlpha(sheet.progress) })
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight(0.56f)) {
            val side = maxOf(maxWidth, maxHeight)
            val fade = Modifier
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val end = 1f - sheet.progress.coerceIn(0f, 1f)
                    drawRect(Brush.verticalGradient(0.72f to Color.Black, 1f to Color.Black.copy(alpha = end)), blendMode = BlendMode.DstIn)
                }
            val shown = backdrop ?: cover
            // Lagu yang sudah tampil saat pemutar dibuka: Canvas-nya langsung jalan (tanpa tunggu menetap) supaya ikut
            // terbang dari mini; lagu yang baru datang lewat ganti lagu menunggu menetap seperti biasa.
            val openedWith = remember { trackKey }
            // Canvas DI DALAM kotak sampul (bukan lapisan lebar terpisah): ia terbang mini <-> penuh bersama sampul, dan
            // saat ganti lagu ikut bergeser bersama sampulnya sendiri (Canvas lama keluar masih bergerak).
            val swapImage: (@Composable BoxScope.() -> Unit)? =
                if (shown == null) {
                    null
                } else {
                    {
                        CoverSwap(trackKey, Modifier.fillMaxSize(), dragX = dragX) {
                            shown()
                            if (canvasUrl != null) {
                                MovingCoverLayer(
                                    video = null,
                                    canvasUrl = canvasUrl,
                                    isPlaying = isPlaying,
                                    canvasSettleMs = if (trackKey == openedWith) 0L else CANVAS_SETTLE_MS,
                                )
                            }
                        }
                    }
                }
            Box(Modifier.fillMaxSize().then(fade), contentAlignment = Alignment.Center) {
                MvCoverArt(
                    // Tanpa sharedElement: elemen bersama digambar di overlay (di luar `fade` + latar buram di atas), jadi
                    // terbang sebagai persegi hitam bersudut tajam yang beda dari tampilan diamnya, lalu "pop" ke lirik.
                    modifier = Modifier
                        .requiredSize(side)
                        .coverFlightLayer(sheet),
                    contentDescription = stringResource(R.string.player_cover, title),
                    shape = androidx.compose.ui.graphics.RectangleShape,
                    // Versi tanpa pil: pil Audio | Video digambar terpisah supaya tidak ikut memudar.
                    image = swapImage,
                )
            }
            // Bayangan tipis supaya ikon bilah status terbaca di sampul terang.
            Box(Modifier.fillMaxWidth().height(96.dp).graphicsLayer { alpha = fullBgAlpha(sheet.progress) }.background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent))))
        }
    }
}

/**
 * Baris info lagu di lirik layar penuh (legacy `fs-row`): sampul kecil, judul, artis, keluar layar penuh, menu. Lirik,
 * seek bar, dan latar tetap elemen yang SAMA dengan mode biasa (tidak dipasang ulang), jadi hanya ukurannya yang beranimasi.
 */
@Composable
private fun FullInfoRow(
    player: ShellPlayerUi,
    cover: (@Composable BoxScope.() -> Unit)?,
    coverModifier: Modifier = Modifier,
    restModifier: Modifier = Modifier,
    onExit: () -> Unit,
    onMore: () -> Unit,
    /** Dipanggil saat jari menyentuh titik tiga (sebelum ketukan selesai); lihat `keepFullOnTouch` di pemanggil. */
    onMoreTouch: () -> Unit,
    onOpenArtist: (String) -> Unit,
) {
    val c = MvTheme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MvCoverArt(
            modifier = Modifier.clickable(role = Role.Button) { onExit() }.then(coverModifier),
            size = 48.dp,
            contentDescription = stringResource(R.string.player_cover, player.title),
            shape = RoundedCornerShape(8.dp),
            image = cover,
        )
        Column(Modifier.weight(1f).then(restModifier), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MvMarqueeText(
                text = player.title,
                style = MvTheme.type.sectionTitle.copy(color = c.ink, fontSize = 18.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, letterSpacing = 0.em),
                active = true,
                modifier = Modifier.fillMaxWidth(),
            )
            PlayerArtistLine(
                artist = player.artist,
                style = MvTheme.type.rowTitle.copy(color = c.accent),
                onOpenArtist = onOpenArtist,
            )
        }
        // Titik tiga bulat, sama dengan baris info pemutar penuh; tombol keluar layar penuh dihapus (ketuk sampul untuk keluar).
        Box(
            Modifier
                .then(restModifier)
                .clip(CircleShape)
                .background(c.veil(0.18f))
                // Fase Initial dan tidak mengonsumsi: hanya menandai sentuhan ini, ketukan tombol tetap berjalan.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        onMoreTouch()
                    }
                },
        ) {
            MvIconButton(PlayerIcons.MoreVertical, stringResource(R.string.player_more), onMore, tint = c.ink, boxSize = 52.dp, iconSize = 24.dp, fx = MvIconFx.SpreadVertical)
        }
    }
}

/**
 * Padanan `Collapse` legacy (`grid-rows-[0fr] -translate-y-2 opacity-0`, 500 ms): tinggi elemen mengecil ke 0 sambil
 * memudar dan naik 8 dp; [gap] ikut mengecil (jarak atas elemen). Dipotong hanya selagi mengecil/tertutup supaya
 * bayangan tombol (glow) tidak terpotong saat terbuka penuh. Progres dibaca di fase layout/gambar, tanpa rekomposisi.
 */
private fun Modifier.fsCollapse(
    progress: () -> Float,
    gap: Dp = 0.dp,
): Modifier =
    this
        .graphicsLayer { clip = progress() > 0.001f }
        .layout { measurable, constraints ->
            val f = progress().coerceIn(0f, 1f)
            val gapPx = gap.roundToPx()
            val p = measurable.measure(constraints.copy(minHeight = 0))
            val h = ((p.height + gapPx) * (1f - f)).roundToInt()
            val lift = (8.dp.roundToPx() * f).roundToInt()
            layout(p.width, h) {
                p.placeWithLayer(0, (gapPx * (1f - f)).roundToInt() - lift) { alpha = 1f - f }
            }
        }

/** Jarak atas/bawah yang beralih mulus antara dua nilai menurut [progress] (legacy `transition-[padding]`). */
private fun Modifier.fsPadding(
    progress: () -> Float,
    topFrom: Dp,
    topTo: Dp,
    bottomFrom: Dp,
    bottomTo: Dp,
): Modifier =
    layout { measurable, constraints ->
        val f = progress().coerceIn(0f, 1f)
        val top = (topFrom.toPx() + (topTo.toPx() - topFrom.toPx()) * f).roundToInt()
        val bottom = (bottomFrom.toPx() + (bottomTo.toPx() - bottomFrom.toPx()) * f).roundToInt()
        val p = measurable.measure(constraints.offset(vertical = -(top + bottom)))
        layout(p.width, p.height + top + bottom) { p.place(0, top) }
    }

/** Lama lirik dibiarkan sebelum kontrol sembunyi sendiri. */
private const val LYRICS_IDLE_MS = 3_500L

/** Progres sheet tempat panggung video mulai dipasang (ExoPlayer dibuat di sini, bukan di frame pertama animasi). */
private const val STAGE_LATCH_AT = 0.72f

/** Progres sheet yang dianggap "terbuka penuh": video yang dipilih sesudahnya = ketuk di tempat (lihat `swapInPlace`). */
private const val SHEET_SETTLED_AT = 0.98f

/**
 * Alpha sampul penuh menurut [r] (`videoReveal`): OPAK sampai video 85% tampak, baru melebur di 15% terakhir. Video yang memudar di
 * ATAS sampul opak tidak meninggalkan celah tembus; di arah sebaliknya (video -> Audio) sampul sudah opak sebelum video lenyap.
 */
private fun flagshipAlpha(r: Float): Float {
    val t = ((r - 0.85f) / 0.15f).coerceIn(0f, 1f)
    return 1f - t * t * (3f - 2f * t)
}

/**
 * Kemunculan panggung video menurut progres sheet: 0 sampai 0,8 (sampul yang terbang), lalu smoothstep ke 1 di ujung
 * buka. Dibaca di fase gambar. Saat ditutup, video memudar duluan dan sampul yang mendarat di mini player.
 */
private fun stageReveal(p: Float): Float {
    val t = ((p - 0.8f) / 0.2f).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Composable
private fun CoverWithGlow(
    title: String,
    cover: (@Composable BoxScope.() -> Unit)?,
    sheet: PlayerSheetState,
    glow: () -> Color,
    video: VideoModeState?,
    videoStage: Boolean,
    stageLatched: Boolean,
    videoReveal: androidx.compose.runtime.State<Float>,
    inPlace: Boolean,
    canvasUrl: String?,
    positionMs: () -> Long,
    isPlaying: () -> Boolean,
) {
    val description = stringResource(R.string.player_cover, title)
    // Panggung canvas lebar sudah menampilkan bingkai pertamanya = ia mengambil alih dari sampul terbang.
    var canvasShown by remember(canvasUrl) { mutableStateOf(false) }
    val flightMoving = !(videoStage && stageLatched) && !(canvasUrl != null && !videoStage && canvasShown)
    val flyingCover: (@Composable BoxScope.() -> Unit)? =
        cover?.let { still ->
            val slot: @Composable BoxScope.() -> Unit = {
                androidx.compose.runtime.CompositionLocalProvider(LocalFlightMotion provides flightMoving) { still() }
            }
            slot
        }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Cahaya muncul bertahap bersama elemen lain; sampulnya sendiri terbang (tidak ikut pudar/naik `fpItem`).
        Box(
            Modifier
                .fillMaxSize()
                .fpItem(sheet, Stage.Art)
                .drawBehind {
                    // Cahaya lembut dari aksen di belakang sampul (legacy useCoverGlow memakai warna sampul; di sini
                    // aksen dinamis tema, yang sudah diturunkan dari sampul oleh Fase 19).
                    drawCircle(
                        brush = Brush.radialGradient(listOf(glow().copy(alpha = 0.28f * (if (inPlace) videoReveal.value else 1f)), Color.Transparent), center, size.minDimension * 0.62f),
                        radius = size.minDimension * 0.62f,
                    )
                },
        )
        // Kotak penuh lebar dengan sampul persegi terbesar di tengahnya (sampul harus persegi: skala terbang seragam).
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // Mode Video: sampul persegi memudar, diganti bingkai video selebar layar (melewati jarak samping).
            MvCoverArt(
                // Selama sheet bergerak sampul persegi TETAP terlihat dan terbang mini <-> penuh (di mode Video juga); video baru
                // menggantikannya di ujung buka (lihat [stageReveal]). Dulu sampul disembunyikan di mode Video, jadi tidak ada
                // elemen yang menyambung mini ke penuh dan panggung video hanya ikut tergeser kaku bersama sheet.
                modifier = Modifier
                    .graphicsLayer {
                        // Sampul memudar HANYA setelah video siap (videoReveal), sambil sedikit membesar seperti "terangkat" ke video.
                        val r = videoReveal.value
                        // Ketuk-di-tempat: sampul penuh yang sudah ada yang bekerja; sampul bulat ini hanya muncul saat sheet ditutup
                        // dari mode Video (terbang ke mini player), tidak muncul mendadak di atas sampul penuh.
                        alpha =
                            if (inPlace) {
                                (1f - stageReveal(sheet.progress)) * r
                            } else if (videoStage && !stageLatched) {
                                1f
                            } else {
                                // Sampul tetap OPAK di bawah video yang memudar masuk (sama seperti jalur ketuk-di-tempat), baru
                                // melebur di akhir. Dulu sampul dan video sama-sama setengah tembus di tengah peleburan: tampak
                                // dobel (sampul + video bertumpuk) dan latar terlihat.
                                flagshipAlpha(stageReveal(sheet.progress) * r)
                            }
                    }
                    .coverFlightLayer(sheet),
                contentDescription = description,
                shape = RoundedCornerShape(20.dp),
                image = flyingCover,
            )
            // Sampul bergerak (Canvas): klip selebar layar, tinggi penuh blok sampul (dipangkas tengah), tanpa sudut membulat.
            // Dibuang saat mode Video dipilih supaya hanya satu pemutar video yang berjalan.
            if (canvasUrl != null && !videoStage) {
                Box(Modifier.fillMaxHeight().bleedHorizontal(FullPlayerSidePadding).fpItem(sheet, Stage.Art)) {
                    AnimatedCoverStage(canvasUrl, Modifier.fillMaxSize(), isPlaying = isPlaying, onFirstFrame = { canvasShown = true })
                    if (video != null) VideoModePill(video)
                }
            }
            if (video != null) {
                AnimatedVisibility(
                    visible = videoStage && stageLatched,
                    // Masuk diatur [videoReveal] (menunggu bingkai pertama); keluar tetap memudar supaya video tidak lenyap mendadak.
                    enter = androidx.compose.animation.EnterTransition.None,
                    exit = fadeOut(tween(if (MvTheme.motion.reduce) 0 else 250)),
                    modifier =
                        Modifier.graphicsLayer {
                            val r = videoReveal.value
                            val a = stageReveal(sheet.progress) * r
                            // Selama menunggu bingkai pertama (r < 1) lapisan JANGAN persis alpha 0: simpul beralpha 0 tidak digambar,
                            // jadi TextureView di dalamnya tidak pernah mendapat surface dan video tidak pernah tampil. 2% tak terlihat
                            // (tekstur masih kosong) tetapi cukup supaya view tetap digambar.
                            alpha = if (r < 0.999f) maxOf(a, 0.02f) else a
                            // Video tumbuh halus dari 96% ke ukuran penuh saat menggantikan sampul.
                            val sc = 0.96f + 0.04f * r
                            scaleX = sc
                            scaleY = sc
                        },
                ) {
                    VideoStageFrame(video, positionMs, isPlaying, Modifier.fillMaxSize())
                }
            }
        }
    }
}

/**
 * Mengukur kotak sampul penuh (di jendela, pada lapisan tanpa geseran) lalu menggeser + menskalakannya di fase gambar
 * sesuai `coverFlight`. Pengukuran ditaruh SEBELUM `graphicsLayer` supaya tidak ikut transformasi terbang.
 */
private fun Modifier.coverFlightLayer(sheet: PlayerSheetState): Modifier =
    onGloballyPositioned { sheet.fullCover = Rect(it.positionInWindow(), Size(it.size.width.toFloat(), it.size.height.toFloat())).translate(0f, -sheet.layerOffsetY()) }
        .graphicsLayer {
            val p = sheet.progress
            // Progres 0 = sampul kartu mini asli yang tampil: sampul terbang disembunyikan supaya tidak dobel.
            if (p <= SHEET_HANDOFF_AT) {
                alpha = 0f
                return@graphicsLayer
            }
            val mini = sheet.miniCover
            val full = sheet.fullCover
            if (mini == null || full == null || full.width <= 0f || mini.width <= 0f) {
                alpha = coverFadeAlpha(p, hasOrigin = false)
                return@graphicsLayer
            }
            val f =
                coverFlight(
                    p,
                    CoverBox(mini.left, mini.top, mini.width),
                    CoverBox(full.left, full.top, full.width),
                    sheet.layerOffsetY(),
                )
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = f.scale
            scaleY = f.scale
            translationX = f.dx
            translationY = f.dy
        }

/** Kemunculan bertahap tiap elemen (`.fp-item`): dibaca di fase gambar, tanpa rekomposisi. */
private fun Modifier.fpItem(
    sheet: PlayerSheetState,
    index: Int,
): Modifier =
    graphicsLayer {
        val r = fullItemReveal(sheet.progress, index)
        alpha = r.t
        translationY = r.offsetY * density
    }

/** Area yang tidak membajak seretan tutup: seek bar. */
@Stable
class FullGestureGate {
    var seek: Rect? = null

    fun excludes(windowPosition: Offset): Boolean = seek?.contains(windowPosition) == true
}

/**
 * Seret ke bawah untuk menutup lapisan. Berjalan di fase Main setelah anak: seek bar / daftar yang menggulir yang
 * sudah mengonsumsi perubahan membuat gestur ini mundur sendiri (padanan `blocked()` legacy). Setelah diklaim,
 * perubahan dikonsumsi supaya klik anak tidak menyusul.
 */
@Composable
fun Modifier.fullSheetDragClose(
    sheet: PlayerSheetState,
    density: Float,
    gate: FullGestureGate,
    onHaptic: () -> Unit,
    onClose: (Float) -> Unit,
    onStay: (Float) -> Unit,
): Modifier {
    val origin = remember { arrayOf(Offset.Zero) }
    val closeNow by rememberUpdatedState(onClose)
    val stayNow by rememberUpdatedState(onStay)
    val hapticNow by rememberUpdatedState(onHaptic)
    return this
        .onGloballyPositioned { origin[0] = it.positionInWindow() }
        .pointerInput(density) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val travelDp = (if (sheet.travelPx > 0f) sheet.travelPx else size.height * 0.88f) / density
                val g = FullSheetDrag(travelDp)
                g.down(
                    down.position.x / density,
                    down.position.y / density,
                    down.uptimeMillis,
                    blocked = gate.excludes(origin[0] + down.position),
                    // Selama transisi belum selesai (belum penuh), seret-tutup ditolak untuk seluruh sentuhan ini.
                    closing = sheet.closing || sheet.held || sheet.isAnimating || sheet.progress < 1f,
                )
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed && !g.isDragging) return@awaitEachGesture
                        if (change.changedToUpIgnoreConsumed()) {
                            val r = g.up(change.uptimeMillis, cancelled = false)
                            if (r !is FullDragRelease.None) change.consume()
                            when (r) {
                                is FullDragRelease.Close -> closeNow(r.velocity)
                                is FullDragRelease.Stay -> stayNow(r.velocity)
                                FullDragRelease.None -> Unit
                            }
                            break
                        }
                        val f =
                            g.move(
                                change.position.x / density,
                                change.position.y / density,
                                change.uptimeMillis,
                                currentProgress = sheet.progress,
                                contentAtTop = true,
                            )
                        when (f) {
                            is FullDragFrame.Drag -> {
                                change.consume()
                                sheet.dragTo(f.progress)
                                if (f.haptic) hapticNow()
                            }
                            FullDragFrame.Abandon -> return@awaitEachGesture
                            FullDragFrame.None -> Unit
                        }
                    }
                } catch (e: CancellationException) {
                    when (val r = g.up(down.uptimeMillis, cancelled = true)) {
                        is FullDragRelease.Stay -> stayNow(r.velocity)
                        else -> Unit
                    }
                    throw e
                }
            }
        }
}

/** `#RRGGBB` dari [com.musicverse.shared.theme.CoverAccent] ke [Color]; null bila bentuknya tak dikenali. */
private fun String.toCoverTint(): Color? = runCatching { Color(0xFF000000.toInt() or removePrefix("#").toInt(16)) }.getOrNull()
