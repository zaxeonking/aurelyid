package com.musicverse.app.ui.home

import com.musicverse.app.designsystem.mvPressScale
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.musicverse.app.R
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.unit.lerp
import com.musicverse.app.designsystem.Bloub
import com.musicverse.app.designsystem.BloubMood
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvSlidersButton
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.app.designsystem.mvClickable
import com.musicverse.app.designsystem.mvFocusRing
import com.musicverse.app.shell.ShellIcons
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.NavFeatures
import com.musicverse.shared.navigation.SearchView
import com.musicverse.shared.navigation.SettingsSection

/**
 * Kepala Beranda (legacy `HomeHeader.tsx`): avatar (membuka laci menu), sapaan kecil di atas nama aplikasi, tombol
 * sleep timer dan lonceng; di bawahnya kolom cari kapsul (pintu ke tab Jelajah) dan tombol filter bulat.
 *
 * Dengan sengaja BELUM: sleep timer ([onSleepTimer] null = tombol disembunyikan, D21-17; lembarnya milik Fase 23),
 * isi lonceng (pembaruan aplikasi/"Fitur baru" = Fase 24, jadi hanya "Tidak ada notifikasi baru" dan tanpa titik),
 * serta `focus`/mode `track|artist` pada `/search` (D21-16: [AppRoute.Search] belum membawanya; 21.5).
 */
/** Kepala Beranda dipecah dua supaya kolom cari bisa jadi `stickyHeader` sendiri: [Top] = avatar/sapaan/ikon, [Search] = kolom cari. */
enum class HomeHeaderPart { All, Top, Search }

@Composable
fun HomeHeader(
    greeting: String,
    features: NavFeatures,
    currentRoute: AppRoute,
    onNavigate: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    timerActive: Boolean = false,
    onSleepTimer: (() -> Unit)? = null,
    onTutorial: (() -> Unit)? = null,
    part: HomeHeaderPart = HomeHeaderPart.All,
    /** Hanya [HomeHeaderPart.Search]: kolom cari sudah menempel di tepi atas layar (melebar ke kanan, tombol filter menciut). */
    stuck: Boolean = false,
    /** Akun yang sedang masuk: foto menggantikan ikon avatar dan nama bergantian dengan sapaan (animasi ketik). */
    profile: com.musicverse.app.ui.image.AccountProfileUi? = null,
) {
    val c = MvTheme.colors
    var drawer by remember { mutableStateOf(false) }
    // Avatar Beranda baru disembunyikan setelah foto di laci sudah tampil penuh, dan dimunculkan lagi SEBELUM laci hilang:
    // foto laci memudar di atas avatar yang sama (tempat + ukuran persis sama), jadi tidak ada kedip kosong atau gambar dobel.
    var drawerPhotoShown by remember { mutableStateOf(false) }
    var avatarRect by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var bell by remember { mutableStateOf(false) }
    // Menempel: tanpa latar (kolom cari melayang di atas isi) dan jarak atas/bawah merapat, semuanya beranimasi.
    val stuckTop by animateDpAsState(if (stuck) 12.dp else 16.dp, if (MvTheme.motion.reduce) snap() else spring(dampingRatio = 0.92f, stiffness = 420f), label = "searchTop")
    val stuckBottom by animateDpAsState(if (stuck) 8.dp else 0.dp, if (MvTheme.motion.reduce) snap() else spring(dampingRatio = 0.92f, stiffness = 420f), label = "searchBottom")
    val columnModifier =
        if (part == HomeHeaderPart.Search) {
            Modifier.fillMaxWidth().then(modifier).padding(top = stuckTop.coerceAtLeast(0.dp), bottom = stuckBottom.coerceAtLeast(0.dp)) // pegas bisa melewati 0; padding negatif = crash
        } else {
            modifier.fillMaxWidth()
        }
    Column(columnModifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (part != HomeHeaderPart.Search) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
            val avatarSource = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .size(maxOf(44.dp, MvTheme.dims.touch))
                    // Saat laci terbuka, fotonya "pindah" ke panel (satu foto yang sama, ukuran + tempat sama): avatar Beranda disembunyikan.
                    .graphicsLayer { alpha = if (drawer && drawerPhotoShown) 0f else 1f }
                    // Koordinat LAYAR (bukan root): jendela dialog laci punya titik nol sendiri, jadi keduanya harus diukur di sistem yang sama.
                    .onGloballyPositioned { avatarRect = androidx.compose.ui.geometry.Rect(it.positionOnScreen(), it.size.toSize()) }
                    .mvPressScale(avatarSource, pressedScale = 0.92f)
                    .clip(MvTheme.shapes.control)
                    .mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.control)
                    .border(1.dp, c.veil(0.10f), MvTheme.shapes.control)
                    .mvFocusRing(avatarSource, MvTheme.shapes.control)
                    .mvClickable(avatarSource, true) { drawer = true },
                contentAlignment = Alignment.Center,
            ) {
                if (profile != null) {
                    com.musicverse.app.ui.image.ProfileAvatar(
                        photoUrl = profile.photoUrl,
                        name = profile.name,
                        size = maxOf(44.dp, MvTheme.dims.touch),
                        description = stringResource(R.string.home_open_menu),
                        localUri = profile.localAvatar,
                        shape = MvTheme.shapes.control,
                    )
                } else {
                    MvIcon(HomeIcons.UserRound, stringResource(R.string.home_open_menu), size = MvTheme.dims.iconLarge)
                }
            }
            }
            Column(Modifier.weight(1f)) {
                val greetingStyle = MvTheme.type.caption.copy(fontSize = 12.5.sp, color = c.inkMuted)
                if (profile != null && !profile.loading) {
                    val texts = remember(greeting, profile.name) { listOf(greeting, profile.name) }
                    AlternatingTypeText(texts, greetingStyle)
                } else {
                    BasicText(greeting, style = greetingStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // Nama aplikasi dibuat mandiri; maskot Bloub ditempatkan setelah kolom nama di sisi kanan header.
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        stringResource(R.string.app_name),
                        style = MvTheme.type.sectionTitle.copy(fontSize = 22.4.sp, lineHeight = 1.em, color = c.ink),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
            // Maskot utama tetap memakai Bloub asli, dipisah dari judul agar header lebih rapi.
            // Urutan visual: avatar + nama, maskot, lonceng, pengaturan.
            Box(
                Modifier.size(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                Bloub(
                    BloubMood.Idle,
                    size = 36.dp,
                    eye = c.bg,
                    playful = true,
                    contentDescription = stringResource(R.string.app_name),
                )
            }
            Box {
                MvIconButton(
                    icon = HomeIcons.Bell,
                    contentDescription = stringResource(R.string.home_notifications),
                    onClick = {
                        bell = !bell
                    },
                    tint = c.ink,
                )
                HomePopover(open = bell, onClose = { bell = false }, label = stringResource(R.string.home_notifications)) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Bloub(BloubMood.Idle, size = 44.dp, eye = c.card, playful = true)
                        BasicText(
                            stringResource(R.string.home_notifications_empty),
                            style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                        )
                    }
                }
            }

        }
    }
    if (drawer) {
        HomeMenuDrawer(features = features, current = currentRoute, anchor = avatarRect, onNavigate = onNavigate, onTutorial = onTutorial, onPhotoShown = { drawerPhotoShown = it }, onClose = { drawer = false; drawerPhotoShown = false })
    }
}

/**
 * Kartu kecil di bawah tombol (legacy `Popover`): lebar 288 dp, membesar dari pojok kanan-atas (200 ms, pegas),
 * ketuk di luar menutup. Ketukan di luar DITELAN popup, jadi mengetuk tombol pemicu hanya menutup (tidak membuka lagi).
 */
@Composable
private fun HomePopover(
    open: Boolean,
    onClose: () -> Unit,
    label: String,
    content: @Composable () -> Unit,
) {
    if (!open) return
    val c = MvTheme.colors
    val shape = MvTheme.shapes.card
    val motion = MvTheme.motion
    val progress = remember { Animatable(0f) }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        com.musicverse.app.designsystem.awaitFirstDraw()
        launch { fade.animateTo(1f, tween(motion.ms(120))) }
        progress.animateTo(1f, if (motion.reduce) tween(0) else com.musicverse.app.designsystem.MochyMotion.snappy())
    }
    Popup(
        alignment = Alignment.TopEnd,
        offset = IntOffset(0, 8),
        onDismissRequest = onClose,
        properties = PopupProperties(focusable = true),
    ) {
        Box(
            Modifier.graphicsLayer {
                val s = 0.85f + 0.15f * progress.value
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(1f, 0f)
                alpha = fade.value.coerceIn(0.01f, 1f)
            },
        ) {
            Column(
                Modifier
                    .width(288.dp)
                    .shadow(24.dp, shape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))
                    .clip(shape)
                    .mvSurface(MvSurfaceRole.Raised, shape, floating = true, overlay = true)
                    .border(1.dp, c.line, shape)
                    .padding(8.dp)
                    .semantics { contentDescription = label },
            ) { content() }
        }
    }
}

private data class DrawerItem(val route: AppRoute, val icon: ImageVector, val label: Int, val needsDownloads: Boolean = false, val needsSettings: Boolean = false, val section: Int? = null)

private val DrawerItems =
    listOf(
        // Beranda, Pustaka, dan Unduhan TIDAK diulang di sini: sudah ada di navbar bawah.
        DrawerItem(AppRoute.Browse, ShellIcons.ListMusic, R.string.nav_browse, section = R.string.drawer_section_main),
        DrawerItem(AppRoute.Podcasts, HomeIcons.Mic, R.string.nav_podcasts),
        DrawerItem(AppRoute.History, ShellIcons.History, R.string.nav_history),
        DrawerItem(AppRoute.Recap, ShellIcons.Chart, R.string.nav_recap),
        DrawerItem(AppRoute.Settings(SettingsSection.Equalizer), HomeIcons.AudioLines, R.string.drawer_equalizer, needsSettings = true, section = R.string.drawer_section_more),
        DrawerItem(AppRoute.Settings(SettingsSection.Theme), ShellIcons.Palette, R.string.nav_theme, needsSettings = true),
        DrawerItem(AppRoute.Settings(), ShellIcons.Settings, R.string.nav_settings, needsSettings = true),
    )

private const val RAIL_WIDTH_DP = 68
private const val PANEL_MAX_WIDTH_DP = 300
private const val PANEL_PAD_V_DP = 10
private const val PROFILE_ROW_DP = 56
private const val NAV_GAP_DP = 14
private const val NOTCH_OUT_DP = 4
private const val NOTCH_RADIUS_DP = 17

// Kaca gelap NETRAL: tidak ikut warna tema (tema hanya mewarnai ikon/teks butir aktif), teks selalu terang supaya terbaca di mode terang juga.
// Laci/rail profil IKUT TEMA (29 Nov 2026): dulu dipatok kaca gelap #0D0D11 + teks putih di semua tema.
// Kaca = kartu tema, teks = tinta tema, kilau/garis = veil tema (putih di tema gelap, hitam di tema terang), tepi = aksen.
private val GlassBase: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = MvTheme.colors.card
private val GlassInk: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = MvTheme.colors.ink
private val GlassInkMuted: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = MvTheme.colors.inkMuted
private val GlassInkFaint: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = MvTheme.colors.inkFaint

/** Bentuk kapsul sorotan/baris: bulat penuh saat rail, sudut 16 dp saat panel lebar (animasi mengikuti [expand]). */
private class DrawerHlShape(val expand: () -> Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline {
        val r = androidx.compose.ui.util.lerp(size.height / 2f, with(density) { 16.dp.toPx() }, expand().coerceIn(0f, 1f))
        return androidx.compose.ui.graphics.Outline.Rounded(
            androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, androidx.compose.ui.geometry.CornerRadius(r, r)),
        )
    }
}

/**
 * Bentuk panel laci: persegi membulat dengan LEKUKAN setengah lingkaran di tepi kanan, sejajar baris profil.
 * Tombol bulat putih (lebarkan/ciutkan) duduk di lekukan itu, jadi menyatu dengan panel dan tidak menimpa ikon.
 * Lekukan membesar bersama kemunculan tombol ([progress]).
 */
private class DrawerPanelShape(val progress: () -> Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline {
        val corner = with(density) { 30.dp.toPx() }
        val body =
            androidx.compose.ui.graphics.Path().apply {
                addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, androidx.compose.ui.geometry.CornerRadius(corner, corner)))
            }
        val k = ((progress() - 0.3f) / 0.5f).coerceIn(0f, 1f)
        if (k <= 0f) return androidx.compose.ui.graphics.Outline.Generic(body)
        val r = with(density) { NOTCH_RADIUS_DP.dp.toPx() } * k
        val cx = size.width + with(density) { NOTCH_OUT_DP.dp.toPx() }
        val cy = with(density) { (PANEL_PAD_V_DP + PROFILE_ROW_DP / 2).dp.toPx() }
        val hole =
            androidx.compose.ui.graphics.Path().apply {
                addOval(androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset(cx, cy), r))
            }
        val out = androidx.compose.ui.graphics.Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, body, hole)
        return androidx.compose.ui.graphics.Outline.Generic(out)
    }
}

/**
 * Menggeser isi baris supaya pusat ikon/foto TEPAT di tengah lebar baris saat rail, lalu kembali ke posisi awal
 * ([iconCenter] dari tepi kiri area isi) saat panel melebar. Jadi ikon tetap di tengah berapa pun lebar rail.
 */
private fun Modifier.railCenter(expand: () -> Float, iconCenter: androidx.compose.ui.unit.Dp): Modifier =
    this.layout { measurable, cons ->
        val p = measurable.measure(cons)
        layout(p.width, p.height) {
            val shift = (1f - expand().coerceIn(0f, 1f)) * (p.width / 2f - iconCenter.toPx())
            p.place(shift.toInt(), 0)
        }
    }

/**
 * Efek blur di belakang jendela dialog (Android 12+): layar di belakang laci diburamkan, jadi panel kaca terlihat
 * seperti kaca buram sungguhan. Mengembalikan fungsi pengatur kekuatan blur (0..1), atau null bila tidak didukung /
 * dimatikan sistem: panel lalu memakai latar lebih pekat. Jendela laci TIDAK menutupi navbar, jadi navbar tidak ikut diburamkan.
 */
@Suppress("NewApi")
@Composable
private fun rememberDrawerWindowBlur(): ((Float) -> Unit)? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return null
    val wm = view.context.getSystemService(WindowManager::class.java) ?: return null
    if (!wm.isCrossWindowBlurEnabled) return null
    val maxPx = with(LocalDensity.current) { 26.dp.toPx() }.toInt()
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        onDispose { }
    }
    return remember(window) {
        { f: Float ->
            val attrs = window.attributes
            attrs.blurBehindRadius = (maxPx * f).toInt()
            window.attributes = attrs
        }
    }
}

/**
 * Laci menu profil, gaya "Glassy Sidebar" (referensi): panel kaca MELAYANG yang TURUN dari avatar profil di Beranda
 * (tinggi tumbuh ke bawah dengan pegas, menyusut balik ke avatar saat ditutup) dan berhenti dengan jarak di atas navbar.
 * Muncul pertama kali sebagai RAIL mini (ikon saja); melebar penuh lewat tombol bulat putih di tepi atau geser ke kanan,
 * menciut lagi lewat tombol / geser ke kiri (geser ke kiri saat sudah rail = tutup).
 * Susunan: akun di atas (foto + nama + email) -> label MENU -> butir menu -> garis -> butir lanjutan -> Tutorial ->
 * logo + nama MusicVerse di dasar. Layar di belakang digelapkan (+ blur Android 12+) KECUALI navbar: jendela laci hanya
 * setinggi layar di atas navbar. Ketuk area gelap = tutup. Pil kaca sorotan meluncur ke butir di bawah jari seperti sebelumnya.
 */
@Suppress("NewApi")
@Composable
private fun HomeMenuDrawer(
    features: NavFeatures,
    current: AppRoute,
    anchor: androidx.compose.ui.geometry.Rect,
    onNavigate: (AppRoute) -> Unit,
    onTutorial: (() -> Unit)?,
    onPhotoShown: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val c = MvTheme.colors
    val motion = MvTheme.motion
    val density = LocalDensity.current
    val anchorPx = remember { anchor }
    // Titik nol jendela dialog di layar (diukur sendiri): posisi panel = posisi avatar di layar - titik nol ini.
    var dialogOrigin by remember { mutableStateOf(Offset.Zero) }

    // Jendela laci berhenti di atas navbar (navbar tetap terang dan tidak diburamkan).
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val navInsetPx = WindowInsets.navigationBars.getBottom(density)
    val windowH =
        remember {
            val wm = ctx.getSystemService(WindowManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) wm.currentWindowMetrics.bounds.height() else ctx.resources.displayMetrics.heightPixels
        }
    val reservePx = with(density) { maxOf(8.dp.roundToPx(), navInsetPx) + 56.dp.roundToPx() + NAV_GAP_DP.dp.roundToPx() }
    val dialogH = (windowH - reservePx).coerceAtLeast(with(density) { 320.dp.roundToPx() })

    // Posisi panel: rail sejajar avatar Beranda (foto profil di panel tepat menimpa avatar), tumbuh ke bawah.
    val railW = RAIL_WIDTH_DP.dp
    // Foto di panel harus menimpa avatar Beranda di TEMPAT YANG SAMA: kiri-atas foto = kiri-atas avatar (tanpa clamp).
    // Ukuran foto = ukuran avatar Beranda yang TERUKUR (px -> dp kepadatan tema); cadangan: rumus yang sama dengan avatar.
    val avatarSizeDp = if (anchorPx.width > 0f) with(density) { anchorPx.width.toDp() } else maxOf(44.dp, MvTheme.dims.touch)
    val avatarPadDp = ((railW - 20.dp - avatarSizeDp) / 2).coerceAtLeast(0.dp)
    val leftPx = anchorPx.left - dialogOrigin.x - with(density) { (10.dp + avatarPadDp).toPx() }
    val topPx = anchorPx.top - dialogOrigin.y - with(density) { (PANEL_PAD_V_DP.dp + (PROFILE_ROW_DP.dp - avatarSizeDp) / 2).toPx() }
    val leftDp = with(density) { leftPx.toDp() }
    val topDp = with(density) { topPx.toDp() }
    // Lebar layar dalam dp TERSKALA tema (kepadatan tema = kepadatan asli x faktor ukuran UI), bukan screenWidthDp mentah.
    val screenW = (LocalConfiguration.current.screenWidthDp * ctx.resources.displayMetrics.density / density.density).dp
    val expandedW = minOf(PANEL_MAX_WIDTH_DP.dp, screenW - leftDp - 24.dp).coerceAtLeast(railW)

    // Progres turun (0 = menyatu di avatar, 1 = terbuka). Isi sudah tersusun sebelum animasi mulai.
    val progress = remember { Animatable(0f) }
    val drawerScope = androidx.compose.runtime.rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        com.musicverse.app.designsystem.awaitFirstDraw()
        if (motion.reduce) progress.snapTo(1f) else progress.animateTo(1f, com.musicverse.app.designsystem.MochyMotion.sheet())
    }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            drawerScope.launch {
                if (motion.reduce) progress.snapTo(0f) else progress.animateTo(0f, spring(dampingRatio = 1f, stiffness = 420f))
                onClose()
            }
        }
    }

    // Mode: MULAI sebagai rail mini (collapsed). expand: 0 = rail, 1 = penuh.
    var collapsed by remember { mutableStateOf(true) }
    val expand = remember { Animatable(0f) }
    LaunchedEffect(collapsed) {
        val target = if (collapsed) 0f else 1f
        if (motion.reduce) expand.snapTo(target) else expand.animateTo(target, spring(dampingRatio = 0.86f, stiffness = 320f))
    }
    val panelWidthPx: () -> Int = { with(density) { androidx.compose.ui.unit.lerp(railW, expandedW, expand.value).roundToPx() } }
    val expandNow: () -> Float = remember { { expand.value } }
    val panelShape = remember { DrawerPanelShape { progress.value } }

    // Geser kanan = lebarkan; geser kiri = ciutkan, dan bila sudah rail = tutup.
    val onSwipe: (Int) -> Unit = { dir ->
        if (dir > 0) collapsed = false else if (!collapsed) collapsed = true else close()
    }
    var dragX by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val swipeThresholdPx = with(density) { 48.dp.toPx() }
    val dragState = androidx.compose.foundation.gestures.rememberDraggableState { delta -> dragX += delta }

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Jendela Dialog memasang kepadatan layar ASLI sendiri (menimpa kepadatan tema = asli x faktor ukuran UI), sehingga
        // semua dp di dalamnya lebih kecil dari di Beranda (foto 88 px vs 99 px) dan posisinya menyusut. Pasang lagi kepadatan
        // tema supaya foto panel = avatar Beranda (ukuran + tempat sama) dan seluruh laci mengikuti ukuran UI.
        CompositionLocalProvider(LocalDensity provides density) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        androidx.compose.runtime.SideEffect {
            dialogWindow?.let {
                // Animasi jendela bawaan dialog (geser/skala ~150 ms) menggeser foto laci sampai ~14 px saat buka dan ~11 px saat
                // tutup, sehingga tidak menimpa avatar Beranda dan terlihat berkedip. Animasi laci diatur sendiri lewat [progress].
                it.setWindowAnimations(-1)
                it.setLayout(WindowManager.LayoutParams.MATCH_PARENT, dialogH)
                it.setGravity(android.view.Gravity.TOP)
                it.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            }
        }
        // Serah-terima foto: true begitu panel sudah cukup nyata (progress >= 0.3), false lagi saat menutup di bawah itu.
        LaunchedEffect(Unit) { snapshotFlow { progress.value >= 0.3f }.collect { onPhotoShown(it) } }
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { onPhotoShown(false) } }
        val windowBlur = rememberDrawerWindowBlur()
        val glass = windowBlur != null
        LaunchedEffect(windowBlur) {
            val setBlur = windowBlur ?: return@LaunchedEffect
            snapshotFlow { progress.value.coerceIn(0f, 1f) }.collect { setBlur(it) }
        }
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { dialogOrigin = it.positionOnScreen() }
                .drawerSwipeToClose(
                    state = dragState,
                    onStopped = { velocity ->
                        val d = dragX
                        dragX = 0f
                        if (d > swipeThresholdPx || velocity > 900f) onSwipe(1) else if (d < -swipeThresholdPx || velocity < -900f) onSwipe(-1)
                    },
                ),
        ) {
            val closeSource = remember { MutableInteractionSource() }
            // Latar tetap gelap (hanya di atas navbar karena jendela berhenti sebelum navbar).
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(Color.Black.copy(alpha = (if (glass) 0.50f else 0.62f) * progress.value.coerceIn(0f, 1f))) }
                    .mvClickable(closeSource, true) { close() },
            )
            com.musicverse.app.designsystem.MvDarkScope {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(start = leftDp, top = topDp, end = 22.dp),
                contentAlignment = Alignment.TopStart,
            ) {
                val entries = mutableListOf<DrawerEntry>()
                for (item in DrawerItems) {
                    if (item.needsDownloads && !features.downloads) continue
                    if (item.needsSettings && !features.settings) continue
                    val label = stringResource(item.label)
                    entries += DrawerEntry(item.icon, label, item.route == current, false, item.section) { onNavigate(item.route); close() }
                }
                // Dengar bareng: dulu di popup avatar, sekarang butir laci (setelah Jelajah dan Podcast).
                val togetherLabel = stringResource(R.string.together_title)
                entries.add(
                    minOf(2, entries.size),
                    DrawerEntry(com.musicverse.app.ui.player.PlayerIcons.Users, togetherLabel, current == AppRoute.Together, false, null) {
                        val together = (ctx.applicationContext as com.musicverse.app.MusicVerseApp).togetherModel
                        if (!together.inSession) together.offerMode(com.musicverse.app.together.TogetherStartMode.Create)
                        onNavigate(AppRoute.Together)
                        close()
                    },
                )
                val scrub = remember { DrawerScrub() }
                val listScroll = rememberScrollState()
                val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                val entriesNow = androidx.compose.runtime.rememberUpdatedState(entries)
                // Tanpa pil sorotan: butir aktif / yang disentuh hanya ditandai lewat warna ikon.
                val lifted = scrub.hovered >= 0 || scrub.held >= 0

                // ---- Bahan kaca ----
                val tc = MvTheme.colors
                val baseColor = tc.card.copy(alpha = if (glass) 0.62f else 0.95f)
                val sheen =
                    remember(tc) {
                        Brush.verticalGradient(
                            0f to tc.veil(0.14f),
                            0.5f to tc.veil(0.03f),
                            1f to Color.Transparent,
                        )
                    }
                val glow =
                    remember(tc) {
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.7f to Color.Transparent,
                            1f to tc.accent.copy(alpha = 0.10f),
                        )
                    }
                // Tepi seperti bilah nav bawah: aksen di sudut, tipis di tengah.
                val rim =
                    remember(tc) {
                        Brush.linearGradient(
                            listOf(
                                tc.accent.copy(alpha = 0.55f),
                                tc.veil(0.07f),
                                tc.veil(0.07f),
                                tc.accentSoft.copy(alpha = 0.40f),
                            ),
                        )
                    }
                val headPx = with(density) { (PANEL_PAD_V_DP * 2 + PROFILE_ROW_DP).dp.roundToPx() }
                Box {
                    Box(
                        Modifier
                            // Memudar masuk/keluar di 30% progres pertama/terakhir: foto panel bertukar halus dengan avatar Beranda di bawahnya.
                            .graphicsLayer { alpha = (progress.value / 0.3f).coerceIn(0f, 1f) }
                            .shadow(28.dp, panelShape, clip = false, ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.35f))
                            .background(baseColor, panelShape)
                            .background(sheen, panelShape)
                            .background(glow, panelShape)
                            .border(1.dp, rim, panelShape)
                            .clip(panelShape)
                            .layout { measurable, cons ->
                                val w = panelWidthPx()
                                val pl = measurable.measure(Constraints(minWidth = w, maxWidth = w, minHeight = 0, maxHeight = cons.maxHeight))
                                // TURUN dari avatar: tinggi tumbuh dari tinggi baris profil ke tinggi isi (pegas, sedikit melampaui).
                                val natural = pl.height
                                val h =
                                    if (natural <= headPx) {
                                        natural
                                    } else {
                                        (headPx + (natural - headPx) * progress.value).toInt().coerceIn(headPx, minOf(cons.maxHeight, natural + 24))
                                    }
                                layout(w, h) { pl.place(0, 0) }
                            },
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .androidxOnPanelPlaced(scrub)
                                .drawerScrubGesture(scrub, haptic, canScroll = { listScroll.maxValue > 0 }, onSwipe = onSwipe) { index -> entriesNow.value.getOrNull(index)?.onClick?.invoke() }
                                .padding(horizontal = 10.dp, vertical = PANEL_PAD_V_DP.dp),
                        ) {
                            // Akun DI ATAS (menimpa avatar Beranda): foto + nama + email + panah.
                            if (features.settings) {
                                DrawerProfileRow(profile = com.musicverse.app.ui.image.rememberDisplayProfile(), expand = expandNow, avatarSize = avatarSizeDp, startPad = avatarPadDp) {
                                    onNavigate(AppRoute.Settings(SettingsSection.Profile)); close()
                                }
                            } else {
                                Box(Modifier.height(PROFILE_ROW_DP.dp))
                            }
                            // Sisa isi muncul memudar + turun bersama panel.
                            val dropPx = with(density) { 22.dp.toPx() }
                            Column(
                                Modifier
                                    .weight(1f, fill = false)
                                    .graphicsLayer {
                                        val p = progress.value.coerceIn(0f, 1f)
                                        alpha = ((p - 0.15f) / 0.6f).coerceIn(0f, 1f)
                                        translationY = -(1f - p) * dropPx
                                    },
                            ) {
                                val firstSection = entries.indexOfFirst { it.section != null }
                                Column(
                                    Modifier.weight(1f, fill = false).verticalScroll(listScroll),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    entries.forEachIndexed { i, e ->
                                        if (e.muted) return@forEachIndexed
                                        if (e.section != null) DrawerSection(stringResource(e.section), expandNow, showText = i == firstSection)
                                        DrawerRow(
                                            e.icon,
                                            e.label,
                                            e.active && !lifted,
                                            hovered = scrub.hovered == i || scrub.held == i,
                                            expand = expandNow,
                                            onPlaced = { scrub.coords[i] = it },
                                            onClick = e.onClick,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Tombol bulat putih di tepi atas panel: lebarkan / ciutkan.
                    val toggleSource = remember { MutableInteractionSource() }
                    val toggleLabel = stringResource(if (collapsed) R.string.drawer_expand else R.string.drawer_collapse)
                    // Posisi DIKUNCI ke lebar panel (bukan TopEnd pada Box induk): label tooltip rail melebar di luar panel dan
                    // ikut melebarkan Box induk, sehingga tombol ini ikut bergeser kanan-kiri saat ikon digeser/disorot.
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .offset {
                                IntOffset(
                                    panelWidthPx() + (14 + NOTCH_OUT_DP - 28).dp.roundToPx(),
                                    (PANEL_PAD_V_DP + PROFILE_ROW_DP / 2 - 14).dp.roundToPx(),
                                )
                            }
                            .size(28.dp)
                            .graphicsLayer { alpha = ((progress.value - 0.3f) / 0.5f).coerceIn(0f, 1f) }
                            .mvPressScale(toggleSource, pressedScale = 0.9f)
                            .shadow(6.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
                            .background(tc.accent, CircleShape)
                            .mvClickable(toggleSource, true) { collapsed = !collapsed }
                            .semantics { contentDescription = toggleLabel },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(14.dp).graphicsLayer { rotationZ = 180f * (1f - expand.value) }) {
                            val w = size.width
                            val h = size.height
                            val sw = 2.2.dp.toPx()
                            val ink = tc.onAccent
                            // Mengarah ke kanan saat rail (lebarkan), ke kiri saat penuh (ciutkan).
                            drawLine(ink, Offset(w * 0.62f, h * 0.14f), Offset(w * 0.30f, h * 0.50f), sw, StrokeCap.Round)
                            drawLine(ink, Offset(w * 0.30f, h * 0.50f), Offset(w * 0.62f, h * 0.86f), sw, StrokeCap.Round)
                        }
                    }

                    DrawerRailTooltip(scrub = scrub, entries = { entriesNow.value }, expand = expandNow, panelWidthPx = panelWidthPx)
                }
            }
            }
        }
        }
    }
}

/** Label seksi kecil (MENU); bila [showText] false atau saat rail: hanya garis pemisah tipis. */
@Composable
private fun DrawerSection(text: String, expand: () -> Float, showText: Boolean) {
    val c = MvTheme.colors
    Box(Modifier.fillMaxWidth().height(if (showText) 30.dp else 16.dp), contentAlignment = Alignment.CenterStart) {
        if (showText) {
            BasicText(
                text.uppercase(),
                style = MvTheme.type.caption.copy(fontSize = 10.5.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.SemiBold, color = GlassInkFaint),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = 12.dp, top = 8.dp).graphicsLayer { alpha = ((expand() - 0.35f) / 0.65f).coerceIn(0f, 1f) },
            )
        }
        // Garis: pada panel lebar sepenuh lebar (grup lanjutan) / disembunyikan di bawah label; pada rail garis pendek di tengah.
        val line = if (showText) 0f else 1f
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(1.dp)
                .graphicsLayer {
                    val e = expand()
                    scaleX = androidx.compose.ui.util.lerp(0.46f, 1f, e)
                    alpha = if (showText) (1f - e * 2f).coerceIn(0f, 1f) else line
                }
                .background(MvTheme.colors.veil(0.16f)),
        )
    }
}

/** Baris akun di atas panel: foto bundar + titik hijau, nama + email, panah bawah. Saat rail hanya fotonya. */
@Composable
private fun DrawerProfileRow(
    profile: com.musicverse.app.ui.image.AccountProfileUi?,
    expand: () -> Float,
    avatarSize: androidx.compose.ui.unit.Dp,
    startPad: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = remember { DrawerHlShape(expand) }
    // Foto = avatar Beranda yang sama: ukuran dan bentuk persis sama, posisi tetap (tidak bergeser saat panel melebar).
    val avatarShape = MvTheme.shapes.control
    val name = profile?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.drawer_account)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = PROFILE_ROW_DP.dp)
            .mvPressScale(source, pressedScale = 0.97f)
            .clip(shape)
            .mvFocusRing(source, shape)
            .mvClickable(source, true, onClick)
            .padding(start = startPad),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // requiredSize: saat rail lebar baris hanya 48 dp, `size` biasa dijepit (jadi 44 dp, lebih kecil dari avatar Beranda).
        Box(Modifier.requiredSize(avatarSize)) {
            if (profile != null) {
                com.musicverse.app.ui.image.ProfileAvatar(
                    photoUrl = profile.photoUrl,
                    name = profile.name,
                    size = avatarSize,
                    description = name,
                    localUri = profile.localAvatar,
                    shape = avatarShape,
                )
            } else {
                Box(Modifier.fillMaxSize().clip(avatarShape).background(MvTheme.colors.veil(0.12f), avatarShape), contentAlignment = Alignment.Center) {
                    MvIcon(HomeIcons.UserRound, null, tint = GlassInk, size = 22.dp)
                }
            }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(12.dp)
                    .background(Color(0xFF34C759), CircleShape)
                    .border(2.dp, GlassBase, CircleShape),
            )
        }
        Column(Modifier.weight(1f).graphicsLayer { alpha = ((expand() - 0.35f) / 0.65f).coerceIn(0f, 1f) }) {
            BasicText(name, style = MvTheme.type.bodyMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = GlassInk), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            profile?.email?.let {
                BasicText(it, style = MvTheme.type.caption.copy(fontSize = 11.5.sp, color = GlassInkMuted), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.padding(end = 6.dp).graphicsLayer { alpha = ((expand() - 0.5f) / 0.5f).coerceIn(0f, 1f) }) {
            MvIcon(ShellIcons.ChevronDown, null, tint = GlassInkMuted, size = 18.dp)
        }
    }
}

/** Label kaca kecil di sisi kanan rail untuk butir yang sedang disentuh. Hanya tampil saat panel menciut. */
@Composable
private fun DrawerRailTooltip(
    scrub: DrawerScrub,
    entries: () -> List<DrawerEntry>,
    expand: () -> Float,
    panelWidthPx: () -> Int,
) {
    val c = MvTheme.colors
    var lastHover by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    if (scrub.hovered >= 0) lastHover = scrub.hovered
    val show = scrub.hovered >= 0 && expand() < 0.3f
    val alpha by animateFloatAsState(if (show) 1f else 0f, tween(120), label = "railTip")
    val label = entries().getOrNull(lastHover)?.label
    if (alpha < 0.01f || label == null) return
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .layout { measurable, _ ->
                val p = measurable.measure(Constraints())
                val r = scrub.rectOf(lastHover)
                layout(p.width, p.height) {
                    if (r != null) p.place(panelWidthPx() + 10.dp.roundToPx(), (r.top + r.height / 2f - p.height / 2f).toInt())
                }
            }
            .graphicsLayer { this.alpha = alpha }
            .shadow(8.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
            .background(GlassBase.copy(alpha = 0.95f), shape)
            .background(MvTheme.colors.veil(0.06f), shape)
            .border(1.dp, MvTheme.colors.accent.copy(alpha = 0.30f), shape)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        BasicText(label, style = MvTheme.type.caption.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = GlassInk), maxLines = 1, softWrap = false)
    }
}

/** Geser mendatar di seluruh jendela laci (panel + latar); gulir tegak daftar dan ketuk butir tidak terganggu. */
private fun Modifier.drawerSwipeToClose(
    state: androidx.compose.foundation.gestures.DraggableState,
    onStopped: suspend (velocity: Float) -> Unit,
): Modifier =
    this.draggable(
        state = state,
        orientation = androidx.compose.foundation.gestures.Orientation.Horizontal,
        onDragStopped = { velocity -> onStopped(velocity) },
    )

private class DrawerEntry(val icon: ImageVector, val label: String, val active: Boolean, val muted: Boolean, val section: Int?, val onClick: () -> Unit)

/** Status geser-tahan laci: butir yang sedang disorot (-1 = tidak ada) dan koordinat tiap butir (untuk pencarian butir di bawah jari). */
private class DrawerScrub {
    var hovered by mutableStateOf(-1)

    /**
     * Butir yang TETAP disorot setelah jari dilepas (sampai laci menutup): sorotan menahan di butir yang dipilih,
     * tidak meluncur balik ke butir aktif (mis. Beranda) selagi laci menutup.
     */
    var held by mutableStateOf(-1)
    var panel: androidx.compose.ui.layout.LayoutCoordinates? = null
    val coords = mutableMapOf<Int, androidx.compose.ui.layout.LayoutCoordinates>()

    /** Kotak butir [i] relatif ke panel (px), atau null bila belum/tidak terpasang. */
    fun rectOf(i: Int): androidx.compose.ui.geometry.Rect? {
        val panel = panel?.takeIf { it.isAttached } ?: return null
        val c = coords[i]?.takeIf { it.isAttached } ?: return null
        val origin = panel.positionInRoot()
        val b = c.boundsInRoot()
        return androidx.compose.ui.geometry.Rect(b.left - origin.x, b.top - origin.y, b.right - origin.x, b.bottom - origin.y)
    }

    /** Indeks butir pada titik [p] (koordinat panel) atau -1. Dibaca saat sentuhan, jadi ikut benar setelah digulir. */
    fun indexAt(p: androidx.compose.ui.geometry.Offset): Int {
        val panel = panel?.takeIf { it.isAttached } ?: return -1
        val root = panel.positionInRoot() + p
        for ((i, c) in coords) {
            if (!c.isAttached) continue
            if (c.boundsInRoot().contains(root)) return i
        }
        return -1
    }
}

private fun Modifier.androidxOnPanelPlaced(scrub: DrawerScrub): Modifier =
    this.onGloballyPositioned { scrub.panel = it }

/**
 * Sentuh butir = langsung disorot (tanpa tahan lama); geser = sorotan mengikuti jari dari butir ke butir (getar tipis tiap pindah),
 * lepas di atas butir = [onPick] (ini juga menangani ketuk biasa). Bila daftar bisa digulir ([canScroll]) dan jari bergeser tegak
 * melewati ambang sebelum pindah butir, sentuhan dilepas ke gulir biasa. Bila daftar muat di layar, semua gerak dipakai untuk geser-pilih.
 */
private fun Modifier.drawerScrubGesture(
    scrub: DrawerScrub,
    haptic: androidx.compose.ui.hapticfeedback.HapticFeedback,
    canScroll: () -> Boolean,
    onSwipe: (Int) -> Unit,
    onPick: (Int) -> Unit,
): Modifier =
    pointerInput(Unit) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val first = scrub.indexAt(down.position)
            if (first < 0) return@awaitEachGesture
            // Langsung disorot saat disentuh (tanpa menunggu).
            scrub.held = -1
            scrub.hovered = first
            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
            var picked = -1
            var releasedToScroll = false
            var swiped = false
            try {
                while (true) {
                    val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    val ch = e.changes.firstOrNull { it.id == down.id } ?: break
                    // Daftar bisa digulir + jari menggeser tegak sebelum berpindah butir = serahkan ke gulir biasa.
                    if (canScroll() && !ch.isConsumed && scrub.hovered == first && kotlin.math.abs(ch.position.y - down.position.y) > slop && !ch.changedToUpIgnoreConsumed()) {
                        releasedToScroll = true
                        break
                    }
                    // Geser mendatar tegas dari sentuhan awal = geser panel (kanan: lebarkan, kiri: ciutkan/tutup), bukan pilih butir.
                    val dx = ch.position.x - down.position.x
                    val dy = ch.position.y - down.position.y
                    if (scrub.hovered == first && kotlin.math.abs(dx) > slop * 3f && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.5f && !ch.changedToUpIgnoreConsumed()) {
                        swiped = true
                        ch.consume()
                        onSwipe(if (dx > 0f) 1 else -1)
                        break
                    }
                    val up = ch.changedToUpIgnoreConsumed()
                    ch.consume()
                    if (up) {
                        // Dilepas: pilih butir yang TERAKHIR disorot (walau jari terangkat di celah/ruang kosong).
                        picked = scrub.hovered
                        if (picked >= 0) {
                            scrub.held = picked
                            onPick(picked)
                        }
                        break
                    }
                    // Lengket: jari lewat di celah antar butir / ruang kosong (di bawah Pengaturan, di atas Beranda) = sorotan
                    // TETAP di butir terakhir, tidak meluncur balik ke butir aktif.
                    val idx = scrub.indexAt(ch.position)
                    if (idx >= 0 && idx != scrub.hovered) {
                        scrub.hovered = idx
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    }
                }
            } finally {
                scrub.hovered = -1
                // Tanpa pilihan (dibatalkan/jadi gulir) = lepas tahanan; dengan pilihan = sorotan menahan di butir itu sampai laci tertutup.
                scrub.held = if (releasedToScroll || swiped) -1 else picked
            }
        }
    }

/**
 * Satu baris laci: tinggi 48 dp, kapsul penuh, ikon 24 dp + jarak 16 dp. Padding 12 dp membuat ikon tepat di tengah baris
 * selebar 48 dp saat panel menciut jadi rail, jadi ikon TIDAK bergeser ketika panel melebar/menciut: hanya teksnya yang memudar.
 */
@Composable
private fun DrawerRow(
    icon: ImageVector,
    label: String,
    active: Boolean,
    muted: Boolean = false,
    hovered: Boolean = false,
    expand: () -> Float = { 1f },
    onPlaced: (androidx.compose.ui.layout.LayoutCoordinates) -> Unit = {},
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val source = remember { MutableInteractionSource() }
    val shape = remember { DrawerHlShape(expand) }
    val iconTarget =
        when {
            hovered || active -> c.accent
            muted -> GlassInkMuted
            else -> GlassInk
        }
    // Hanya ikon yang berwarna (aksen) untuk butir aktif / disentuh; teks tetap netral. Warna berubah halus dengan pegas.
    // Cepat (±70 ms): tooltip rail pindah seketika ke butir di bawah jari, jadi sorotan ikon tidak boleh tertinggal pegas lambat.
    val iconTint by androidx.compose.animation.animateColorAsState(iconTarget, tween(MvTheme.motion.ms(70)), label = "drawerTint")
    val textTint = if (muted) GlassInkMuted else GlassInk
    Row(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned(onPlaced)
            .heightIn(min = maxOf(48.dp, MvTheme.dims.touch))
            .clip(shape)
            .mvFocusRing(source, shape)
            .mvClickable(source, true, onClick)
            .padding(horizontal = 12.dp)
            .railCenter(expand, 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIcon(icon, null, tint = iconTint, size = 24.dp)
        BasicText(
            label,
            style = MvTheme.type.bodyMedium.copy(fontSize = 16.sp, color = textTint),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier.graphicsLayer { alpha = ((expand() - 0.35f) / 0.65f).coerceIn(0f, 1f) },
        )
    }
}

