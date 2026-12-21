package com.musicverse.app.ui.player

import com.musicverse.app.designsystem.mvAnimatedFloat
import com.musicverse.app.designsystem.mvPressScale
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvIcon
import com.musicverse.app.playback.VolumeBoostUi
import com.musicverse.app.designsystem.MvIconButton
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.shell.ShellPlayerActions
import com.musicverse.app.shell.ShellPlayerUi
import com.musicverse.app.ui.image.CoverAccentSync
import com.musicverse.shared.playerui.AMBIENT_CHROME_HIDE_MS
import com.musicverse.shared.playerui.BatteryReading
import com.musicverse.shared.playerui.BatteryTone
import com.musicverse.shared.playerui.VolumeLevel
import com.musicverse.shared.playerui.ambientDrift
import com.musicverse.shared.playerui.batteryTone
import com.musicverse.shared.playerui.volumeFraction
import com.musicverse.shared.playerui.volumeLevel
import com.musicverse.shared.playerui.volumePercent
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Mode ambient: layar penuh gelap berlatar warna sampul, untuk HP yang sedang diisi daya / disandarkan.
 *
 *  - Bar sistem disembunyikan dan layar tetap menyala selama layar ini tampil (dikembalikan saat ditutup), jadi jam,
 *    baterai, dan jaringan digambar sendiri di kanan atas.
 *  - Baterai real-time (persen + kilat saat mengisi), jaringan real-time (Wi-Fi / data seluler / dst.), lihat
 *    `AmbientStatus.kt`.
 *  - Ketuk di mana saja = tampil/sembunyikan kontrol (tombol putar, volume sistem, tutup). Kontrol memudar sendiri
 *    setelah [AMBIENT_CHROME_HIDE_MS] tanpa sentuhan; jam dan status tetap.
 *  - Selagi kontrol tersembunyi, di bawah judul tampil lirik: satu baris aktif (sama dengan kartu mini) dengan bayangan
 *    buram baris sebelum dan sesudahnya, bergeser seperti pemutar penuh. Kontrol muncul = lirik hilang.
 *  - Seluruh isi bergeser 8 dp tiap menit (cegah layar OLED terbakar); dimatikan oleh kurangi-gerakan.
 *  - Ponsel landscape pendek: sampul di kiri, info + kontrol di kanan.
 *
 * Dipasang di atas semuanya oleh `AppRoot` (bukan di dalam lapisan pemutar penuh, supaya seret-tutup lapisan itu tidak
 * ikut menangkap sentuhan layar ini). Belum dikompilasi/dilihat di perangkat **[?]**.
 */
@Composable
fun MvAmbientMode(
    player: ShellPlayerUi,
    actions: ShellPlayerActions,
    hasPrevious: Boolean,
    hasNext: Boolean,
    cover: (@Composable BoxScope.() -> Unit)?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    lyric: AmbientLyricWindow? = null,
    /** Volume boost; [onBoostChange] null = baris boost disembunyikan. */
    boost: VolumeBoostUi = VolumeBoostUi(),
    onBoostChange: ((Int) -> Unit)? = null,
) {
    // Mengikuti tema aplikasi: gelap = latar gelap berwarna sampul, terang = latar terang berwarna sampul.
    AmbientContent(player, actions, hasPrevious, hasNext, cover, onClose, modifier, lyric, boost, onBoostChange)
}

@Composable
private fun AmbientContent(
    player: ShellPlayerUi,
    actions: ShellPlayerActions,
    hasPrevious: Boolean,
    hasNext: Boolean,
    cover: (@Composable BoxScope.() -> Unit)?,
    onClose: () -> Unit,
    modifier: Modifier,
    lyric: AmbientLyricWindow?,
    boost: VolumeBoostUi,
    onBoostChange: ((Int) -> Unit)?,
) {
    val c = MvTheme.colors
    val reduce = MvTheme.motion.reduce
    val view = LocalView.current

    BackHandler(onBack = onClose)

    // Layar menyala + bar sistem hilang selama ambient; dikembalikan persis saat keluar.
    DisposableEffect(view) {
        val window = view.context.findWindow()
        com.musicverse.app.appearance.MvSystemBars.hideStatusBar = true
        window?.let { com.musicverse.app.appearance.MvSystemBars.applyAppDefault(it) }
        view.keepScreenOn = true
        onDispose {
            // Kembali ke layar penuh aplikasi: bilah status tampil lagi, bilah navigasi TETAP tersembunyi.
            com.musicverse.app.appearance.MvSystemBars.hideStatusBar = false
            window?.let { com.musicverse.app.appearance.MvSystemBars.applyAppDefault(it) }
            view.keepScreenOn = false
        }
    }

    // Warna sampul -> latar gradasi gelap + warna kartu hidup.
    var coverHex by remember { mutableStateOf<String?>(null) }
    CoverAccentSync(coverUrl = player.coverUrl, enabled = true, onAccent = { coverHex = it })
    val base = coverHex?.toAmbientTint() ?: c.accent
    val bgBase = if (c.isDark) Color.Black else Color.White
    val bgTop by animateColorAsState(lerp(bgBase, base, if (c.isDark) 0.30f else 0.26f), tween(MvTheme.motion.ms(300), easing = MvTheme.motion.standard), label = "ambientBgTop")
    val bgBottom by animateColorAsState(lerp(bgBase, base, if (c.isDark) 0.16f else 0.12f), tween(MvTheme.motion.ms(300), easing = MvTheme.motion.standard), label = "ambientBgBottom")
    val cardTint by animateColorAsState(vividTint(base), tween(MvTheme.motion.ms(300), easing = MvTheme.motion.standard), label = "ambientCardTint")

    // Kontrol: sembunyi di awal (ambient murni); ketuk = tampil, memudar sendiri.
    var chrome by remember { mutableStateOf(false) }
    var touchTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(chrome, touchTick) {
        if (chrome) {
            delay(AMBIENT_CHROME_HIDE_MS)
            chrome = false
        }
    }
    val poke: () -> Unit = { touchTick++ }

    val clock = rememberAmbientClock()
    val battery = rememberBatteryReading()
    val net = rememberNetReading()
    val volume = rememberSystemVolume()
    var volumeDragging by remember { mutableStateOf(false) }
    // Volume bisa berubah dari tombol fisik; baca ulang berkala selama tidak sedang digeser.
    LaunchedEffect(volume) {
        while (true) {
            if (!volumeDragging) volume.refresh()
            delay(400L)
        }
    }

    val (dx, dy) = ambientDrift(clock.driftTick)
    val driftSpec: AnimationSpec<Dp> = if (reduce) snap() else tween(durationMillis = 2_000)
    val driftX by animateDpAsState(dx.dp, driftSpec, label = "ambientDriftX")
    val driftY by animateDpAsState(dy.dp, driftSpec, label = "ambientDriftY")
    val dateText = remember(clock.driftTick) { SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date()) }

    val toggleLabel = stringResource(R.string.ambient_toggle_controls)
    // HP landscape pendek (sama dengan `compact` di bawah): tepi kiri/kanan dibuat SIMETRIS memakai inset sisi yang lebih
    // besar (takik kamera di satu sisi tidak lagi menggeser isi dari tengah layar). Potret tidak berubah.
    val config = LocalConfiguration.current
    val landscapeCompact = config.screenWidthDp > config.screenHeightDp && config.screenHeightDp < 460
    val density = LocalDensity.current
    val sideInset =
        if (landscapeCompact) {
            val ins = WindowInsets.safeDrawing
            with(density) { maxOf(ins.getLeft(density, LayoutDirection.Ltr), ins.getRight(density, LayoutDirection.Ltr)).toDp() }
        } else {
            0.dp
        }
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(bgTop, bgBottom)))
            .pointerInput(Unit) {
                detectTapGestures {
                    chrome = !chrome
                    touchTick++
                }
            }
            .semantics {
                onClick(label = toggleLabel) {
                    chrome = !chrome
                    touchTick++
                    true
                }
            },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .offset { IntOffset(driftX.roundToPx(), driftY.roundToPx()) }
                .windowInsetsPadding(
                    if (landscapeCompact) {
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical)
                    } else {
                        WindowInsets.safeDrawing
                    },
                )
                .padding(horizontal = 24.dp + sideInset, vertical = 12.dp),
        ) {
            TopBar(chrome = chrome, onClose = onClose, net = net, battery = battery, clockText = clock.text)

            val coverSlot: @Composable (Modifier) -> Unit = { m ->
                MvAmbientCover(
                    title = player.title,
                    artist = player.artist,
                    dateText = dateText,
                    tint = cardTint,
                    playing = player.isPlaying,
                    cover = cover,
                    contentDescription = stringResource(R.string.player_cover, player.title),
                    modifier = m,
                    positionMs = player.positionMs,
                    durationMs = player.durationMs,
                    onSeek = actions.onSeek,
                )
            }
            val info: @Composable ColumnScope.() -> Unit = {
                TitleBlock(player.title, player.artist)
                // Kontrol tersembunyi = lirik tampil (satu baris + bayangan buram baris sebelum/sesudah); ketuk = lirik
                // memudar dan kontrol menggantikannya di tempat yang sama.
                if (lyric != null) {
                    AnimatedVisibility(
                        visible = !chrome,
                        enter = fadeIn(tween(MvTheme.motion.ms(180), easing = MvTheme.motion.standard)) + expandVertically(tween(MvTheme.motion.ms(220), easing = MvTheme.motion.standard)),
                        exit = fadeOut(tween(MvTheme.motion.ms(120), easing = MvTheme.motion.standard)) + shrinkVertically(tween(MvTheme.motion.ms(180), easing = MvTheme.motion.standard)),
                    ) {
                        Column {
                            Spacer(Modifier.height(24.dp))
                            AmbientLyrics(window = lyric, playing = player.isPlaying)
                            lyric.credit?.let {
                                LyricCreditFooter(it, Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                }
                AnimatedVisibility(
                    visible = chrome,
                    enter = fadeIn(tween(MvTheme.motion.ms(180), easing = MvTheme.motion.standard)) + expandVertically(tween(MvTheme.motion.ms(220), easing = MvTheme.motion.standard)),
                    exit = fadeOut(tween(MvTheme.motion.ms(120), easing = MvTheme.motion.standard)) + shrinkVertically(tween(MvTheme.motion.ms(180), easing = MvTheme.motion.standard)),
                ) {
                    Column {
                        Spacer(Modifier.height(24.dp))
                        Controls(
                            player = player,
                            actions = actions,
                            canPrevious = hasPrevious || player.positionMs > 3_000L,
                            canNext = hasNext,
                            poke = poke,
                        )
                        Spacer(Modifier.height(16.dp))
                        VolumeRow(
                            volume = volume,
                            poke = poke,
                            onDragging = { volumeDragging = it },
                        )
                        if (onBoostChange != null) {
                            BoostRow(boost = boost, onChange = onBoostChange, poke = poke)
                        }
                    }
                }
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // HP landscape pendek (disandarkan di dock): sampul kiri, info + kontrol kanan.
                val compact = maxHeight < 420.dp && maxWidth > maxHeight
                if (compact) {
                    Row(
                        Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Bilah atas (48 dp) memakan tinggi di atas: padding bawah yang sama membuat sampul dan info
                        // berpusat di TENGAH LAYAR, bukan di tengah sisa ruang.
                        // Sampul memakai ruang lebih (padding bawah 16 dp, bukan 48): kartu dan piringan jadi ~16% lebih
                        // besar. Kolom info di kanan tetap 48 dp supaya posisinya tidak berubah.
                        // Kotak sampul diperluas ke ATAS (masuk ke ruang bilah atas, yang di sisi kiri hanya berisi tombol X
                        // kecil) supaya sampul + piringan berpusat dengan jarak atas = bawah; sebelumnya kartu menempel ke
                        // bawah (jarak atas ~3x jarak bawah) karena ruangnya dimulai tepat di bawah bilah atas.
                        val coverRise = with(LocalDensity.current) { COVER_RISE.roundToPx() }
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .layout { measurable, constraints ->
                                    val grown = constraints.copy(maxHeight = constraints.maxHeight + coverRise, minHeight = constraints.maxHeight + coverRise)
                                    val placeable = measurable.measure(grown)
                                    layout(placeable.width, constraints.maxHeight) { placeable.place(0, -coverRise) }
                                }
                                // Sisihkan lebar tombol X (48 dp) + jarak 8 dp di kiri, dan kecilkan sedikit (atas 12 / bawah 28 dp,
                                // tengah tetap), supaya kartu tidak lagi menutupi tombol X di landscape.
                                .padding(start = CLOSE_CLEARANCE, top = 12.dp, bottom = 28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            coverSlot(Modifier)
                        }
                        Column(
                            Modifier.weight(1f).fillMaxSize().padding(bottom = 48.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) { info() }
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.weight(1f, fill = false).widthIn(max = 440.dp).fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) { coverSlot(Modifier) }
                        Spacer(Modifier.height(20.dp))
                        info()
                    }
                }
            }
        }
    }
}

/** Tinggi tambahan di atas kotak sampul pada ambient landscape pendek (setengah bilah atas 48 dp + sedikit). */
private val COVER_RISE = 36.dp

/** Lebar yang disisakan di kiri kotak sampul landscape: tombol X (48 dp) + jarak 8 dp. */
private val CLOSE_CLEARANCE = 56.dp

@Composable
private fun TopBar(
    chrome: Boolean,
    onClose: () -> Unit,
    net: NetReading,
    battery: BatteryReading?,
    clockText: String,
) {
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            this@Row.AnimatedVisibility(visible = chrome, enter = fadeIn(tween(MvTheme.motion.ms(160), easing = MvTheme.motion.standard)), exit = fadeOut(tween(MvTheme.motion.ms(120), easing = MvTheme.motion.standard))) {
                val closeSource = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .mvPressScale(closeSource, 0.9f)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(ink.copy(alpha = 0.14f))
                        .clickable(
                            interactionSource = closeSource,
                            indication = null,
                            onClickLabel = stringResource(R.string.player_ambient_close),
                            onClick = onClose,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    MvIcon(MvIcons.Close, stringResource(R.string.player_ambient_close), tint = ink, size = 24.dp)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            NetIcon(net)
            if (battery != null) AmbientBattery(battery)
            BasicText(
                clockText,
                style = MvTheme.type.bodyLarge.copy(color = ink.copy(alpha = 0.85f), fontSize = 22.sp, fontWeight = FontWeight.Light),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun NetIcon(net: NetReading) {
    val (icon, label) =
        when (net.kind) {
            NetKind.Wifi -> AmbientIcons.Wifi to stringResource(R.string.ambient_net_wifi)
            NetKind.Cellular -> AmbientIcons.Cellular to stringResource(R.string.ambient_net_cellular)
            NetKind.Ethernet -> AmbientIcons.Globe to stringResource(R.string.ambient_net_ethernet)
            NetKind.Other -> AmbientIcons.Globe to stringResource(R.string.ambient_net_other)
            NetKind.Offline -> AmbientIcons.WifiOff to stringResource(R.string.ambient_net_offline)
        }
    // Tersambung tapi belum ada internet / tidak ada koneksi: diredupkan supaya beda dari koneksi sehat.
    val dim = net.kind == NetKind.Offline || !net.validated
    MvIcon(icon, label, tint = ink.copy(alpha = if (dim) 0.45f else 0.85f), size = 22.dp)
}

/** Warna teks / ikon di atas latar ambient: putih saat gelap, gelap saat terang (ikut tema). */
private val ink: Color
    @Composable get() = MvTheme.colors.ink

private val ChargeGreen = Color(0xFF4ADE80)
private val LowAmber = Color(0xFFFBBF24)
private val CriticalRed = Color(0xFFF87171)

@Composable
private fun AmbientBattery(reading: BatteryReading) {
    val tone = batteryTone(reading.percent, reading.charging)
    val fill =
        when (tone) {
            BatteryTone.Charging -> ChargeGreen
            BatteryTone.Critical -> CriticalRed
            BatteryTone.Low -> LowAmber
            BatteryTone.Normal -> ink.copy(alpha = 0.9f)
        }
    val label =
        stringResource(
            if (reading.charging) R.string.ambient_battery_charging else R.string.ambient_battery,
            reading.percent,
        )
    Row(
        Modifier.semantics(mergeDescendants = true) { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val inkNow = ink
        Canvas(Modifier.size(width = 28.dp, height = 14.dp)) {
            val stroke = 1.5.dp.toPx()
            val nubW = 2.dp.toPx()
            val bodyW = size.width - nubW - 1.dp.toPx()
            val outline = inkNow.copy(alpha = 0.6f)
            drawRoundRect(outline, Offset(stroke / 2, stroke / 2), Size(bodyW - stroke, size.height - stroke), CornerRadius(3.5.dp.toPx()), style = Stroke(stroke))
            drawRoundRect(outline, Offset(bodyW + 1.dp.toPx(), size.height * 0.3f), Size(nubW, size.height * 0.4f), CornerRadius(1.dp.toPx()))
            val pad = stroke + 1.dp.toPx()
            val innerW = bodyW - 2 * pad
            drawRoundRect(
                fill,
                Offset(pad, pad),
                Size((innerW * reading.percent / 100f).coerceAtLeast(if (reading.percent > 0) 1.dp.toPx() else 0f), size.height - 2 * pad),
                CornerRadius(1.5.dp.toPx()),
            )
            if (reading.charging) {
                // Kilat putih berbingkai gelap, di tengah badan baterai.
                val bolt =
                    Path().apply {
                        moveTo(bodyW * 0.58f, size.height * 0.10f)
                        lineTo(bodyW * 0.36f, size.height * 0.56f)
                        lineTo(bodyW * 0.51f, size.height * 0.56f)
                        lineTo(bodyW * 0.43f, size.height * 0.92f)
                        lineTo(bodyW * 0.67f, size.height * 0.42f)
                        lineTo(bodyW * 0.52f, size.height * 0.42f)
                        close()
                    }
                drawPath(bolt, Color.White, style = Fill)
                drawPath(bolt, Color(0xFF111111), style = Stroke(0.8.dp.toPx()))
            }
        }
        BasicText(
            "${reading.percent}%",
            style = MvTheme.type.bodyMedium.copy(color = ink.copy(alpha = 0.85f), fontSize = 14.sp),
            maxLines = 1,
        )
    }
}

@Composable
private fun TitleBlock(
    title: String,
    artist: String,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BasicText(
            title,
            style =
                MvTheme.type.sectionTitle.copy(
                    color = ink,
                    fontSize = 26.sp,
                    lineHeight = 1.25.em,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.em,
                    textAlign = TextAlign.Center,
                ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        BasicText(
            artist.uppercase(),
            style = MvTheme.type.rowTitle.copy(color = ink.copy(alpha = 0.6f), letterSpacing = 0.025.em, textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Controls(
    player: ShellPlayerUi,
    actions: ShellPlayerActions,
    canPrevious: Boolean,
    canNext: Boolean,
    poke: () -> Unit,
) {
    // Tamu Dengar bareng: sebelumnya dan berikutnya diredupkan; putar/jeda jadi tombol bisukan (hanya host yang mengatur).
    val guestLocked = com.musicverse.app.ui.together.rememberGuestLocked()
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleButton(PlayerIcons.SkipBackSolid, stringResource(R.string.action_previous), 56.dp, canPrevious && !guestLocked) {
            poke()
            actions.onPrevious()
        }
        MvPlayPauseButton(
            isPlaying = player.isPlaying,
            isLoading = player.isLoading,
            onClick = {
                poke()
                actions.onPlayPause()
            },
            size = 72.dp,
            iconSize = 32.dp,
            container = ink.copy(alpha = 0.18f),
            content = ink,
            guestMute = guestLocked,
        )
        CircleButton(PlayerIcons.SkipNextSolid, stringResource(R.string.action_next), 56.dp, canNext && !guestLocked) {
            poke()
            actions.onNext()
        }
    }
}

@Composable
private fun CircleButton(
    icon: ImageVector,
    description: String,
    size: Dp,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier
            .mvPressScale(source, 0.9f)
            .size(size)
            .alpha(mvAnimatedFloat(if (enabled) 1f else 0.4f).value)
            .clip(CircleShape)
            .background(ink.copy(alpha = 0.16f))
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(icon, description, tint = ink, size = 26.dp)
    }
}

@Composable
private fun VolumeRow(
    volume: SystemVolume,
    poke: () -> Unit,
    onDragging: (Boolean) -> Unit,
) {
    val fraction = volumeFraction(volume.index, volume.max)
    val icon =
        when (volumeLevel(fraction)) {
            VolumeLevel.Muted -> PlayerIcons.VolumeX
            VolumeLevel.Low -> AmbientIcons.VolumeLow
            VolumeLevel.High -> AmbientIcons.VolumeHigh
        }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MvIconButton(
            icon,
            stringResource(R.string.ambient_volume_mute),
            {
                poke()
                volume.toggleMute()
            },
            tint = ink.copy(alpha = 0.85f),
            boxSize = 44.dp,
            iconSize = 22.dp,
        )
        AmbientVolumeSlider(
            fraction = fraction,
            onChange = {
                poke()
                volume.setFraction(it)
            },
            onDragging = onDragging,
            modifier = Modifier.weight(1f),
        )
        MvIcon(AmbientIcons.VolumeHigh, null, tint = ink.copy(alpha = 0.5f), size = 20.dp)
    }
}

/** Baris volume boost di bawah volume sistem: ikon + penggeser 0..12 dB + nilai ("+6 dB"/"Mati"). */
@Composable
private fun BoostRow(
    boost: VolumeBoostUi,
    onChange: (Int) -> Unit,
    poke: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            MvIcon(PlayerIcons.Gauge, stringResource(R.string.boost_title), tint = ink.copy(alpha = if (boost.active) 1f else 0.7f), size = 22.dp)
        }
        BoostSlider(
            db = boost.db,
            onChange = {
                poke()
                onChange(it)
            },
            tint = ink,
            trackColor = ink.copy(alpha = 0.22f),
            modifier = Modifier.weight(1f),
        )
        androidx.compose.foundation.text.BasicText(
            boostStatusText(boost.db),
            style = MvTheme.type.caption.copy(color = ink.copy(alpha = 0.7f)),
            modifier = Modifier.widthIn(min = 52.dp),
        )
    }
}

/**
 * Penggeser volume: ketuk = loncat ke titik itu, geser = ubah langsung (volume sistem berubah selagi digeser).
 * Aksesibilitas: `progressBarRangeInfo` + `setProgress` (TalkBack bisa menaikkan/menurunkan). Selama digeser, jempol
 * mengikuti jari 1:1 walau volume sistem hanya punya ~15 anak tangga.
 */
@Composable
private fun AmbientVolumeSlider(
    fraction: Float,
    onChange: (Float) -> Unit,
    onDragging: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    var widthPx by remember { mutableIntStateOf(0) }
    val shown = drag ?: fraction
    val label = stringResource(R.string.ambient_volume)
    val state = stringResource(R.string.ambient_volume_state, volumePercent(shown))
    val thumb = 18.dp

    fun at(x: Float): Float = if (widthPx > 0) (x / widthPx).coerceIn(0f, 1f) else 0f

    Box(
        modifier
            .height(44.dp)
            .onSizeChanged { widthPx = it.width }
            .semantics {
                contentDescription = label
                stateDescription = state
                progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                setProgress { target ->
                    onChange(target.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(Unit) { detectTapGestures { onChange(at(it.x)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        onDragging(true)
                        drag = at(it.x)
                        onChange(at(it.x))
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val f = at(change.position.x)
                        drag = f
                        onChange(f)
                    },
                    onDragEnd = {
                        drag = null
                        onDragging(false)
                    },
                    onDragCancel = {
                        drag = null
                        onDragging(false)
                    },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val track = 6.dp
        Box(Modifier.fillMaxWidth().height(track).clip(CircleShape).background(ink.copy(alpha = 0.22f)))
        Box(Modifier.fillMaxWidth(shown).height(track).clip(CircleShape).background(ink))
        val travelPx = (widthPx - with(androidx.compose.ui.platform.LocalDensity.current) { thumb.toPx() }).coerceAtLeast(0f)
        Box(
            Modifier
                .offset { IntOffset((travelPx * shown).toInt(), 0) }
                .size(thumb)
                .clip(CircleShape)
                .background(ink),
        )
    }
}

/** `#RRGGBB` dari [com.musicverse.shared.theme.CoverAccent]; null bila bentuknya tak dikenali. */
private fun String.toAmbientTint(): Color? =
    runCatching { Color(0xFF000000.toInt() or removePrefix("#").toInt(16)) }.getOrNull()

private tailrec fun Context.findWindow(): Window? =
    when (this) {
        is Activity -> window
        is ContextWrapper -> baseContext.findWindow()
        else -> null
    }
