package id.my.aurely.app.ui.together

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import coil3.compose.AsyncImage
import java.io.ByteArrayOutputStream
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.fillMaxHeight
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.app.AurelyApp
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.activity.compose.BackHandler
import id.my.aurely.app.designsystem.MvMarqueeText
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import id.my.aurely.app.designsystem.mvTap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import id.my.aurely.app.ui.player.PlayerSheetState
import id.my.aurely.shared.playerui.SHEET_HANDOFF_AT
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import id.my.aurely.app.shell.MvChromeVisibility
import id.my.aurely.app.shell.MvHideMiniPlayer
import id.my.aurely.app.shell.MvSettingsLikeChrome
import id.my.aurely.app.shell.MvHideBottomNav
import androidx.compose.foundation.layout.BoxWithConstraints
import id.my.aurely.app.shell.MvHideShellHeader
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import android.widget.Toast
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvButton
import id.my.aurely.app.designsystem.MvButtonVariant
import id.my.aurely.app.designsystem.MvSettingsGroup
import id.my.aurely.app.designsystem.MvSettingSwitchRow
import id.my.aurely.app.designsystem.MvSheetAction
import id.my.aurely.app.designsystem.mvPopupSurface
import id.my.aurely.app.designsystem.mvPopIn
import id.my.aurely.app.designsystem.LocalMvBackdrop
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.Popup
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.MultiFormatWriter
import androidx.compose.runtime.CompositionLocalProvider
import id.my.aurely.app.designsystem.MvSpinner
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.together.RoomShareResult
import id.my.aurely.app.together.TogetherModel
import id.my.aurely.app.together.TogetherStartMode
import id.my.aurely.app.ui.home.HomeIcons
import id.my.aurely.app.ui.image.ProfileAvatar
import id.my.aurely.app.ui.library.LibraryIcons
import id.my.aurely.app.ui.library.sendLinkText
import id.my.aurely.app.ui.player.PlayerIcons
import id.my.aurely.app.ui.search.SearchIcons
import id.my.aurely.shared.together.TOGETHER_MAX_NAME
import id.my.aurely.shared.together.TOGETHER_MAX_ROOM_TITLE
import id.my.aurely.shared.together.TOGETHER_ROOM_CODE_LENGTH
import id.my.aurely.shared.together.TogetherAccountInfo
import id.my.aurely.shared.together.firstNameOf
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.together.TogetherMember
import id.my.aurely.shared.together.TogetherQueueView
import id.my.aurely.shared.together.TogetherRole
import id.my.aurely.shared.together.TogetherStatus
import id.my.aurely.shared.together.togetherJoinUrl
import id.my.aurely.shared.together.normalizeRoomCode

/**
 * Halaman penuh "Dengar bareng" (`AppRoute.Together`), dibuka dari tombol filter (garis tiga) di Beranda.
 * Sebelum masuk room (Idle/Ended/Failed): halaman bergaya kartu (ikon, judul, kolom Username + Room code, tombol Create/Join).
 * Menyambung / menunggu persetujuan / menyambung ulang: halaman kartu dengan spinner ([PendingPage]). Di room: [RoomPage].
 * Belum dikompilasi.
 */
@Composable
fun TogetherScreen(
    model: TogetherModel,
    contentPadding: PaddingValues,
    up: () -> Unit,
    modifier: Modifier = Modifier,
    /** Up next: membuka sheet antrean aplikasi yang sama (tamu: antrean host, hanya dilihat). */
    onOpenQueue: () -> Unit = {},
    /** Ketuk sampul lagu di pemutar ringkas room: buka pemutar penuh (animasi sheet yang sama dengan mini player). */
    onOpenPlayer: () -> Unit = {},
    /** Lapisan gerak (Canvas / video) lagu yang sedang diputar, digelar di atas sampul diam pemutar ringkas room. */
    movingCover: (@Composable BoxScope.() -> Unit)? = null,
    /** Status sheet pemutar penuh: kartu pemutar room melaporkan kotaknya ke sini supaya pemutar penuh membuka/menutup dengan morph dari/ke kartu. */
    sheet: PlayerSheetState? = null,
) {
    // Layar penuh seperti halaman Akun: header aplikasi (logo + pintasan) disembunyikan; bilah atas halaman ini (panah kembali + judul) menggantikannya.
    MvHideShellHeader()
    val status by model.status.collectAsState()
    val motion = MvTheme.motion
    // Halaman mulai / menyambung / di room berganti dengan fade + naik tipis. `contentKey` = jenis halaman: perubahan
    // status di halaman yang sama (anggota masuk, sinkron) TIDAK memicu transisi. Kurangi gerak = pergantian langsung.
    AnimatedContent(
        targetState = status,
        contentKey = { pageKindOf(it) },
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            (
                fadeIn(tween(motion.ms(motion.emphasizedMs), delayMillis = motion.ms(60), easing = motion.standard)) +
                    slideInVertically(tween(motion.ms(motion.surfaceMs), easing = motion.hero)) { if (motion.reduce) 0 else it / 16 }
            ) togetherWith fadeOut(tween(motion.ms(motion.quickMs), easing = motion.standard)) using
                SizeTransform(clip = false) { _, _ -> snap() }
        },
        label = "together-page",
    ) { st ->
        val message: String? =
            when (st) {
                is TogetherStatus.Ended -> endedMessage(st.reason)
                is TogetherStatus.Failed -> failedMessage(st.code)
                else -> null
            }
        when (st) {
            is TogetherStatus.Idle, is TogetherStatus.Ended, is TogetherStatus.Failed -> StartPage(model, message, contentPadding, up, modifier)
            is TogetherStatus.InRoom -> RoomPage(model, st, contentPadding, up, modifier, onOpenQueue, onOpenPlayer, movingCover, sheet)
            else -> PendingPage(model, st, contentPadding, up, modifier)
        }
    }
}

private const val PAGE_START = 0
private const val PAGE_ROOM = 1
private const val PAGE_PENDING = 2

private fun pageKindOf(s: TogetherStatus): Int =
    when (s) {
        is TogetherStatus.Idle, is TogetherStatus.Ended, is TogetherStatus.Failed -> PAGE_START
        is TogetherStatus.InRoom -> PAGE_ROOM
        else -> PAGE_PENDING
    }

/** Menyambung (buat/gabung), menunggu persetujuan host, atau menyambung ulang: gaya kartu yang sama dengan halaman mulai. */
@Composable
private fun PendingPage(
    model: TogetherModel,
    status: TogetherStatus,
    contentPadding: PaddingValues,
    up: () -> Unit,
    modifier: Modifier,
) {
    // Sama dengan halaman awal supaya bilah nav/mini player tidak berganti bentuk selagi menyambung.
    MvSettingsLikeChrome()
    val c = MvTheme.colors
    val cardShape = RoundedCornerShape(MvTheme.shapes.sheetRadius)
    val code: String?
    val title: String
    val desc: String
    var host = false
    when (status) {
        is TogetherStatus.Connecting -> {
            code = status.code
            title = stringResource(if (code == null) R.string.together_creating else R.string.together_connecting_title)
            desc = stringResource(if (code == null) R.string.together_creating_page_desc else R.string.together_connecting_page_desc)
        }
        is TogetherStatus.Waiting -> {
            code = status.code
            title = stringResource(R.string.together_waiting_title)
            desc = stringResource(R.string.together_waiting_hint)
        }
        is TogetherStatus.Reconnecting -> {
            code = status.code
            host = status.role == TogetherRole.Host
            title = stringResource(R.string.together_reconnecting_title)
            desc = stringResource(R.string.together_reconnecting_page_desc)
        }
        else -> return
    }
    Box(modifier.fillMaxSize().statusBarsPadding()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp,
                )
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TogetherTitleRow()
        Spacer(Modifier.height(24.dp))
        Box(
            Modifier.popIn(key = "pending-hero", fromScale = 0.6f).size(104.dp).clip(CircleShape).background(c.veil(0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            MvSpinner(color = c.ink, size = 44.dp)
        }
        Spacer(Modifier.height(16.dp))
        BasicText(title, style = MvTheme.type.sectionTitle.copy(color = c.ink, textAlign = TextAlign.Center), modifier = Modifier.popIn(key = "pending-title", delayMs = 50, fromScale = 1f, rise = 10.dp))
        Spacer(Modifier.height(8.dp))
        BasicText(desc, style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = TextAlign.Center), modifier = Modifier.popIn(key = "pending-desc", delayMs = 90, fromScale = 1f, rise = 10.dp))
        if (code != null) {
            Spacer(Modifier.height(20.dp))
            Column(
                Modifier.popIn(key = "pending-code", delayMs = 130, fromScale = 0.97f, rise = 12.dp).fillMaxWidth().clip(cardShape).mvSurface(MvSurfaceRole.Raised, cardShape).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicText(stringResource(R.string.together_code_label), style = MvTheme.type.label.copy(color = c.inkMuted))
                BasicText(
                    displayRoomCode(code),
                    style =
                        MvTheme.type.settingsTitle.copy(
                            color = c.ink,
                            letterSpacing = 0.12.em,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            fontFeatureSettings = "tnum",
                        ),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        // Keluar membatalkan permintaan / sambungan; host yang menyambung ulang menutup room.
        MvButton(
            text = stringResource(if (host) R.string.together_close else R.string.together_leave),
            onClick = model::leave,
            modifier = Modifier.fillMaxWidth(),
            variant = MvButtonVariant.Danger,
            large = true,
            leadingIcon = MvIcons.Close,
        )
                    }
        // Hanya tombol kembali yang menempel di atas; judul ikut tergulir bersama isi.
        TogetherBackButton(
            up,
            Modifier.align(Alignment.TopStart).padding(top = contentPadding.calculateTopPadding() + 8.dp + 6.dp, start = 16.dp),
        )
    }
}

@Composable
private fun StartPage(
    model: TogetherModel,
    message: String?,
    contentPadding: PaddingValues,
    up: () -> Unit,
    modifier: Modifier,
) {
    // Halaman awal (Buat/Gabung): nav menciut jadi satu tombol tab dan mini player jadi disc, sama seperti di Pengaturan.
    MvSettingsLikeChrome()
    val c = MvTheme.colors
    val context = LocalContext.current
    // Kode dari tautan gabung (/t/<kode>) terisi di kolom; pengguna tetap harus mengetuk Gabung.
    val offered = remember { model.consumeOfferedCode() }
    // Halaman pertama menampilkan dua pilihan. Tautan undangan langsung memilih mode Gabung.
    var selectedMode by remember { mutableStateOf<TogetherStartMode?>(if (offered != null) TogetherStartMode.Join else null) }
    val joinMode = selectedMode == TogetherStartMode.Join
    // Kembali dari halaman Buat/Gabung = ke pilihan awal (lobi), bukan langsung keluar ke Beranda.
    androidx.activity.compose.BackHandler(enabled = selectedMode != null) { selectedMode = null }
    var code by remember { mutableStateOf(offered ?: "") }
    var codeError by remember { mutableStateOf(false) }
    var codeShake by remember { mutableStateOf(0) }
    var name by remember { mutableStateOf("") }
    var face by remember { mutableStateOf<String?>(null) }
    var roomIsPublic by remember { mutableStateOf(true) }
    var roomTitle by remember { mutableStateOf("") }
    var roomDescription by remember { mutableStateOf("") }
    var roomGuestControl by remember { mutableStateOf(false) }
    var roomGuestRequests by remember { mutableStateOf(true) }
    // Tahap F: bila sedang login dan tidak memilih "tamu", nama + foto akun dipakai (kolom nama/emoji diganti kartu akun).
    val publicRooms by model.publicRooms.collectAsState()
    val publicRoomsLoaded by model.publicRoomsLoaded.collectAsState()
    LaunchedEffect(Unit) {
        while (true) {
            model.refreshPublicRooms()
            delay(15_000)
        }
    }
    val account by model.account.collectAsState()
    val useAccount by model.useAccount.collectAsState()
    val acct = account
    val asAccount = acct != null && useAccount
    val cardShape = RoundedCornerShape(MvTheme.shapes.sheetRadius)
    LaunchedEffect(Unit) {
        model.loadProfile { n, f ->
            name = n
            face = f
        }
    }

    // Pemindai QR (tampilan sendiri): kode terbaca -> ditempel ke kolom, layar baru memuat tiga titik, baru masuk room.
    var scanOpen by remember { mutableStateOf(false) }
    var scanJoinCode by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(scanJoinCode) {
        val scanned = scanJoinCode ?: return@LaunchedEffect
        delay(1500) // beri waktu kode "ditempel" dan titik memuat terlihat
        model.dismiss()
        model.joinRoom(scanned, name, face)
        // Menyambung = halaman Mulai lepas dari komposisi (dialog ikut hilang). Gagal langsung (mis. kode salah) = kembali ke form
        // dengan pesan galatnya; batas waktu menjaga dialog tidak macet bila status tak kunjung berubah.
        kotlinx.coroutines.withTimeoutOrNull(12_000) { model.status.first { it !is TogetherStatus.Idle } }
        scanOpen = false
        scanJoinCode = null
    }
    if (scanOpen) {
        TogetherQrJoinDialog(
            joiningCode = scanJoinCode,
            onScanned = { scanned ->
                code = scanned
                codeError = false
                scanJoinCode = scanned
            },
            onClose = {
                scanOpen = false
                scanJoinCode = null
            },
        )
    }

    if (selectedMode == null) {
        var lobbyTab by remember { mutableStateOf(LobbyTab.Rooms) }
        val chatTab = lobbyTab == LobbyTab.PublicChat
        // Papan ketik terbuka di tab chat: kolom ketik harus menempel TEPAT di atas papan ketik. Disc/mini player aplikasi
        // (naik bersama papan ketik) disembunyikan selama itu supaya tidak menutupi kolom/tombol kirim, dan jarak bawah
        // dok (nav + mini player) dibuang karena dok memang sedang tidak ada di bawah.
        val chatImeUp = chatTab && WindowInsets.ime.getBottom(LocalDensity.current) > 0
        if (chatImeUp) MvHideMiniPlayer()
        Box(modifier.fillMaxSize().statusBarsPadding()) {
            Column(
                // Tab Obrolan publik: halaman tidak digulir (daftar pesan menggulir sendiri) dan menyusut saat papan ketik terbuka.
                Modifier.fillMaxSize().then(if (chatTab) Modifier.imePadding() else Modifier.verticalScroll(rememberScrollState()))
                    .padding(
                        top = contentPadding.calculateTopPadding() + 8.dp,
                        bottom = if (chatImeUp) 0.dp else contentPadding.calculateBottomPadding() + 24.dp,
                    )
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TogetherTitleRow()
                Spacer(Modifier.height(4.dp))
                TogetherLobby(
                    modifier = if (chatTab) Modifier.weight(1f) else Modifier,
                    publicChat = { PublicChatPanel(model, Modifier.fillMaxSize()) },
                    tab = lobbyTab,
                    onTab = { lobbyTab = it },
                    rooms = publicRooms.map { room -> LobbyRoom(room.code, room.title, room.host, room.listeners, room.coverUrl) },
                    roomsLoading = !publicRoomsLoaded,
                    onCreate = { selectedMode = TogetherStartMode.Create; model.offerMode(TogetherStartMode.Create) },
                    onJoinWithCode = { selectedMode = TogetherStartMode.Join; model.offerMode(TogetherStartMode.Join) },
                    onJoinRoom = { room ->
                        code = room.code
                        selectedMode = TogetherStartMode.Join
                        model.offerMode(TogetherStartMode.Join)
                    },
                )
            }
            TogetherBackButton(up, Modifier.align(Alignment.TopStart).padding(top = contentPadding.calculateTopPadding() + 8.dp + 6.dp, start = 16.dp))
        }
        return
    }

    // Umpan balik loading: tombol Buat/Gabung berputar sejak diketuk sampai halaman menyambung (atau gagal / 12 detik).
    var submitting by remember { mutableStateOf(false) }
    val liveStatus by model.status.collectAsState()
    LaunchedEffect(liveStatus) {
        if (liveStatus is TogetherStatus.Failed || liveStatus is TogetherStatus.Ended) submitting = false
    }
    LaunchedEffect(submitting) {
        if (submitting) {
            delay(12_000)
            submitting = false
        }
    }

    fun submit() {
        if (submitting) return
        if (!joinMode) {
            submitting = true
            model.dismiss()
            model.createRoom(name, face, roomIsPublic, roomTitle, roomDescription, guestControl = roomGuestControl, guestRequests = roomGuestRequests)
        } else if (normalizeRoomCode(code) == null) {
            codeError = true
            codeShake++
        } else {
            submitting = true
            model.dismiss()
            model.joinRoom(code, name, face)
        }
    }

    fun paste() {
        val normalized = readClipboard(context)?.let { extractRoomCode(it) }
        if (normalized != null) {
            code = normalized
            codeError = false
        } else {
            codeError = true
            codeShake++
        }
    }

    Box(modifier.fillMaxSize().statusBarsPadding()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp,
                )
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TogetherTitleRow()
        Spacer(Modifier.height(24.dp))
        Box(
            Modifier.popIn(key = "start-hero", fromScale = 0.6f).size(104.dp).clip(CircleShape).background(c.veil(0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            MvIcon(if (joinMode) PlayerIcons.Users else PlayerIcons.Plus, contentDescription = null, tint = c.ink, size = 44.dp)
        }
        Spacer(Modifier.height(16.dp))
        BasicText(
            stringResource(if (joinMode) R.string.together_join_title else R.string.together_create),
            style = MvTheme.type.sectionTitle.copy(color = c.ink, textAlign = TextAlign.Center),
            modifier = Modifier.popIn(key = "start-title", delayMs = 50, fromScale = 1f, rise = 10.dp),
        )
        Spacer(Modifier.height(8.dp))
        BasicText(
            stringResource(if (joinMode) R.string.together_join_page_desc else R.string.together_create_page_desc),
            style = MvTheme.type.body.copy(color = c.inkMuted, textAlign = TextAlign.Center),
            modifier = Modifier.popIn(key = "start-desc", delayMs = 90, fromScale = 1f, rise = 10.dp),
        )
        if (message != null) {
            Spacer(Modifier.height(16.dp))
            BasicText(
                message,
                style = MvTheme.type.caption.copy(color = c.danger, textAlign = TextAlign.Center),
                modifier = Modifier.popIn(key = message, fromScale = 1f, rise = 6.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Column(
            Modifier.popIn(key = "start-card", delayMs = 130, fromScale = 0.97f, rise = 14.dp).fillMaxWidth().clip(cardShape).mvSurface(MvSurfaceRole.Raised, cardShape).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (asAccount && acct != null) {
                AccountIdentityRow(acct)
                AccountSwitchLink(stringResource(R.string.together_acct_use_guest)) { model.setUseAccount(false) }
            } else {
                OutlinedField(
                    value = name,
                    placeholder = stringResource(R.string.together_name_placeholder),
                    icon = HomeIcons.UserRound,
                    // Nama depan saja: spasi tidak bisa diketik.
                    onValueChange = { name = it.filterNot { ch -> ch.isWhitespace() }.take(TOGETHER_MAX_NAME) },
                    capitalization = KeyboardCapitalization.Words,
                    onDone = {},
                    trailingIcon = if (name.isNotEmpty()) MvIcons.Close else null,
                    trailingDescription = stringResource(R.string.together_clear),
                    onTrailing = { name = "" },
                )
                FaceGrid(name = name, face = face, onFace = { face = it })
                if (acct != null) {
                    AccountSwitchLink(stringResource(R.string.together_acct_use_account, firstNameOf(acct.displayName) ?: acct.displayName)) {
                        model.setUseAccount(true)
                    }
                }
            }
            if (!joinMode) {
                OutlinedField(
                    value = roomTitle,
                    placeholder = "Nama room (opsional)",
                    icon = PlayerIcons.Users,
                    onValueChange = { roomTitle = it.filterNot { ch -> ch.isISOControl() }.take(80) },
                    capitalization = KeyboardCapitalization.Sentences,
                    onDone = {},
                    trailingIcon = if (roomTitle.isNotEmpty()) MvIcons.Close else null,
                    trailingDescription = "Hapus nama room",
                    onTrailing = { roomTitle = "" },
                )
                OutlinedField(
                    value = roomDescription,
                    placeholder = "Deskripsi room (opsional)",
                    icon = PlayerIcons.Users,
                    onValueChange = { roomDescription = it.filterNot { ch -> ch.isISOControl() }.take(240) },
                    capitalization = KeyboardCapitalization.Sentences,
                    onDone = {},
                    trailingIcon = if (roomDescription.isNotEmpty()) MvIcons.Close else null,
                    trailingDescription = "Hapus deskripsi room",
                    onTrailing = { roomDescription = "" },
                )
                if (roomTitle.isNotBlank() || roomDescription.isNotBlank()) {
                    Column(
                        Modifier.fillMaxWidth().clip(cardShape).background(c.veil(0.07f)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        BasicText(roomTitle.ifBlank { "Dengar bersama" }, style = MvTheme.type.bodyMedium.copy(color = c.ink))
                        if (roomDescription.isNotBlank()) BasicText(roomDescription, style = MvTheme.type.caption.copy(color = c.inkMuted))
                        BasicText("Preview identitas room", style = MvTheme.type.caption.copy(color = c.inkMuted))
                    }
                }
                MvSettingSwitchRow(
                    checked = roomIsPublic,
                    onCheckedChange = { roomIsPublic = it },
                    icon = PlayerIcons.Users,
                    label = stringResource(R.string.together_room_public_title),
                    hint = stringResource(if (roomIsPublic) R.string.together_room_public_hint else R.string.together_room_private_hint),
                )
                MvSettingSwitchRow(
                    checked = roomGuestControl,
                    onCheckedChange = { roomGuestControl = it },
                    icon = PlayerIcons.Users,
                    label = stringResource(R.string.together_room_guest_control_title),
                    hint = stringResource(if (roomGuestControl) R.string.together_room_guest_control_on_hint else R.string.together_room_guest_control_off_hint),
                )
                MvSettingSwitchRow(
                    checked = roomGuestRequests,
                    onCheckedChange = { roomGuestRequests = it },
                    icon = PlayerIcons.Users,
                    label = stringResource(R.string.together_room_requests_title),
                    hint = stringResource(if (roomGuestRequests) R.string.together_room_requests_on_hint else R.string.together_room_requests_off_hint),
                )
            }
            if (joinMode) {
                Box(Modifier.shakeOnTrigger(codeShake)) {
                    OutlinedField(
                        value = code,
                        placeholder = stringResource(R.string.together_code_placeholder),
                        icon = PlayerIcons.Users,
                        // Huruf/angka saja, maks. 6 karakter berarti (spasi dan tanda hubung diabaikan).
                        onValueChange = {
                            code = it.filter { ch -> ch.isLetterOrDigit() }.take(TOGETHER_ROOM_CODE_LENGTH)
                            codeError = false
                        },
                        capitalization = KeyboardCapitalization.Characters,
                        onDone = ::submit,
                        trailingIcon = if (code.isEmpty()) LibraryIcons.Copy else null,
                        trailingDescription = stringResource(R.string.together_paste),
                        onTrailing = ::paste,
                    )
                }
                if (codeError) {
                    BasicText(stringResource(R.string.together_fail_bad_code), style = MvTheme.type.caption.copy(color = c.danger), modifier = Modifier.popIn(key = codeShake, fromScale = 1f, rise = 6.dp))
                } else if (offered != null) {
                    BasicText(stringResource(R.string.together_link_prefilled), style = MvTheme.type.caption.copy(color = c.inkMuted))
                }
            }
            if (joinMode) {
                MvButton(
                    text = stringResource(R.string.together_scan_button),
                    onClick = { scanJoinCode = null; scanOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                    variant = MvButtonVariant.Secondary,
                    large = true,
                    leadingIcon = TogetherQrIcon,
                )
            }
            val joining = joinMode
            MvButton(
                text = stringResource(if (joining) R.string.together_join else R.string.together_create_short),
                onClick = ::submit,
                modifier = Modifier.fillMaxWidth(),
                enabled = !joining || code.length == TOGETHER_ROOM_CODE_LENGTH,
                large = true,
                leadingIcon = if (joining) null else PlayerIcons.Plus,
                loading = submitting,
            )
        }
                    }
        // Hanya tombol kembali yang menempel di atas; judul ikut tergulir bersama isi.
        TogetherBackButton(
            { selectedMode = null },
            Modifier.align(Alignment.TopStart).padding(top = contentPadding.calculateTopPadding() + 8.dp + 6.dp, start = 16.dp),
        )
    }
}

/** Tahap F: baris identitas akun (foto + nama depan + keterangan) menggantikan kolom nama + emoji bagi pengguna yang login. */
@Composable
private fun AccountIdentityRow(info: TogetherAccountInfo) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.control
    Row(
        Modifier.fillMaxWidth().clip(shape).border(1.dp, c.line, shape).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProfileAvatar(photoUrl = info.photoUrl, name = info.displayName, size = 48.dp, description = info.displayName)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                firstNameOf(info.displayName) ?: info.displayName,
                style = MvTheme.type.bodyMedium.copy(color = c.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(stringResource(R.string.together_acct_hint), style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
    }
}

/** Tautan kecil pengganti identitas (akun <-> tamu) di bawah kolom profil. */
@Composable
private fun AccountSwitchLink(
    text: String,
    onClick: () -> Unit,
) {
    BasicText(
        text,
        style = MvTheme.type.caption.copy(color = MvTheme.colors.accent),
        modifier = Modifier.mvTap(0.96f, onClick = onClick).padding(vertical = 4.dp),
    )
}

/** Kolom bergaris tepi (gaya kolom "Username"/"Room code"): ikon di kiri, teks, aksi kecil di kanan. */
@Composable
private fun OutlinedField(
    value: String,
    placeholder: String,
    icon: ImageVector,
    onValueChange: (String) -> Unit,
    capitalization: KeyboardCapitalization,
    onDone: () -> Unit,
    trailingIcon: ImageVector? = null,
    trailingDescription: String = "",
    onTrailing: () -> Unit = {},
) {
    val c = MvTheme.colors
    val shape = MvTheme.shapes.control
    Row(
        Modifier.fillMaxWidth().clip(shape).border(1.dp, c.line, shape).padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIcon(icon, contentDescription = null, tint = c.inkMuted)
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) BasicText(placeholder, style = MvTheme.type.body.copy(color = c.inkMuted))
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = capitalization, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                textStyle = MvTheme.type.body.copy(color = c.ink),
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (trailingIcon != null) TrailingIcon(trailingIcon, trailingDescription, onTrailing)
    }
}

@Composable
private fun TrailingIcon(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(32.dp).mvTap(0.85f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(icon, contentDescription = description, tint = MvTheme.colors.inkMuted, size = 20.dp)
    }
}

// ---------------------------------------------------------------- di room (halaman)

/**
 * Halaman di dalam room (gaya kartu): kartu kode room (Copy link / Copy code / Bagikan), kontrol host, kartu anggota
 * dengan avatar, tombol merah Keluar/Tutup room. Logika sama dengan lembar lama; hanya tampilannya.
 */
/**
 * Halaman room: satu kolom tanpa kartu bertumpuk. Bilah atas (kembali, kode room, menu) -> pemutar ringkas ->
 * deretan aksi -> baris avatar -> panel chat (room / publik) yang mengisi sisa layar.
 * Kode room/undang, antrean, kelola host, volume, laporan diagnostik, dan keluar dipindah ke popup.
 */
@Composable
private fun RoomPage(
    model: TogetherModel,
    s: TogetherStatus.InRoom,
    contentPadding: PaddingValues,
    up: () -> Unit,
    modifier: Modifier,
    onOpenQueue: () -> Unit,
    onOpenPlayer: () -> Unit = {},
    movingCover: (@Composable BoxScope.() -> Unit)? = null,
    sheet: PlayerSheetState? = null,
) {
    // Room punya pemutar sendiri (NowPlayingStrip): mini player/disc aplikasi disembunyikan selama halaman ini tampil.
    MvHideMiniPlayer()
    // Room tanpa bilah nav bawah: turun keluar layar (animasi seperti saat pemutar penuh dibuka), isi room melebar ke bawah.
    MvHideBottomNav()
    val c = MvTheme.colors
    val appContext = LocalContext.current
    val outOfSync by model.outOfSync.collectAsState()
    val unavailable by model.trackUnavailable.collectAsState()
    val suggestions by model.suggestions.collectAsState()
    val queueView by model.queueView.collectAsState()
    val nowPlaying by model.nowPlaying.collectAsState()
    val playing by model.nowPlayingActive.collectAsState()
    val trackLoading by model.nowPlayingLoading.collectAsState()
    val isHost = s.role == TogetherRole.Host
    var expanded by remember { mutableStateOf<String?>(null) }
    var showInvite by remember { mutableStateOf(false) }
    var showManage by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }
    var showRemove by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showNewCode by remember { mutableStateOf(false) }
    var songPage by remember { mutableStateOf(false) }
    // Tab panel chat: false = Chat room, true = Chat publik.
    var publicChat by remember { mutableStateOf(false) }
    val requestsAllowed by model.guestRequestsAllowed.collectAsState()
    // Nama room: dari host; kosong = "<nama host>'s room".
    val hostName = s.members.firstOrNull { it.role == TogetherRole.Host }?.name.orEmpty()
    val roomTitle = s.title.ifBlank { stringResource(R.string.together_room_default_title, hostName.ifBlank { stringResource(R.string.together_role_host) }) }
    // Host memutar kode: kabari sekali saat kode berganti (bukan saat pertama tampil).
    val newCodeDone = stringResource(R.string.together_new_code_done)
    var shownCode by remember { mutableStateOf(s.code) }
    LaunchedEffect(s.code) {
        if (s.code != shownCode) {
            shownCode = s.code
            if (isHost) Toast.makeText(appContext, newCodeDone, Toast.LENGTH_SHORT).show()
        }
    }
    // Kode "berdenyut" sekali tiap disalin (skala di fase gambar saja, tanpa rekomposisi).
    val roomMotion = MvTheme.motion
    val codeScale = remember { Animatable(1f) }
    var copyPulse by remember { mutableStateOf(0) }
    LaunchedEffect(copyPulse) {
        if (copyPulse > 0 && !roomMotion.reduce) {
            codeScale.animateTo(1.08f, tween(90))
            codeScale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium))
        }
    }
    val cardShape = RoundedCornerShape(MvTheme.shapes.sheetRadius)
    val codeCopied = stringResource(R.string.together_copied)
    val linkCopied = stringResource(R.string.together_link_copied)
    val shareText = stringResource(R.string.together_share_text, togetherJoinUrl(s.code), displayRoomCode(s.code))
    // Host: kirim tautan gabung ke chat publik, dari dialog Undang. Hanya untuk room yang tampil di Room aktif.
    val roomScope = rememberCoroutineScope()
    val publicShareText = stringResource(R.string.together_share_public_text, togetherJoinUrl(s.code))
    val shareSent = stringResource(R.string.together_share_public_sent)
    val shareNeedAccount = stringResource(R.string.together_share_public_need_account)
    val sharePrivate = stringResource(R.string.together_share_public_private)
    val shareFailed = stringResource(R.string.together_share_public_failed)
    val shareToPublicChat: () -> Unit = {
        if (!s.isPublic) {
            Toast.makeText(appContext, sharePrivate, Toast.LENGTH_SHORT).show()
        } else {
            roomScope.launch {
                val message =
                    when (val result = model.shareRoomToPublicChat(s.code, publicShareText)) {
                        RoomShareResult.Sent -> shareSent
                        RoomShareResult.NeedAccount -> shareNeedAccount
                        RoomShareResult.Failed -> shareFailed
                        is RoomShareResult.Cooldown -> appContext.getString(R.string.together_share_public_cooldown, result.minutes)
                    }
                Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val stateLabel =
        when {
            nowPlaying == null -> stringResource(R.string.together_nothing_playing)
            !isHost && s.syncing -> stringResource(R.string.together_syncing)
            trackLoading -> stringResource(R.string.together_state_loading)
            playing -> stringResource(R.string.together_state_playing)
            else -> stringResource(R.string.together_state_paused)
        }
    val pendingForHost = if (isHost) s.requests.size + suggestions.size else 0

    // Halaman request/tambah lagu: halaman sendiri (cari lagu, kirim). Di dalam layar yang sama, jadi mini player tetap tersembunyi dan Back kembali ke room.
    BackHandler(enabled = songPage) { songPage = false }
    AnimatedContent(
        targetState = songPage,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            val into = targetState
            (
                fadeIn(tween(roomMotion.ms(roomMotion.emphasizedMs), delayMillis = roomMotion.ms(60), easing = roomMotion.standard)) +
                    slideInHorizontally(tween(roomMotion.ms(roomMotion.surfaceMs), easing = roomMotion.hero)) { w -> if (roomMotion.reduce) 0 else if (into) w / 6 else -w / 6 }
            ) togetherWith fadeOut(tween(roomMotion.ms(roomMotion.quickMs))) using SizeTransform(clip = false) { _, _ -> snap() }
        },
        label = "room-song-page",
    ) { showSongs ->
        if (showSongs) {
            SongRequestPage(
                model = model,
                asHost = isHost,
                contentPadding = contentPadding,
                onBack = { songPage = false },
            )
        } else {
        // Tata letak ringkas supaya seluruh room muat satu layar tanpa gulir (pemutar, Up next, aksi, anggota, chat).
        // Papan ketik terbuka: halaman menyusut ke atas papan ketik (imePadding), bagian atas (pemutar, aksi, anggota) dilipat
        // supaya daftar chat dan kolom ketik tetap punya tempat dan menempel tepat di atas papan ketik.
        val imeUp = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        Column(
            modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .padding(
                    top = contentPadding.calculateTopPadding() + 4.dp,
                    bottom = if (imeUp) 0.dp else contentPadding.calculateBottomPadding() + 8.dp,
                )
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Menu titik tiga: dropdown yang menempel di bawah tombolnya (bukan dialog tengah layar).
            // Host: pengaturan room (centang = aktif), kelola anggota, tutup room. Tamu: volume, keluar.
            Box(Modifier.fillMaxWidth()) {
                RoomHeader(title = roomTitle, code = s.code, up = up, onMenu = { showMenu = true })
                if (showMenu) {
                    val shareVolume by model.shareVolume.collectAsState()
                    val followVolume by model.followVolume.collectAsState()
                    RoomMenuDropdown(onDismiss = { showMenu = false }) {
                        if (isHost) {
                            val autoJoin by model.autoApproveJoin.collectAsState()
                            val autoSuggest by model.autoApproveSuggestions.collectAsState()
                            val hostIsAccount = s.members.firstOrNull { it.id == s.you }?.acct == true
                            RoomMenuSection(stringResource(R.string.together_menu_section_room), first = true)
                            RoomMenuRow(
                                label = stringResource(R.string.together_menu_room_name),
                                trailingIcon = LibraryIcons.Pencil,
                                onClick = { showMenu = false; showRename = true },
                            )
                            RoomMenuRow(stringResource(R.string.together_room_public_title), checked = s.isPublic, onClick = { model.setRoomPublic(!s.isPublic) })
                            RoomMenuSection(stringResource(R.string.together_menu_section_access))
                            RoomMenuRow(stringResource(R.string.together_auto_join_label), checked = autoJoin, onClick = { model.setAutoApproveJoin(!autoJoin) })
                            if (hostIsAccount || s.accountsOnly) {
                                RoomMenuRow(stringResource(R.string.together_accounts_only_label), checked = s.accountsOnly, onClick = { model.setAccountsOnly(!s.accountsOnly) })
                            }
                            RoomMenuRow(stringResource(R.string.together_auto_suggest_label), checked = autoSuggest, onClick = { model.setAutoApproveSuggestions(!autoSuggest) })
                            RoomMenuRow(stringResource(R.string.together_menu_guest_requests), checked = s.guestRequests, onClick = { model.setGuestRequests(!s.guestRequests) })
                            // Saklar chat room: sebelumnya hanya ada di HostSettingsDialog (TogetherSheet.kt) yang tidak pernah dipanggil, jadi host
                            // yang room-nya terlanjur chat-mati (status dari server) tidak punya cara menyalakannya lagi.
                            RoomMenuRow(stringResource(R.string.together_chat_toggle_label), checked = s.chatEnabled, onClick = { model.setChatEnabled(!s.chatEnabled) })
                            RoomMenuSection(stringResource(R.string.together_menu_section_music))
                            RoomMenuRow(stringResource(R.string.together_menu_guest_control), checked = s.guestControl, onClick = { model.setGuestControl(!s.guestControl) })
                            RoomMenuRow(stringResource(R.string.together_share_volume_label), checked = shareVolume, onClick = { model.setShareVolume(!shareVolume) })
                            RoomMenuSection(stringResource(R.string.together_menu_section_manage))
                            RoomMenuRow(
                                label = stringResource(R.string.together_remove_member),
                                trailingIcon = PlayerIcons.Users,
                                enabled = s.members.any { it.id != s.you && it.role != TogetherRole.Host },
                                onClick = { showMenu = false; showRemove = true },
                            )
                            RoomMenuRow(
                                label = stringResource(R.string.together_menu_new_code),
                                trailingIcon = LibraryIcons.Refresh,
                                onClick = { showMenu = false; showNewCode = true },
                            )
                            Spacer(Modifier.height(4.dp))
                            RoomMenuRow(
                                label = stringResource(R.string.together_close),
                                trailingIcon = MvIcons.Close,
                                danger = true,
                                onClick = { showMenu = false; model.leave() },
                            )
                        } else {
                            RoomMenuRow(stringResource(R.string.together_follow_volume_label), checked = followVolume, onClick = { model.setFollowVolume(!followVolume) })
                            Spacer(Modifier.height(6.dp))
                            RoomMenuRow(
                                label = stringResource(R.string.together_leave),
                                trailingIcon = MvIcons.Close,
                                danger = true,
                                onClick = { showMenu = false; model.leave() },
                            )
                        }
                    }
                }
            }

            if (!imeUp) {
            NowPlayingStrip(
                model = model,
                onOpenPlayer = onOpenPlayer,
                track = nowPlaying,
                playing = playing,
                loading = trackLoading || (!isHost && s.syncing),
                stateLabel = stateLabel,
                cardShape = cardShape,
                movingCover = movingCover,
                sheet = sheet,
                modifier = Modifier.popIn(key = "room-player", fromScale = 0.97f, rise = 12.dp),
            )

            // Catatan keadaan (koneksi lemah, lagu tidak ada, tidak sinkron, aturan room)
            val notes =
                buildList {
                    if (s.weakConnection) add(stringResource(R.string.together_weak) to true)
                    if (!isHost && unavailable) add(stringResource(R.string.together_unavailable) to false)
                    if (!isHost && outOfSync) add(stringResource(R.string.together_out_of_sync_hint) to false)
                    if (!isHost && s.approval) add(stringResource(R.string.together_approval_guest_hint) to false)
                }
            notes.forEach { (text, error) ->
                // key(text): catatan baru muncul dengan animasi tipis, yang lama tidak mengulang.
                key(text) {
                    BasicText(
                        text,
                        style = MvTheme.type.caption.copy(color = if (error) c.danger else c.inkMuted),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.popIn(key = text, fromScale = 1f, rise = 6.dp),
                    )
                }
            }

            // Aksi (tanpa gulir). Host: Up next / [Tambah lagu | Permintaan] / Undang. Tamu: Up next / [Minta lagu | Undang].
            RoomPill(
                label = stringResource(R.string.together_up_next),
                icon = PlayerIcons.ListMusic,
                onClick = { if (queueView != null) onOpenQueue() },
                enabled = queueView != null,
                modifier = Modifier.fillMaxWidth(),
            )
            if (isHost) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RoomPill(stringResource(R.string.together_add_song), LibraryIcons.Plus, onClick = { songPage = true }, modifier = Modifier.weight(1f))
                    RoomPill(stringResource(R.string.together_requests_chip), PlayerIcons.Users, onClick = { showManage = true }, badge = pendingForHost, modifier = Modifier.weight(1f))
                }
                RoomPill(stringResource(R.string.together_invite), PlayerIcons.Share, onClick = { showInvite = true }, modifier = Modifier.fillMaxWidth())
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (requestsAllowed) {
                        RoomPill(stringResource(R.string.together_request_song), LibraryIcons.Plus, onClick = { songPage = true }, modifier = Modifier.weight(1f))
                    }
                    RoomPill(stringResource(R.string.together_invite), PlayerIcons.Share, onClick = { showInvite = true }, modifier = Modifier.weight(1f))
                }
            }

            // Anggota: satu baris yang selalu muat lebarnya. Yang tidak muat diringkas jadi lingkaran "+N" (membuka daftar penuh).
            val ordered = s.members.sortedBy { if (it.role == TogetherRole.Host) 0 else 1 }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val slot = 64.dp
                val maxSlots = (maxWidth / slot).toInt().coerceAtLeast(2)
                val overflow = ordered.size > maxSlots
                val shown = if (overflow) ordered.take(maxSlots - 1) else ordered
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    shown.forEachIndexed { i, m ->
                        val manageable = isHost && m.role != TogetherRole.Host && m.id != s.you
                        // key(id): anggota baru muncul dengan animasi, yang sudah ada tidak mengulang saat urutan berubah.
                        key(m.id) {
                            MemberAvatar(
                                member = m,
                                isYou = m.id == s.you,
                                onClick = if (manageable) ({ expanded = if (expanded == m.id) null else m.id }) else null,
                                modifier = Modifier.popIn(key = m.id, delayMs = minOf(i, 6) * 45, fromScale = 0.7f),
                                compact = true,
                            )
                        }
                    }
                    if (overflow) {
                        MoreMembersBubble(count = ordered.size - shown.size, onClick = { showMembers = true })
                    }
                }
            }

            }

            // Chat mengisi sisa layar. Dua pil di atas: Chat room / Chat publik.
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .popIn(key = "room-chat", delayMs = 70, fromScale = 0.98f, rise = 12.dp)
                    .clip(cardShape)
                    .mvSurface(MvSurfaceRole.Raised, cardShape),
            ) {
                ChatTabPills(
                    publicSelected = publicChat,
                    onSelect = { publicChat = it },
                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp),
                )
                if (!publicChat) {
                    RoomChatPanel(model, s, Modifier.weight(1f).fillMaxWidth())
                } else {
                    PublicChatPanel(model, Modifier.weight(1f).fillMaxWidth(), canJoinRooms = false)
                }
            }
        }

        }
    }

    // Ganti nama room (host). Kosong = kembali ke nama bawaan.
    if (showRename && isHost) {
        var draft by remember { mutableStateOf(s.title) }
        val save = {
            showRename = false
            model.setRoomTitle(draft)
        }
        RoomDialog(onDismiss = { showRename = false }, onBack = { showRename = false; showMenu = true }) {
            BasicText(
                stringResource(R.string.together_rename_title),
                style = MvTheme.type.emptyTitle.copy(color = c.ink),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { heading() },
            )
            BasicText(
                stringResource(R.string.together_rename_hint),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                OutlinedField(
                    value = draft,
                    placeholder = roomTitle,
                    icon = LibraryIcons.Pencil,
                    onValueChange = { draft = it.filterNot { ch -> ch.isISOControl() }.take(TOGETHER_MAX_ROOM_TITLE) },
                    capitalization = KeyboardCapitalization.Sentences,
                    onDone = save,
                    trailingIcon = if (draft.isNotEmpty()) MvIcons.Close else null,
                    trailingDescription = stringResource(R.string.together_clear),
                    onTrailing = { draft = "" },
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MvButton(
                    stringResource(R.string.together_rename_cancel),
                    onClick = { showRename = false },
                    modifier = Modifier.weight(1f),
                    variant = MvButtonVariant.Secondary,
                )
                MvButton(
                    stringResource(R.string.together_rename_save),
                    onClick = save,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    // Kode baru (host): konfirmasi dulu, karena kode/tautan/QR lama langsung tidak berlaku.
    if (showNewCode && isHost) {
        RoomDialog(onDismiss = { showNewCode = false }, onBack = { showNewCode = false; showMenu = true }) {
            BasicText(
                stringResource(R.string.together_new_code_title),
                style = MvTheme.type.emptyTitle.copy(color = c.ink),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { heading() },
            )
            BasicText(
                stringResource(R.string.together_new_code_message),
                style = MvTheme.type.caption.copy(color = c.inkMuted),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MvButton(
                    stringResource(R.string.together_new_code_cancel),
                    onClick = { showNewCode = false },
                    modifier = Modifier.weight(1f),
                    variant = MvButtonVariant.Secondary,
                )
                MvButton(
                    stringResource(R.string.together_new_code_confirm),
                    onClick = {
                        showNewCode = false
                        model.requestNewCode()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    // Keluarkan anggota: pilih dari daftar (selain host dan diri sendiri).
    if (showRemove && isHost) {
        RoomDialog(onDismiss = { showRemove = false }, onBack = { showRemove = false; showMenu = true }) {
            BasicText(
                stringResource(R.string.together_remove_member),
                style = MvTheme.type.emptyTitle.copy(color = c.ink),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { heading() },
            )
            s.members.filter { it.id != s.you && it.role != TogetherRole.Host }.forEach { m ->
                MvSheetAction(
                    label = stringResource(R.string.together_kick, m.name),
                    hint = stringResource(R.string.together_kick_hint),
                    icon = MvIcons.Close,
                    danger = true,
                    onClick = {
                        showRemove = false
                        model.kick(m.id)
                    },
                )
            }
        }
    }

    // Undang: kode room + salin tautan / salin kode / bagikan / QR.
    if (showInvite) {
        RoomDialog(onDismiss = { showInvite = false }) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicText(stringResource(R.string.together_code_label), style = MvTheme.type.label.copy(color = c.inkMuted))
                BasicText(
                    displayRoomCode(s.code),
                    style =
                        MvTheme.type.settingsTitle.copy(
                            color = c.ink,
                            letterSpacing = 0.12.em,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            fontFeatureSettings = "tnum",
                        ),
                    modifier = Modifier.graphicsLayer {
                        scaleX = codeScale.value
                        scaleY = codeScale.value
                    },
                )
                BasicText(
                    when {
                        isHost -> stringResource(R.string.together_host_hint)
                        outOfSync -> stringResource(R.string.together_out_of_sync)
                        s.syncing -> stringResource(R.string.together_syncing)
                        else -> stringResource(R.string.together_guest_hint)
                    },
                    style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center),
                )
                // QR langsung tampil di sini (tanpa tombol "Show QR code"); latar putih supaya mudah dipindai di tema gelap.
                val inviteUrl = togetherJoinUrl(s.code)
                val qrBitmap = remember(inviteUrl) { createInviteQrBitmap(inviteUrl) }
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.together_qr_title),
                        modifier = Modifier.size(176.dp).clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Fit,
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MvButton(
                    stringResource(R.string.together_copy_link),
                    onClick = {
                        copyToClipboard(appContext, togetherJoinUrl(s.code))
                        copyPulse++
                        Toast.makeText(appContext, linkCopied, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    variant = MvButtonVariant.Secondary,
                )
                MvButton(
                    stringResource(R.string.together_copy),
                    onClick = {
                        copyToClipboard(appContext, s.code.uppercase())
                        copyPulse++
                        Toast.makeText(appContext, codeCopied, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    variant = MvButtonVariant.Secondary,
                    leadingIcon = LibraryIcons.Copy,
                )
            }
            MvButton(
                stringResource(R.string.together_share),
                onClick = { sendLinkText(appContext, shareText) },
                modifier = Modifier.fillMaxWidth(),
                variant = MvButtonVariant.Secondary,
                leadingIcon = PlayerIcons.Share,
            )
            // Host: kirim tautan ke chat publik (kartu room muncul di sana). Aktif hanya bila room tampil di Room aktif; kalau tidak, toast petunjuk.
            if (isHost) {
                MvButton(
                    stringResource(R.string.together_menu_share_public),
                    onClick = { showInvite = false; shareToPublicChat() },
                    modifier = Modifier.fillMaxWidth(),
                    variant = MvButtonVariant.Secondary,
                    leadingIcon = PlayerIcons.Share,
                )
            }
            val friendLinks by id.my.aurely.app.friends.Friends.links.collectAsState()
            if (friendLinks.any { it.accepted }) {
                BasicText(stringResource(R.string.friends_invite), style = MvTheme.type.label.copy(color = c.inkMuted))
                id.my.aurely.app.ui.friends.FriendPicker(stringResource(R.string.friends_invite_short)) { id.my.aurely.app.friends.Friends.invite(it) }
            }
        }
    }

    // Kelola (host): permintaan gabung, saran lagu, pengaturan room.
    if (showManage && isHost) {
        Dialog(onDismissRequest = { showManage = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .clip(cardShape)
                    .mvSurface(MvSurfaceRole.Raised, cardShape)
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp),
            ) {
                PopupBackBar({ showManage = false })
                val songRequests by model.songRequests.collectAsState()
                val autoSuggestNow by model.autoApproveSuggestions.collectAsState()
                HostControls(model, s, suggestions, songRequests, autoSuggestNow)
            }
        }
    }

    // Daftar anggota penuh (dari lingkaran "+N"): kisi 3 kolom, bergulir di dalam popup.
    if (showMembers) {
        RoomDialog(onDismiss = { showMembers = false }) {
            BasicText(
                stringResource(R.string.together_members, s.members.size),
                style = MvTheme.type.emptyTitle.copy(color = c.ink),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).semantics { heading() },
            )
            Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                s.members.sortedBy { if (it.role == TogetherRole.Host) 0 else 1 }.chunked(3).forEach { rowMembers ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        rowMembers.forEach { m ->
                            val manageable = isHost && m.role != TogetherRole.Host && m.id != s.you
                            MemberAvatar(
                                member = m,
                                isYou = m.id == s.you,
                                onClick = if (manageable) ({ showMembers = false; expanded = m.id }) else null,
                            )
                        }
                        repeat(3 - rowMembers.size) { Spacer(Modifier.width(76.dp)) }
                    }
                }
            }
        }
    }

    // Kelola anggota (host mengetuk avatar): popup, bukan daftar di dalam kartu.
    val target = s.members.firstOrNull { it.id == expanded }
    if (isHost && target != null) {
        RoomDialog(onDismiss = { expanded = null }) {
            BasicText(
                target.name,
                style = MvTheme.type.emptyTitle.copy(color = c.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            MvSheetAction(
                label = stringResource(R.string.together_make_host, target.name),
                hint = stringResource(R.string.together_make_host_hint),
                icon = PlayerIcons.Users,
                onClick = {
                    expanded = null
                    model.transfer(target.id)
                },
            )
            MvSheetAction(
                label = stringResource(if (target.muted) R.string.together_member_unmute else R.string.together_member_mute, target.name),
                hint = stringResource(if (target.muted) R.string.together_member_unmute_hint else R.string.together_member_mute_hint),
                icon = if (target.muted) PlayerIcons.Volume2 else PlayerIcons.VolumeX,
                onClick = {
                    expanded = null
                    model.setMuted(target.id, !target.muted)
                },
            )
            MvSheetAction(
                label = stringResource(R.string.together_kick, target.name),
                hint = stringResource(R.string.together_kick_hint),
                icon = MvIcons.Close,
                danger = true,
                onClick = {
                    expanded = null
                    model.kick(target.id)
                },
            )
        }
    }
}

/**
 * Halaman request lagu (tamu) / tambah lagu (host): cari lagu lalu kirim. Tamu: tiap baris "Kirim" = saran ke host
 * (host memutuskan). Host: "Tambah" = langsung ke akhir antrean room. Pencarian lewat Deezer (jeda ketik 350 ms).
 * Baris yang sudah dikirim/ditambahkan berubah jadi centang supaya tidak terkirim dua kali.
 */
@Composable
private fun SongRequestPage(
    model: TogetherModel,
    asHost: Boolean,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
) {
    val c = MvTheme.colors
    val context = LocalContext.current
    val api = remember { (context.applicationContext as AurelyApp).deezerApi }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val done = remember { mutableStateMapOf<Any, Boolean>() }
    val sentText = stringResource(R.string.together_suggest_sent)
    val failedText = stringResource(R.string.together_suggest_failed)
    val dupText = stringResource(R.string.together_host_add_none)

    // Jeda ketik: kueri berubah lagi sebelum 350 ms = pencarian sebelumnya dibatalkan oleh LaunchedEffect.
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            results = emptyList()
            loading = false
            failed = false
            return@LaunchedEffect
        }
        loading = true
        failed = false
        delay(350)
        when (val r = api.searchTracks(q, 20)) {
            is Outcome.Ok -> results = r.value
            else -> {
                results = emptyList()
                failed = true
            }
        }
        loading = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 16.dp)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            TogetherBackButton(onBack)
            BasicText(
                stringResource(if (asHost) R.string.together_song_title_host else R.string.together_song_title_guest),
                style = MvTheme.type.sectionTitle.copy(color = c.ink),
                modifier = Modifier.padding(start = 12.dp).semantics { heading() },
            )
        }
        if (!asHost) {
            BasicText(stringResource(R.string.together_suggest_hint), style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
        // Kolom cari
        Row(
            Modifier.fillMaxWidth().height(48.dp).clip(CircleShape).background(c.veil(0.08f)).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MvIcon(MvIcons.Search, contentDescription = null, tint = c.inkMuted)
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    BasicText(stringResource(R.string.together_song_search_hint), style = MvTheme.type.body.copy(color = c.inkMuted))
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MvTheme.type.body.copy(color = c.ink),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                Box(Modifier.size(32.dp).clip(CircleShape).mvTap(0.88f, onClick = { query = "" }), contentAlignment = Alignment.Center) {
                    MvIcon(MvIcons.Close, contentDescription = null, tint = c.inkMuted)
                }
            }
        }
        // Isi: kosong / memuat / gagal / tidak ada / hasil
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                query.trim().length < 2 ->
                    BasicText(
                        stringResource(R.string.together_song_empty),
                        style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center),
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
                loading && results.isEmpty() -> MvSpinner(color = c.inkMuted, size = 24.dp, modifier = Modifier.align(Alignment.Center))
                failed ->
                    BasicText(
                        stringResource(R.string.together_song_error),
                        style = MvTheme.type.caption.copy(color = c.danger, textAlign = TextAlign.Center),
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
                results.isEmpty() ->
                    BasicText(
                        stringResource(R.string.together_song_none),
                        style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center),
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
                else ->
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(results, key = { it.id.toString() }) { t ->
                            val isDone = done[t.id] == true
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(c.veil(0.12f))) {
                                    t.coverUrl?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                                }
                                Column(Modifier.weight(1f)) {
                                    BasicText(t.title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    BasicText(t.artistText, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Row(
                                    Modifier
                                        .height(36.dp)
                                        .clip(CircleShape)
                                        .background(if (isDone) c.veil(0.06f) else c.veil(0.14f))
                                        .then(
                                            if (isDone) {
                                                Modifier
                                            } else {
                                                Modifier.mvTap(0.94f) {
                                                    if (asHost) {
                                                        if (model.addToRoomQueue(listOf(t)) > 0) done[t.id] = true else Toast.makeText(context, dupText, Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        if (model.suggest(t)) {
                                                            done[t.id] = true
                                                            Toast.makeText(context, sentText, Toast.LENGTH_SHORT).show()
                                                        } else {
                                                            Toast.makeText(context, failedText, Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                }
                                            },
                                        )
                                        .padding(horizontal = 14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (isDone) MvIcon(MvIcons.Check, contentDescription = null, tint = c.accent)
                                    BasicText(
                                        stringResource(
                                            when {
                                                isDone && asHost -> R.string.together_song_added
                                                isDone -> R.string.together_song_sent
                                                asHost -> R.string.together_song_add
                                                else -> R.string.together_song_send
                                            },
                                        ),
                                        style = MvTheme.type.bodyMedium.copy(color = if (isDone) c.inkMuted else c.ink),
                                    )
                                }
                            }
                        }
                    }
            }
        }
    }
}

/** Bilah atas halaman room: kembali, judul + kode room, menu. Tetap di tempat (isi di bawahnya tidak menggulir). */
@Composable
private fun RoomHeader(title: String, code: String, up: () -> Unit, onMenu: () -> Unit) {
    val c = MvTheme.colors
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        TogetherBackButton(up, size = 36.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(
                title,
                style = MvTheme.type.sectionTitle.copy(color = c.ink, textAlign = TextAlign.Center),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            BasicText(
                displayRoomCode(code),
                style = MvTheme.type.caption.copy(color = c.inkMuted, fontFeatureSettings = "tnum", letterSpacing = 0.08.em),
            )
        }
        Box(
            Modifier.size(36.dp).clip(CircleShape).mvSurface(MvSurfaceRole.Raised, CircleShape).mvTap(0.88f, onClick = onMenu),
            contentAlignment = Alignment.Center,
        ) {
            MvIcon(MvIcons.MoreHorizontal, contentDescription = stringResource(R.string.together_menu), tint = c.ink)
        }
    }
}

/** Kotak terakhir kartu dan sampul room di jendela, untuk didaftarkan ulang ke [PlayerSheetState] bila ada yang menghapusnya. */
private class StripBounds {
    var card: Rect? = null
    var cover: Rect? = null
}

/**
 * Pemutar ringkas room (menggantikan mini player aplikasi selama di room): sampul, status + waktu, judul, artis,
 * tombol putar/jeda + berikutnya, dan garis progres. Satu-satunya tempat warna aksen di halaman.
 * Animasi (semua langsung bila Kurangi gerakan aktif, tidak ada yang berulang): sampul meluncur mengikuti arah
 * lagu berganti; judul + artis naik ganti (artis menyusul 40 ms); label status memudar; ikon putar/jeda saling
 * memudar; garis progres meluncur halus di antara sampel posisi.
 */
@Composable
private fun NowPlayingStrip(
    model: TogetherModel,
    onOpenPlayer: () -> Unit,
    track: Track?,
    playing: Boolean,
    loading: Boolean,
    stateLabel: String,
    cardShape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    movingCover: (@Composable BoxScope.() -> Unit)? = null,
    sheet: PlayerSheetState? = null,
    /** Salinan tanpa permukaan yang dibawa kotak morph pemutar penuh (MiniGhostLayer); tidak interaktif, sampul disembunyikan (terbang sendiri). */
    ghost: Boolean = false,
) {
    val c = MvTheme.colors
    val motion = MvTheme.motion
    val locked by model.guestLocked.collectAsState()
    // Serah-terima ke pemutar penuh (pola sama dengan MvMiniDock): lapor kotak kartu + radius sudut, sediakan salinan isi untuk
    // kotak morph. Tanpa ini pemutar penuh hanya meluncur dari bawah layar (tidak terhubung ke kartu ini).
    val lastBounds = remember { StripBounds() }
    if (!ghost && sheet != null) {
        val trackNow by rememberUpdatedState(track)
        val playingNow by rememberUpdatedState(playing)
        val loadingNow by rememberUpdatedState(loading)
        val labelNow by rememberUpdatedState(stateLabel)
        val cornerDp = MvTheme.shapes.sheetRadius.value
        // MvMiniDock (disembunyikan selama di room) membersihkan miniGhost/miniCover/miniCard/miniCornerDp lewat onDispose-nya
        // SESUDAH kartu ini mendaftar. Akibatnya isi kartu (waktu, progres, judul) dan sampul tidak ikut saat pemutar penuh menutup.
        // Kunci efek pada miniPlayerHidden supaya pendaftaran diulang setelah dok dilepas (semua onDispose jalan sebelum efek baru),
        // dan pulihkan kotak terakhir yang sudah terukur karena onGloballyPositioned tidak menembak lagi bila posisi tidak berubah.
        val dockHidden = MvChromeVisibility.miniPlayerHidden
        DisposableEffect(sheet, dockHidden) {
            sheet.miniCornerDp = cornerDp
            sheet.miniCard = lastBounds.card
            sheet.miniCover = lastBounds.cover
            sheet.miniGhost = {
                NowPlayingStrip(
                    model = model,
                    onOpenPlayer = {},
                    track = trackNow,
                    playing = playingNow,
                    loading = loadingNow,
                    stateLabel = labelNow,
                    cardShape = cardShape,
                    ghost = true,
                )
            }
            onDispose {
                sheet.miniGhost = null
                sheet.miniCover = null
                sheet.miniCard = null
                sheet.miniFill = null
                sheet.miniCornerDp = null
            }
        }
    }
    // Arah luncur sampul/teks: 1 = lagu berikutnya (masuk dari kanan). Lagu yang berganti dari host juga dianggap "berikutnya".
    var dir by remember { mutableIntStateOf(1) }
    // Posisi disampel tiap 0,5 dtk HANYA di komposabel ini (bukan seluruh halaman) dan berhenti saat jeda.
    var pos by remember { mutableStateOf(0.0) }
    LaunchedEffect(track?.id, playing) {
        pos = model.positionSeconds()
        while (playing) {
            delay(500)
            pos = model.positionSeconds()
        }
    }
    val duration = track?.durationSeconds ?: 0
    val target = if (duration > 0) (pos / duration).toFloat().coerceIn(0f, 1f) else 0f
    // Lagu baru: garis kembali ke 0 langsung (bukan meluncur mundur); selebihnya meluncur linear di antara sampel.
    val fraction by animateFloatAsState(
        targetValue = target,
        animationSpec = if (motion.reduce || target < 0.02f) snap() else tween(500, easing = LinearEasing),
        label = "room-progress",
    )
    val stripModifier =
        if (ghost) {
            modifier.fillMaxWidth()
        } else {
            modifier
                .fillMaxWidth()
                .onGloballyPositioned { val b = it.boundsInWindow(); lastBounds.card = b; sheet?.miniCard = b }
                // Kartu asli disembunyikan begitu kotak morph mengambil alih (sentuhan tetap hidup); muncul lagi di progres 0.
                .graphicsLayer { if (sheet != null && sheet.progress > SHEET_HANDOFF_AT) alpha = 0f }
                .clip(cardShape)
                .mvSurface(MvSurfaceRole.Raised, cardShape)
                // Seluruh kartu bisa diketuk (dulu hanya sampul 48 dp); tombol putar/jeda dan berikutnya tetap menelan ketukannya sendiri.
                .then(if (track != null && sheet != null) Modifier.mvTap(0.98f, onClick = onOpenPlayer) else Modifier)
        }
    Column(stripModifier) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Sampul: lagu berganti = sampul lama meluncur keluar, yang baru masuk searah (dipotong di tepi kotak).
            // Ketuk sampul = buka pemutar penuh (hanya bila ada lagu), dengan animasi sheet yang sama seperti dari mini player.
            val openLabel = stringResource(R.string.player_mini_open)
            Box(
                Modifier
                    .size(48.dp)
                    .onGloballyPositioned { if (!ghost) { val b = it.boundsInWindow(); lastBounds.cover = b; sheet?.miniCover = b } }
                    .graphicsLayer { if (ghost) alpha = 0f }
                    .clip(RoundedCornerShape(8.dp))
                    .background(c.veil(0.12f))
                    .then(
                        if (track != null && !ghost) {
                            Modifier
                                .mvTap(0.94f, onClick = onOpenPlayer)
                                .semantics { contentDescription = "$openLabel: ${track.title}" }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                AnimatedContent(
                    targetState = track,
                    contentKey = { it?.id },
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        val d = dir
                        (
                            slideInHorizontally(tween(motion.ms(motion.surfaceMs), easing = motion.hero)) { w -> d * w / 2 } +
                                fadeIn(tween(motion.ms(motion.emphasizedMs), easing = motion.standard))
                        ) togetherWith (
                            slideOutHorizontally(tween(motion.ms(motion.emphasizedMs), easing = motion.standard)) { w -> -d * w / 3 } +
                                fadeOut(tween(motion.ms(motion.quickMs)))
                        ) using SizeTransform(clip = true) { _, _ -> snap() }
                    },
                    label = "room-cover",
                ) { t ->
                    val cover = t?.coverUrl
                    Box(Modifier.fillMaxSize()) {
                        if (cover != null) {
                            AsyncImage(model = cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        // Canvas / video lagu yang SEDANG diputar ikut bergerak di sampul (sampul yang meluncur keluar tetap diam).
                        if (t != null && t.id == track?.id) movingCover?.invoke(this)
                    }
                }
                // Lagu sedang dimuat: sampul digelapkan + spinner supaya jelas ada yang berjalan.
                if (loading && track != null) {
                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                        MvSpinner(color = Color.White, size = 22.dp)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    // Label status memudar saat berganti (Diputar <-> Dijeda <-> Menyinkronkan).
                    AnimatedContent(
                        targetState = stateLabel,
                        modifier = Modifier.weight(1f),
                        transitionSpec = {
                            fadeIn(tween(motion.ms(motion.standardMs), easing = motion.standard)) togetherWith
                                fadeOut(tween(motion.ms(motion.quickMs))) using SizeTransform(clip = false) { _, _ -> snap() }
                        },
                        label = "room-state",
                    ) { label ->
                        BasicText(label, style = MvTheme.type.label.copy(color = if (playing || loading) c.accent else c.inkMuted), maxLines = 1)
                    }
                    if (duration > 0) {
                        BasicText(
                            "%d:%02d / %d:%02d".format(pos.toInt() / 60, pos.toInt() % 60, duration / 60, duration % 60),
                            style = MvTheme.type.caption.copy(color = c.inkMuted, fontFeatureSettings = "tnum"),
                        )
                    }
                }
                // Judul + artis naik bergantian saat lagu berganti. Judul panjang bergeser pelan selagi diputar.
                AnimatedContent(
                    targetState = track,
                    contentKey = { it?.id },
                    transitionSpec = {
                        (
                            slideInVertically(tween(motion.ms(motion.emphasizedMs), delayMillis = motion.ms(40), easing = motion.hero)) { h -> if (motion.reduce) 0 else h / 2 } +
                                fadeIn(tween(motion.ms(motion.emphasizedMs), delayMillis = motion.ms(40), easing = motion.standard))
                        ) togetherWith (
                            slideOutVertically(tween(motion.ms(motion.quickMs), easing = motion.standard)) { h -> if (motion.reduce) 0 else -h / 3 } +
                                fadeOut(tween(motion.ms(motion.quickMs)))
                        ) using SizeTransform(clip = false) { _, _ -> snap() }
                    },
                    label = "room-title",
                ) { t ->
                    if (t != null) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            MvMarqueeText(t.title, style = MvTheme.type.bodyMedium.copy(color = c.ink), active = playing)
                            BasicText(t.artistText, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            // Kontrol: putar/jeda (ikon saling memudar) + berikutnya. Tamu yang terkunci: redup dan tidak bisa diketuk.
            if (track != null) {
                val controlAlpha = if (locked) 0.4f else 1f
                Row(Modifier.graphicsLayer { alpha = controlAlpha }, verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(c.veil(0.12f))
                            .then(if (locked) Modifier else Modifier.mvTap(0.9f, onClick = model::togglePlayPause)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (loading) {
                            MvSpinner(color = c.ink, size = 20.dp)
                        } else AnimatedContent(
                            targetState = playing,
                            transitionSpec = {
                                fadeIn(tween(motion.ms(motion.standardMs), easing = motion.standard)) togetherWith
                                    fadeOut(tween(motion.ms(motion.quickMs))) using SizeTransform(clip = false) { _, _ -> snap() }
                            },
                            label = "room-playpause",
                        ) { isPlaying ->
                            MvIcon(
                                if (isPlaying) MvIcons.Pause else MvIcons.Play,
                                contentDescription = stringResource(if (isPlaying) R.string.action_pause else R.string.action_play),
                                tint = c.ink,
                            )
                        }
                    }
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .then(if (locked) Modifier else Modifier.mvTap(0.88f, onClick = { dir = 1; model.skipNext() })),
                        contentAlignment = Alignment.Center,
                    ) {
                        MvIcon(PlayerIcons.SkipNextSolid, contentDescription = stringResource(R.string.action_next), tint = c.ink)
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(3.dp).background(c.veil(0.12f))) {
            Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(c.accent))
        }
    }
}

/** Pil aksi ringkas (36 dp): ikon + teks di tengah; [badge] > 0 menambah angka di belakang label. Tidak aktif = redup, tak bisa diketuk. */
@Composable
private fun RoomPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: Int = 0,
    enabled: Boolean = true,
) {
    val c = MvTheme.colors
    Row(
        modifier
            .height(36.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(CircleShape)
            .mvSurface(MvSurfaceRole.Raised, CircleShape)
            .then(if (enabled) Modifier.mvTap(0.96f, onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MvIcon(icon, contentDescription = null, tint = c.ink)
        BasicText(
            if (badge > 0) "$label · $badge" else label,
            style = MvTheme.type.bodyMedium.copy(color = c.ink, fontFeatureSettings = "tnum"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Lingkaran "+N" di ujung baris anggota: sisa anggota yang tidak muat; diketuk membuka daftar penuh. */
@Composable
private fun MoreMembersBubble(count: Int, onClick: () -> Unit) {
    val c = MvTheme.colors
    Column(
        Modifier.width(64.dp).mvTap(0.93f, onClick = onClick).padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(c.veil(0.12f)), contentAlignment = Alignment.Center) {
            BasicText("+$count", style = MvTheme.type.bodyMedium.copy(color = c.ink, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))
        }
    }
}

/** Dua pil pemilih panel chat: Chat room (obrolan di room ini) dan Chat publik (obrolan semua pengguna). Pil terpilih berlatar aksen. */
@Composable
private fun ChatTabPills(
    publicSelected: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(false to R.string.together_room_chat_tab_room, true to R.string.together_lobby_tab_public).forEach { (isPublic, label) ->
            val selected = publicSelected == isPublic
            Row(
                Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(if (selected) c.accent.copy(alpha = 0.22f) else c.veil(0.08f))
                    .mvTap(0.96f, onClick = { onSelect(isPublic) })
                    .semantics { role = Role.Tab; this.selected = selected }
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MvIcon(if (isPublic) PlayerIcons.Chat else PlayerIcons.Users, contentDescription = null, tint = if (selected) c.ink else c.inkMuted)
                BasicText(
                    stringResource(label),
                    style = MvTheme.type.bodyMedium.copy(color = if (selected) c.ink else c.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Dropdown menu titik tiga: kartu yang menempel di bawah-kanan tombolnya (dipanggil di dalam Box yang sama dengan
 * tombol). Ketuk di luar / Kembali = tutup. Permukaan + sudut mengikuti tema (sama seperti kartu halaman: solid / kaca /
 * garis sesuai gaya yang dipilih). Isi bergulir bila lebih tinggi dari 70% layar.
 */
@Composable
private fun RoomMenuDropdown(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val shape = RoundedCornerShape(MvTheme.shapes.sheetRadius)
    val width = minOf(300f, config.screenWidthDp * 0.82f).dp
    val maxHeight = (config.screenHeightDp * 0.8f).dp
    // Tombol titik tiga setinggi 36 dp di baris 44 dp: kartu turun 52 dp dari atas baris.
    val offset = IntOffset(0, with(density) { 52.dp.roundToPx() })
    Popup(
        alignment = Alignment.TopEnd,
        offset = offset,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        CompositionLocalProvider(LocalMvBackdrop provides null) {
            Column(
                Modifier
                    .mvPopIn()
                    .width(width)
                    .heightIn(max = maxHeight)
                    .clip(shape)
                    .mvSurface(MvSurfaceRole.Raised, shape, floating = true, overlay = true)
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp),
                content = content,
            )
        }
    }
}

/**
 * Satu baris dropdown. Teks rata kiri; [checked] != null = saklar kecil di ujung kanan (aksen bila aktif);
 * [trailingIcon] = ikon redup di ujung kanan. [danger] = baris merah dengan latar merah tipis.
 */
@Composable
private fun RoomMenuRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    checked: Boolean? = null,
    trailingIcon: ImageVector? = null,
    danger: Boolean = false,
    enabled: Boolean = true,
) {
    val c = MvTheme.colors
    val color = if (danger) c.danger else c.ink
    val rowShape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .clip(rowShape)
            .then(if (danger) Modifier.background(c.danger.copy(alpha = 0.10f), rowShape) else Modifier)
            .then(if (enabled) Modifier.mvTap(0.98f, onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { if (checked != null) selected = checked },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = MvTheme.type.bodyMedium.copy(color = color), maxLines = 2, modifier = Modifier.weight(1f))
        if (checked != null) RoomMenuSwitch(checked)
        if (trailingIcon != null) MvIcon(trailingIcon, contentDescription = null, tint = if (danger) c.danger else c.inkMuted, size = 20.dp)
    }
}

/** Saklar mini 38 x 22 dp (hanya tampilan; ketukan ditangani barisnya). Tanpa animasi supaya ringan. */
@Composable
private fun RoomMenuSwitch(on: Boolean) {
    val c = MvTheme.colors
    Box(
        Modifier
            .size(width = 38.dp, height = 22.dp)
            .clip(CircleShape)
            .background(if (on) c.accent else c.veil(0.18f)),
    ) {
        Box(
            Modifier
                .align(if (on) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(horizontal = 3.dp)
                .size(16.dp)
                .clip(CircleShape)
                .background(if (on) c.onAccent else c.inkMuted),
        )
    }
}

/** Judul bagian dropdown (huruf kecil redup, rata kiri). [first] = tanpa jarak atas tambahan. */
@Composable
private fun RoomMenuSection(
    title: String,
    first: Boolean = false,
) {
    BasicText(
        title.uppercase(),
        style = MvTheme.type.caption.copy(color = MvTheme.colors.inkMuted, letterSpacing = 1.sp),
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = if (first) 2.dp else 10.dp, bottom = 2.dp).semantics { heading() },
    )
}

@Composable
private fun RoomMenuDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).height(1.dp).background(MvTheme.colors.veil(0.10f)))
}

/** Popup kecil dengan permukaan popup yang sama seperti popup kelola anggota. */
@Composable
private fun RoomDialog(
    onDismiss: () -> Unit,
    onBack: () -> Unit = onDismiss,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        CompositionLocalProvider(LocalMvBackdrop provides null) {
            Column(
                Modifier
                    .mvPopIn()
                    .fillMaxWidth()
                    .clip(MvTheme.shapes.surface)
                    .mvPopupSurface(MvTheme.shapes.surface)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PopupBackBar(onBack)
                content()
            }
        }
    }
}

/** Baris atas SETIAP popup Listen Together: tombol kembali di kiri (menutup popup ini; bila dibuka dari popup lain, kembali ke sana). */
@Composable
internal fun PopupBackBar(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val c = MvTheme.colors
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(c.veil(0.12f)).mvTap(0.88f, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            MvIcon(SearchIcons.ArrowLeft, contentDescription = stringResource(R.string.together_back), tint = c.ink)
        }
    }
}

internal fun createInviteQrBitmap(value: String): Bitmap? = runCatching {
    val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 2, EncodeHintType.CHARACTER_SET to "UTF-8")
    val matrix = MultiFormatWriter().encode(value, BarcodeFormat.QR_CODE, 720, 720, hints)
    Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888).also { bitmap ->
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) bitmap.setPixel(x, y, if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
    }
}.getOrNull()

/** Avatar bulat (emoji pilihan atau inisial) + nama + peran; host bisa mengetuk tamu untuk kelola. */
@Composable
private fun MemberAvatar(
    member: TogetherMember,
    isYou: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Baris anggota di room: avatar 44 dp, lebar 64 dp (muat satu baris tanpa gulir). */
    compact: Boolean = false,
) {
    val c = MvTheme.colors
    val host = member.role == TogetherRole.Host
    val box = if (compact) 44.dp else 56.dp
    Column(
        modifier
            .width(if (compact) 64.dp else 76.dp)
            .then(if (onClick != null) Modifier.mvTap(0.93f, onClick = onClick) else Modifier)
            // Padding di DALAM klip: tanpa ini sudut membulat memotong nama di baris paling bawah.
            .padding(horizontal = 4.dp, vertical = if (compact) 4.dp else 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp),
    ) {
        // Tahap F: anggota berakun punya foto profil (dari token, via server) dan penanda akun di pojok kanan bawah.
        val photo = member.avatar
        val framed = photo != null || avatarArtFor(member.face) != null
        Box(Modifier.size(box)) {
            Box(
                Modifier
                    .size(box)
                    .clip(CircleShape)
                    .background(if (host && !framed) c.accent else c.veil(0.12f))
                    .then(if (host && framed) Modifier.border(2.dp, c.accent, CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                if (photo != null) {
                    // 52 dp di dalam bingkai 56 dp: cincin 2 dp (aksen untuk host) tetap terlihat.
                    ProfileAvatar(photoUrl = photo, name = member.name, size = box - 4.dp, description = member.name)
                } else {
                    AvatarFace(
                        face = member.face,
                        fallbackText = initialsOf(member.name),
                        size = if (compact) 32.dp else 40.dp,
                        textColor = if (host) c.onAccent else c.ink,
                        textStyle = MvTheme.type.sectionTitle,
                    )
                }
            }
            if (member.acct) AccountBadge(Modifier.align(Alignment.BottomEnd))
            if (member.muted) MutedBadge(Modifier.align(Alignment.BottomStart))
        }
        BasicText(
            member.name,
            style = MvTheme.type.caption.copy(color = c.ink, textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val role =
            when {
                host -> stringResource(R.string.together_role_host)
                isYou -> stringResource(R.string.together_you_short)
                else -> null
            }
        if (role != null) {
            BasicText(role, style = MvTheme.type.label.copy(color = if (host) c.accent else c.inkMuted, textAlign = TextAlign.Center))
        }
    }
}

/** Lencana speaker dicoret di pojok kiri bawah avatar: anggota ini dibisukan host (tidak bisa mengobrol/bereaksi). */
@Composable
private fun MutedBadge(modifier: Modifier) {
    val c = MvTheme.colors
    Box(
        modifier.size(18.dp).clip(CircleShape).background(c.danger),
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(PlayerIcons.VolumeX, contentDescription = stringResource(R.string.together_member_muted), tint = c.onDanger, size = 12.dp)
    }
}

/** Tahap F: centang kecil = akun Aurely yang terverifikasi server (bukan klaim klien). */
@Composable
private fun AccountBadge(modifier: Modifier) {
    val c = MvTheme.colors
    Box(
        modifier.size(18.dp).clip(CircleShape).background(c.accent),
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(MvIcons.Check, contentDescription = stringResource(R.string.together_acct_badge), tint = c.onAccent, size = 12.dp)
    }
}

/**
 * Getar kiri-kanan singkat setiap [trigger] bertambah (mis. kode room salah). Hanya menggeser di fase gambar
 * (tanpa rekomposisi / tata letak ulang). Kurangi gerak = tidak bergetar.
 */
@Composable
private fun Modifier.shakeOnTrigger(trigger: Int): Modifier {
    val motion = MvTheme.motion
    val offset = remember { Animatable(0f) }
    val amplitude = with(LocalDensity.current) { 8.dp.toPx() }
    LaunchedEffect(trigger) {
        if (trigger == 0 || motion.reduce) return@LaunchedEffect
        for (step in floatArrayOf(-1f, 1f, -0.7f, 0.45f, 0f)) offset.animateTo(step * amplitude, tween(55))
    }
    return graphicsLayer { translationX = offset.value }
}

/**
 * Muncul sekali saat [key] pertama kali tampil: alfa 0 -> 1, skala [fromScale] -> 1, naik [rise] -> 0, mulai setelah
 * [delayMs] (untuk susunan bertahap). Berhenti sendiri (tidak ada animasi yang berjalan terus). Kurangi gerak = langsung tampil.
 */
@Composable
private fun Modifier.popIn(
    key: Any?,
    delayMs: Int = 0,
    fromScale: Float = 0.85f,
    rise: Dp = 0.dp,
): Modifier {
    val motion = MvTheme.motion
    val progress = remember(key) { Animatable(if (motion.reduce) 1f else 0f) }
    LaunchedEffect(key) {
        if (!motion.reduce) progress.animateTo(1f, tween(motion.emphasizedMs, delayMillis = delayMs, easing = motion.hero))
    }
    val risePx = with(LocalDensity.current) { rise.toPx() }
    return graphicsLayer {
        val f = progress.value
        alpha = f
        scaleX = lerp(fromScale, 1f, f)
        scaleY = lerp(fromScale, 1f, f)
        translationY = (1f - f) * risePx
    }
}

/** Judul halaman Together. Ikut tergulir; ruang 44 dp + 12 dp di kiri disediakan untuk [TogetherBackButton] yang melayang di atasnya. */
@Composable
private fun TogetherTitleRow() {
    val c = MvTheme.colors
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(44.dp))
        BasicText(
            stringResource(R.string.together_page_title),
            style = MvTheme.type.sectionTitle.copy(color = c.ink),
            modifier = Modifier.padding(start = 12.dp).semantics { heading() },
        )
    }
}

/** Tombol kembali yang menempel di pojok kiri atas selama halaman digulir (latar bulat supaya terbaca di atas isi). */
@Composable
private fun TogetherBackButton(
    up: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val c = MvTheme.colors
    Box(
        modifier.size(size).clip(CircleShape).mvSurface(MvSurfaceRole.Raised, CircleShape).mvTap(0.88f, onClick = up),
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(SearchIcons.ArrowLeft, contentDescription = stringResource(R.string.nav_back_to, stringResource(R.string.nav_home)), tint = c.ink)
    }
}
