package id.my.aurely.app.ui.together

import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import id.my.aurely.app.ui.image.main
import id.my.aurely.app.ui.image.RoleIcon
import id.my.aurely.app.roles.rememberRole
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.navigationBars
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

@Composable
fun TogetherScreen(
    model: TogetherModel,
    contentPadding: PaddingValues,
    up: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenQueue: () -> Unit = {},
    onOpenPlayer: () -> Unit = {},
    movingCover: (@Composable BoxScope.() -> Unit)? = null,
    sheet: PlayerSheetState? = null,
) {
    MvHideShellHeader()
    val status by model.status.collectAsState()
    val motion = MvTheme.motion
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
        when (st) {
            is TogetherStatus.Idle, is TogetherStatus.Ended, is TogetherStatus.Failed -> StartPage(model, contentPadding, up, modifier)
            is TogetherStatus.InRoom -> RoomPage(model, st, contentPadding, up, modifier, onOpenQueue, onOpenPlayer, movingCover, sheet)
            else -> PendingPage(model, st, contentPadding, up, modifier)
        }
    }
    // Error dan "room berakhir" jadi pop up, muncul di tab mana pun.
    val problem =
        when (val s = status) {
            is TogetherStatus.Ended -> stringResource(R.string.together_popup_ended) to endedMessage(s.reason)
            is TogetherStatus.Failed -> stringResource(R.string.together_popup_failed) to failedMessage(s.code)
            else -> null
        }
    if (problem != null) {
        id.my.aurely.app.designsystem.MvAlertDialog(
            title = problem.first,
            message = problem.second,
            buttonText = stringResource(R.string.together_popup_ok),
            onDismiss = { model.dismiss() },
        )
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

@Composable
private fun PendingPage(
    model: TogetherModel,
    status: TogetherStatus,
    contentPadding: PaddingValues,
    up: () -> Unit,
    modifier: Modifier,
) {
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
        MvButton(
            text = stringResource(if (host) R.string.together_close else R.string.together_leave),
            onClick = model::leave,
            modifier = Modifier.fillMaxWidth(),
            variant = MvButtonVariant.Danger,
            large = true,
            leadingIcon = MvIcons.Close,
        )
                    }
        TogetherBackButton(
            up,
            Modifier.align(Alignment.TopStart).padding(top = contentPadding.calculateTopPadding() + 8.dp + 6.dp, start = 16.dp),
        )
    }
}

@Composable
private fun StartPage(
    model: TogetherModel,
    contentPadding: PaddingValues,
    up: () -> Unit,
    modifier: Modifier,
) {
    MvSettingsLikeChrome()
    val c = MvTheme.colors
    val context = LocalContext.current
    val offered = remember { model.consumeOfferedCode() }
    var selectedMode by remember { mutableStateOf<TogetherStartMode?>(if (offered != null) TogetherStartMode.Join else null) }
    val joinMode = selectedMode == TogetherStartMode.Join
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

    var scanOpen by remember { mutableStateOf(false) }
    var scanJoinCode by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(scanJoinCode) {
        val scanned = scanJoinCode ?: return@LaunchedEffect
        delay(1500)
        model.dismiss()
        model.joinRoom(scanned, name, face)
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
        val imeInsets = WindowInsets.ime
        val density = LocalDensity.current
        val chatImeUp by remember(chatTab, density) { androidx.compose.runtime.derivedStateOf { chatTab && imeInsets.getBottom(density) > 0 } }
        val navBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
        val chatBottom = WindowInsets.ime.union(WindowInsets(bottom = maxOf(12.dp, navBottom) + 72.dp))
        if (chatImeUp) MvHideMiniPlayer()
        Box(modifier.fillMaxSize().statusBarsPadding()) {
            Column(
                Modifier.fillMaxSize().then(if (chatTab) Modifier.windowInsetsPadding(chatBottom) else Modifier.verticalScroll(rememberScrollState()))
                    .padding(
                        top = contentPadding.calculateTopPadding() + 8.dp,
                        bottom = if (chatTab) 0.dp else contentPadding.calculateBottomPadding() + 24.dp,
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
        TogetherBackButton(
            { selectedMode = null },
            Modifier.align(Alignment.TopStart).padding(top = contentPadding.calculateTopPadding() + 8.dp + 6.dp, start = 16.dp),
        )
    }
}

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
    MvHideMiniPlayer()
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
    var publicChat by remember { mutableStateOf(false) }
    var chatFull by remember { mutableStateOf(false) }
    val requestsAllowed by model.guestRequestsAllowed.collectAsState()
    val hostName = s.members.firstOrNull { it.role == TogetherRole.Host }?.name.orEmpty()
    val roomTitle = s.title.ifBlank { stringResource(R.string.together_room_default_title, hostName.ifBlank { stringResource(R.string.together_role_host) }) }
    val newCodeDone = stringResource(R.string.together_new_code_done)
    var shownCode by remember { mutableStateOf(s.code) }
    LaunchedEffect(s.code) {
        if (s.code != shownCode) {
            shownCode = s.code
            if (isHost) Toast.makeText(appContext, newCodeDone, Toast.LENGTH_SHORT).show()
        }
    }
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

    BackHandler(enabled = songPage) { songPage = false }
    BackHandler(enabled = chatFull && !songPage) { chatFull = false }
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
        val ime = WindowInsets.ime
        val baseBottom = contentPadding.calculateBottomPadding() + 8.dp
        Column(
            modifier
                .fillMaxSize()
                .statusBarsPadding()
                // Ambil yang terbesar, supaya jarak bawah berubah mulus mengikuti keyboard.
                .windowInsetsPadding(ime.union(WindowInsets(bottom = baseBottom)))
                .padding(top = contentPadding.calculateTopPadding() + 4.dp)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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

            // Panel tidak dicabut, hanya menyusut frame demi frame bersama keyboard.
            Column(
                Modifier
                    .clipToBounds()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                        val risen = (ime.getBottom(this) - baseBottom.roundToPx()).coerceAtLeast(0)
                        val hidden = (risen / 180.dp.toPx()).coerceIn(0f, 1f)
                        val height = (placeable.height * (1f - hidden)).toInt()
                        layout(placeable.width, height) { placeable.place(0, height - placeable.height) }
                    },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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

            // Chat diperbesar: sisakan judul room dan player saja.
            if (!chatFull) {
                val notes =
                    buildList {
                        if (s.weakConnection) add(stringResource(R.string.together_weak) to true)
                        if (!isHost && unavailable) add(stringResource(R.string.together_unavailable) to false)
                        if (!isHost && outOfSync) add(stringResource(R.string.together_out_of_sync_hint) to false)
                        if (!isHost && s.approval) add(stringResource(R.string.together_approval_guest_hint) to false)
                    }
                notes.forEach { (text, error) ->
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

                val ordered = s.members.sortedBy { if (it.role == TogetherRole.Host) 0 else 1 }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val slot = 64.dp
                    val maxSlots = (maxWidth / slot).toInt().coerceAtLeast(2)
                    val overflow = ordered.size > maxSlots
                    val shown = if (overflow) ordered.take(maxSlots - 1) else ordered
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                        shown.forEachIndexed { i, m ->
                            val manageable = isHost && m.role != TogetherRole.Host && m.id != s.you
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

            }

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
                    expanded = chatFull,
                    onToggleExpand = { chatFull = !chatFull },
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

private class StripBounds {
    var card: Rect? = null
    var cover: Rect? = null
}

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
    ghost: Boolean = false,
) {
    val c = MvTheme.colors
    val motion = MvTheme.motion
    val locked by model.guestLocked.collectAsState()
    val muted by model.guestMuted.collectAsState()
    val lastBounds = remember { StripBounds() }
    if (!ghost && sheet != null) {
        val trackNow by rememberUpdatedState(track)
        val playingNow by rememberUpdatedState(playing)
        val loadingNow by rememberUpdatedState(loading)
        val labelNow by rememberUpdatedState(stateLabel)
        val cornerDp = MvTheme.shapes.sheetRadius.value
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
    var dir by remember { mutableIntStateOf(1) }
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
                .graphicsLayer { if (sheet != null && sheet.progress > SHEET_HANDOFF_AT) alpha = 0f }
                .clip(cardShape)
                .mvSurface(MvSurfaceRole.Raised, cardShape)
                .then(if (track != null && sheet != null) Modifier.mvTap(0.98f, onClick = onOpenPlayer) else Modifier)
        }
    Column(stripModifier) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
                        if (t != null && t.id == track?.id) movingCover?.invoke(this)
                    }
                }
                if (loading && track != null) {
                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                        MvSpinner(color = Color.White, size = 22.dp)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
            if (track != null) {
                val controlAlpha = if (locked) 0.4f else 1f
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(c.veil(0.12f))
                            .mvTap(0.9f, onClick = if (locked) model::toggleGuestMute else model::togglePlayPause),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (locked) {
                            // Tamu: tombol putar jadi speaker, hanya membisukan di HP ini.
                            MvIcon(
                                if (muted) PlayerIcons.VolumeX else PlayerIcons.Volume2,
                                contentDescription = stringResource(if (muted) R.string.together_unmute else R.string.together_mute),
                                tint = c.ink,
                            )
                        } else if (loading) {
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
                            .graphicsLayer { alpha = controlAlpha }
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

@Composable
private fun ChatTabPills(
    publicSelected: Boolean,
    onSelect: (Boolean) -> Unit,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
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
        val label = stringResource(if (expanded) R.string.together_chat_collapse else R.string.together_chat_expand)
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(c.veil(0.08f))
                .mvTap(0.92f, onClick = onToggleExpand)
                .semantics { role = Role.Button; contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            MvIcon(if (expanded) ChatShrinkIcon else ChatExpandIcon, contentDescription = null, tint = c.ink, size = 18.dp)
        }
    }
}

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

@Composable
private fun MemberAvatar(
    member: TogetherMember,
    isYou: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val c = MvTheme.colors
    val host = member.role == TogetherRole.Host
    val box = if (compact) 44.dp else 56.dp
    Column(
        modifier
            .width(if (compact) 64.dp else 76.dp)
            .then(if (onClick != null) Modifier.mvTap(0.93f, onClick = onClick) else Modifier)
            .padding(horizontal = 4.dp, vertical = if (compact) 4.dp else 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp),
    ) {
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
            val rank = rememberRole(member.fid)
            if (rank != null) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape).background(Color(0xFF16091F)).border(1.5.dp, rank.main, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { RoleIcon(rank, 18.dp) }
            } else if (member.acct) {
                AccountBadge(Modifier.align(Alignment.BottomEnd))
            }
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

private val ChatExpandIcon = id.my.aurely.app.designsystem.mvStrokeIcon("ChatExpand", "M15 3 L21 3 L21 9 M9 21 L3 21 L3 15 M21 3 L14 10 M3 21 L10 14")
private val ChatShrinkIcon = id.my.aurely.app.designsystem.mvStrokeIcon("ChatShrink", "M4 14 L10 14 L10 20 M20 10 L14 10 L14 4 M14 10 L21 3 M3 21 L10 14")
