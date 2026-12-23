package id.my.aurely.app.ui.together

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.gestures.scrollBy
import id.my.aurely.shared.history.listenerTitleOf
import id.my.aurely.shared.history.listenerScore
import id.my.aurely.app.ui.image.tint
import id.my.aurely.app.ui.friends.AccountBadge
import id.my.aurely.app.ui.friends.TimeLabel
import id.my.aurely.app.friends.Friends
import android.text.format.DateFormat
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import id.my.aurely.app.ui.image.ProfileAvatar
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvPopupSurface
import id.my.aurely.app.designsystem.mvStrokeIcon
import id.my.aurely.app.designsystem.mvTap
import id.my.aurely.app.together.PublicTogetherRoom
import id.my.aurely.app.together.TogetherModel
import id.my.aurely.app.ui.image.RemoteImage
import id.my.aurely.app.ui.search.SearchIcons
import id.my.aurely.shared.together.PublicChatPhase
import id.my.aurely.shared.together.TOGETHER_MAX_CHAT
import id.my.aurely.shared.together.TogetherAttachmentKind
import id.my.aurely.shared.together.TogetherChatMessage
import id.my.aurely.shared.together.TogetherRole
import id.my.aurely.shared.together.TogetherStatus
import id.my.aurely.shared.together.parseTogetherLink
import id.my.aurely.shared.together.togetherLinkHost
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val ReplyIcon = mvStrokeIcon("Reply", "M9 17 L4 12 L9 7 M4 12 H14 A6 6 0 0 1 20 18 V19")
private val LinkIcon =
    mvStrokeIcon(
        "Link",
        "M10 13 A5 5 0 0 0 17.5 13.5 L20.5 10.5 A5 5 0 0 0 13.5 3.5 L11.8 5.2 " +
            "M14 11 A5 5 0 0 0 6.5 10.5 L3.5 13.5 A5 5 0 0 0 10.5 20.5 L12.2 18.8",
    )
private val ChevronDownIcon = mvStrokeIcon("ChevronDown", "M6 9 L12 15 L18 9")
private val CopyIcon =
    mvStrokeIcon(
        "Copy",
        "M10 8 H18 A2 2 0 0 1 20 10 V18 A2 2 0 0 1 18 20 H10 A2 2 0 0 1 8 18 V10 A2 2 0 0 1 10 8 Z " +
            "M16 8 V6 A2 2 0 0 0 14 4 H6 A2 2 0 0 0 4 6 V14 A2 2 0 0 0 6 16 H8",
    )
private val ReportIcon = mvStrokeIcon("Report", "M12 4 L21 19 H3 Z M12 10 V14 M12 16.8 V16.9")
private val BlockIcon =
    mvStrokeIcon(
        "Block",
        "M3 3 L21 21 M10.6 6.1 A10 10 0 0 1 12 6 C16 6 19.5 9 21 12 A16 16 0 0 1 18.9 14.6 " +
            "M6.6 7.6 A16 16 0 0 0 3 12 C4.5 15 8 18 12 18 A9.6 9.6 0 0 0 15 17.4 M9.9 9.9 A3 3 0 0 0 14.1 14.1",
    )
private val HeadphonesIcon =
    mvStrokeIcon(
        "Headphones",
        "M3 14 A9 9 0 0 1 21 14 M3 14 V18 A2 2 0 0 0 5 20 H6 V14 H3 Z M21 14 V18 A2 2 0 0 1 19 20 H18 V14 H21 Z",
    )
private val ImageIcon = mvStrokeIcon("Image", "M5 3 H19 A2 2 0 0 1 21 5 V19 A2 2 0 0 1 19 21 H5 A2 2 0 0 1 3 19 V5 A2 2 0 0 1 5 3 Z M3 16 L8 11 L13 16 L16 13 L21 18")

@Composable
internal fun RoomChatPanel(
    model: TogetherModel,
    s: TogetherStatus.InRoom,
    modifier: Modifier = Modifier,
) {
    val lines by model.chat.collectAsState()
    val me = s.members.firstOrNull { it.id == s.you }
    DisposableEffect(Unit) {
        model.setChatOpen(true)
        onDispose { model.setChatOpen(false) }
    }
    var replyTo by remember { mutableStateOf<TogetherChatMessage?>(null) }
    val hostId = s.members.firstOrNull { it.role == TogetherRole.Host }?.id
    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                !s.chatEnabled -> ChatNote(stringResource(R.string.together_chat_off))
                lines.isEmpty() -> ChatNote(stringResource(R.string.together_chat_empty))
                else ->
                    ChatLines(
                        lines = lines.map { l ->
                            if (l.avatar != null || l.face != null) {
                                l
                            } else {
                                val m = s.members.firstOrNull { it.id == l.fromId }
                                if (m == null) l else l.copy(avatar = m.avatar, face = m.face)
                            }
                        },
                        you = s.you,
                        hostId = hostId,
                        onReply = { replyTo = it },
                    )
            }
        }
        if (s.chatEnabled) {
            val canWrite = me != null && me.acct && !me.muted
            if (canWrite) {
                ChatInput(
                    replyTo = replyTo,
                    onClearReply = { replyTo = null },
                    onSend = { text, mid -> model.sendChat(text, mid) },
                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp, top = 4.dp),
                )
            } else {
                val hint = if (me?.muted == true) R.string.together_chat_muted else R.string.together_chat_need_account
                ChatFooterHint(stringResource(hint))
            }
        }
    }
    LaunchedEffect(lines, replyTo) {
        val target = replyTo
        if (target != null && lines.none { it.mid == target.mid }) replyTo = null
    }
}

@Composable
internal fun PublicChatPanel(
    model: TogetherModel,
    modifier: Modifier = Modifier,
    canJoinRooms: Boolean = true,
) {
    val c = MvTheme.colors
    val state by model.publicChatState.collectAsState()
    val allLines by model.publicChatLines.collectAsState()
    val blocked by model.blockedChatIds.collectAsState()
    val publicRooms by model.publicRooms.collectAsState()
    var hiddenMids by remember { mutableStateOf(emptySet<String>()) }
    var replyTo by remember { mutableStateOf<TogetherChatMessage?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var profileFor by remember { mutableStateOf<TogetherChatMessage?>(null) }
    val profiles by model.publicProfiles.collectAsState()
    val lines =
        remember(allLines, blocked, hiddenMids) {
            allLines.filter { it.fromId !in blocked && (it.mid.isEmpty() || it.mid !in hiddenMids) }
        }
    val rooms = remember(publicRooms) { publicRooms.associateBy { it.code.lowercase() } }
    DisposableEffect(Unit) {
        model.setPublicChatOpen(true)
        model.startPublicChat()
        onDispose {
            model.setPublicChatOpen(false)
            model.stopPublicChat()
        }
    }
    LaunchedEffect(model) {
        while (true) {
            model.refreshPublicRooms()
            delay(ROOMS_REFRESH_MS)
        }
    }
    LaunchedEffect(model) {
        model.publicChatNotices.collect { code -> notice = code }
    }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(NOTICE_MS)
            notice = null
        }
    }
    LaunchedEffect(lines, replyTo) {
        val target = replyTo
        if (target != null && lines.none { it.mid == target.mid }) replyTo = null
    }
    Column(modifier) {
        when (state.phase) {
            PublicChatPhase.Connected -> {
                PublicChatHeader(state.online, blocked.size, onUnblockAll = { model.unblockAllChatUsers() })
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (lines.isEmpty()) {
                        ChatNote(stringResource(R.string.together_public_empty))
                    } else {
                        ChatLines(
                            lines = lines,
                            you = state.you,
                            hostId = null,
                            onReply = { replyTo = it },
                            rooms = rooms,
                            onJoinRoom = if (canJoinRooms) ({ code -> model.joinRoom(code) }) else null,
                            onReport = { m ->
                                if (!state.canWrite) {
                                    notice = NOTICE_REPORT_ACCOUNT
                                } else if (model.reportPublicChat(m.mid)) {
                                    hiddenMids = hiddenMids + m.mid
                                    if (replyTo?.mid == m.mid) replyTo = null
                                    notice = NOTICE_REPORTED
                                }
                            },
                            onBlock = { m -> model.blockChatUser(m.fromId) },
                            onOpenProfile = { m ->
                                model.requestPublicProfile(m.fromId, refresh = true)
                                profileFor = m
                            },
                        )
                    }
                }
                noticeText(notice)?.let { ChatFooterHint(it) }
                if (state.canWrite) {
                    ChatInput(
                        replyTo = replyTo,
                        onClearReply = { replyTo = null },
                        onSend = { text, mid -> model.sendPublicChat(text, mid) },
                        modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp, top = 4.dp),
                    )
                } else {
                    ChatFooterHint(stringResource(R.string.together_chat_need_account))
                }
            }
            PublicChatPhase.Failed ->
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                        BasicText(
                            stringResource(publicFailureText(state.failure)),
                            style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center),
                        )
                        if (state.failure != "unconfigured") {
                            Box(
                                Modifier
                                    .height(36.dp)
                                    .clip(CircleShape)
                                    .background(c.accent.copy(alpha = 0.22f))
                                    .mvTap(0.96f, onClick = { model.retryPublicChat() })
                                    .padding(horizontal = 18.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(stringResource(R.string.together_public_retry), style = MvTheme.type.bodyMedium.copy(color = c.ink))
                            }
                        }
                    }
                }
            else ->
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(16.dp)) {
                        id.my.aurely.app.designsystem.MvLoadingDots()
                        BasicText(
                            stringResource(R.string.together_public_connecting),
                            style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center),
                        )
                    }
                }
        }
    }
    profileFor?.let { target ->
        PublicProfileSheet(
            line = target,
            entry = profiles[target.fromId],
            canBlock = target.fromId != state.you,
            onBlock = { model.blockChatUser(target.fromId) },
            onDismiss = { profileFor = null },
        )
    }
}

private const val NOTICE_MS = 3_000L
private const val ROOMS_REFRESH_MS = 20_000L
private const val NOTICE_REPORTED = "reported"
private const val NOTICE_REPORT_ACCOUNT = "report_account"

@Composable
private fun noticeText(code: String?): String? =
    when (code) {
        "rate" -> stringResource(R.string.together_public_notice_rate)
        "room_rate" -> stringResource(R.string.together_public_notice_room_rate)
        NOTICE_REPORTED -> stringResource(R.string.together_chat_report_sent)
        NOTICE_REPORT_ACCOUNT -> stringResource(R.string.together_chat_report_need_account)
        else -> null
    }

private fun publicFailureText(failure: String?): Int =
    when (failure) {
        "blocked" -> R.string.together_public_failed_blocked
        "replaced" -> R.string.together_public_failed_replaced
        "full" -> R.string.together_public_failed_full
        "unconfigured" -> R.string.together_public_failed_unconfigured
        "unavailable" -> R.string.together_public_failed_server
        else -> R.string.together_public_failed
    }

@Composable
private fun PublicChatHeader(
    online: Int,
    blockedCount: Int,
    onUnblockAll: () -> Unit,
) {
    val c = MvTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            stringResource(R.string.together_public_online, online),
            style = MvTheme.type.caption.copy(color = c.inkMuted, fontFeatureSettings = "tnum", textAlign = TextAlign.Center),
        )
        if (blockedCount > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    stringResource(R.string.together_chat_blocked_count, blockedCount),
                    style = MvTheme.type.caption.copy(color = c.inkMuted),
                )
                Spacer(Modifier.width(6.dp))
                BasicText(
                    stringResource(R.string.together_chat_unblock_all),
                    style = MvTheme.type.caption.copy(color = c.accent, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).mvTap(0.96f, onClick = onUnblockAll).padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun ChatLines(
    lines: List<TogetherChatMessage>,
    you: String,
    hostId: String?,
    onReply: (TogetherChatMessage) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    rooms: Map<String, PublicTogetherRoom> = emptyMap(),
    onJoinRoom: ((String) -> Unit)? = null,
    onReport: ((TogetherChatMessage) -> Unit)? = null,
    onBlock: ((TogetherChatMessage) -> Unit)? = null,
    onOpenProfile: ((TogetherChatMessage) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val atBottom by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            last == null || last.index >= info.totalItemsCount - 1
        }
    }
    var unseen by remember { mutableStateOf(0) }
    var knownLast by remember { mutableStateOf(lines.lastOrNull()?.let { it.n to it.mid }) }
    var knownSize by remember { mutableStateOf(lines.size) }
    LaunchedEffect(Unit) {
        if (lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex)
    }
    LaunchedEffect(Triple(lines.size, lines.lastOrNull()?.n, lines.lastOrNull()?.mid)) {
        val prevLast = knownLast
        val prevSize = knownSize
        knownLast = lines.lastOrNull()?.let { it.n to it.mid }
        knownSize = lines.size
        if (lines.isEmpty() || prevLast == knownLast) return@LaunchedEffect
        val prevIndex = if (prevLast == null) -1 else lines.indexOfLast { it.n == prevLast.first && it.mid == prevLast.second }
        val added =
            when {
                prevIndex >= 0 -> lines.size - 1 - prevIndex
                lines.size > prevSize -> lines.size - prevSize
                else -> 0
            }
        if (added <= 0) return@LaunchedEffect
        val fresh = lines.takeLast(added)
        if (atBottom || fresh.last().fromId == you) {
            listState.animateScrollToItem(lines.lastIndex)
        } else {
            unseen += fresh.count { it.fromId != you }
        }
    }
    LaunchedEffect(atBottom) {
        if (atBottom) unseen = 0
    }
    val selfInfo = rememberSelfInfo()
    val selfAccount = id.my.aurely.app.ui.image.rememberAccountProfile()
    val selfPhoto = selfAccount?.localAvatar
    LaunchedEffect(listState) {
        var height = 0
        var atEnd = true
        snapshotFlow { listState.layoutInfo.viewportSize.height to !listState.canScrollForward }.collect { (now, end) ->
            val before = height
            height = now
            when {
                before == 0 || now == before -> atEnd = end
                atEnd -> listState.scrollBy(100_000f)
                now < before -> listState.scrollBy((before - now).toFloat())
            }
        }
    }
    // Pesan lama tersimpan tanpa foto: pinjam dari pesan lain milik pengirim yang sama.
    val avatarByFrom = remember(lines) { lines.mapNotNull { l -> l.avatar?.let { l.fromId to it } }.toMap() }
    // Kepala tiap tumpukan, supaya bubble lanjutan selebar bubble paling atas.
    val leaders = remember(lines) {
        var lead: TogetherChatMessage? = null
        lines.mapIndexed { i, l ->
            val p = lines.getOrNull(i - 1)
            val starts = p == null || p.fromId != l.fromId || l.tsMs - p.tsMs > GROUP_GAP_MS ||
                DateFormat.format("dd MMM yyyy", p.tsMs).toString() != DateFormat.format("dd MMM yyyy", l.tsMs).toString()
            if (starts) lead = l
            lead ?: l
        }
    }
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            itemsIndexed(lines) { index, line ->
                val prev = lines.getOrNull(index - 1)
                val next = lines.getOrNull(index + 1)
                val first = prev == null || prev.fromId != line.fromId || line.tsMs - prev.tsMs > GROUP_GAP_MS ||
                    DateFormat.format("dd MMM yyyy", prev.tsMs) != DateFormat.format("dd MMM yyyy", line.tsMs)
                val last = next == null || next.fromId != line.fromId || next.tsMs - line.tsMs > GROUP_GAP_MS
                Column(Modifier.fillMaxWidth()) {
                val day = DateFormat.format("dd MMM yyyy", line.tsMs).toString()
                if (prev == null || DateFormat.format("dd MMM yyyy", prev.tsMs).toString() != day) {
                    BasicText(
                        day,
                        style = MvTheme.type.caption.copy(color = MvTheme.colors.inkFaint, fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp),
                    )
                }
                ChatBubble(
                    line = if (line.avatar != null) line else line.copy(avatar = avatarByFrom[line.fromId]),
                    mine = line.fromId == you,
                    selfInfo = selfInfo,
                    selfPhoto = selfPhoto,
                    selfRemotePhoto = selfAccount?.photoUrl,
                    host = hostId != null && line.fromId == hostId,
                    firstOfGroup = first,
                    lastOfGroup = last,
                    leader = leaders.getOrNull(index) ?: line,
                    rooms = rooms,
                    modifier = Modifier.padding(top = if (index == 0) 0.dp else if (first) 10.dp else 2.dp),
                    onReply = { onReply(line) },
                    onQuoteClick = { mid ->
                        val target = lines.indexOfFirst { it.mid == mid }
                        if (target >= 0) scope.launch { listState.animateScrollToItem(target) }
                    },
                    onJoinRoom = onJoinRoom,
                    onReport = onReport?.let { f -> { f(line) } },
                    onBlock = onBlock?.let { f -> { f(line) } },
                    onAvatarClick = onOpenProfile?.let { f -> { f(line) } },
                )
                }
            }
        }
        AnimatedVisibility(
            visible = !atBottom && lines.isNotEmpty(),
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 8.dp),
            enter = fadeIn() + scaleIn(initialScale = 0.8f),
            exit = fadeOut() + scaleOut(targetScale = 0.8f),
        ) {
            ScrollToLatestButton(
                count = unseen,
                onClick = {
                    unseen = 0
                    if (lines.isNotEmpty()) scope.launch { listState.animateScrollToItem(lines.lastIndex) }
                },
            )
        }
    }
}

private const val GROUP_GAP_MS = 5 * 60_000L

/** Ikut menentukan lebar, tapi tingginya nol, tidak digambar, dan tidak bisa diketuk. */
internal fun Modifier.widthOnly(): Modifier =
    clearAndSetSemantics {}.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, 0) {}
    }

@Composable
internal fun ScrollToLatestButton(
    count: Int,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val label =
        if (count > 0) stringResource(R.string.together_chat_new_messages, count) else stringResource(R.string.together_chat_scroll_latest)
    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(c.raised)
                .border(1.dp, c.line, CircleShape)
                .mvTap(0.92f, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            MvIcon(ChevronDownIcon, contentDescription = null, tint = c.ink, size = 20.dp)
        }
        if (count > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .heightIn(min = 18.dp)
                    .widthIn(min = 18.dp)
                    .clip(CircleShape)
                    .background(c.accent)
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    if (count > 99) "99+" else count.toString(),
                    style = MvTheme.type.caption.copy(color = c.onAccent, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp),
                )
            }
        }
    }
}

@Composable
private fun ChatNote(text: String) {
    val c = MvTheme.colors
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        BasicText(text, style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center))
    }
}

@Composable
private fun ChatFooterHint(text: String) {
    val c = MvTheme.colors
    BasicText(
        text,
        style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center),
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 4.dp),
    )
}

private const val SWIPE_REPLY_DP = 56

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatBubble(
    line: TogetherChatMessage,
    mine: Boolean,
    selfInfo: Pair<String?, Int?>,
    selfPhoto: String?,
    selfRemotePhoto: String?,
    host: Boolean,
    firstOfGroup: Boolean,
    lastOfGroup: Boolean,
    leader: TogetherChatMessage,
    rooms: Map<String, PublicTogetherRoom>,
    onReply: () -> Unit,
    onQuoteClick: (String) -> Unit,
    onJoinRoom: ((String) -> Unit)?,
    onReport: (() -> Unit)?,
    onBlock: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onAvatarClick: (() -> Unit)? = null,
) {
    val c = MvTheme.colors
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val canReply = line.mid.isNotEmpty()
    val copyText = line.text.ifEmpty { line.attachment?.url.orEmpty() }
    val hasMenu = canReply || copyText.isNotEmpty()
    val currentReply by rememberUpdatedState(onReply)
    var menuOpen by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf(0f) }
    var armed by remember { mutableStateOf(false) }
    val thresholdPx = with(LocalDensity.current) { SWIPE_REPLY_DP.dp.toPx() }
    val emojiOnly = remember(line) { isEmojiOnly(line) }
    val infos by Friends.infos.collectAsState()
    val signedIn by Friends.me.collectAsState()
    LaunchedEffect(line.fromId, signedIn) { if (!mine) Friends.requestInfo(line.fromId) }
    val info = if (mine) selfInfo else infos[line.fromId]
    val time = DateFormat.format("HH:mm", line.tsMs).toString()
    val shape =
        remember(mine, lastOfGroup) {
            val big = 16.dp
            val small = 5.dp
            if (mine) RoundedCornerShape(big, big, if (lastOfGroup) small else big, big) else RoundedCornerShape(big, big, big, if (lastOfGroup) small else big)
        }
    val optionsLabel = stringResource(R.string.together_chat_message_options)

    val swipe =
        if (canReply) {
            Modifier.pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { armed = false },
                    onDragEnd = {
                        val fire = drag >= thresholdPx
                        scope.launch { animate(drag, 0f) { v, _ -> drag = v } }
                        if (fire) currentReply()
                    },
                    onDragCancel = { scope.launch { animate(drag, 0f) { v, _ -> drag = v } } },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        drag = (drag + dx * 0.55f).coerceIn(0f, thresholdPx * 1.6f)
                        if (!armed && drag >= thresholdPx) {
                            armed = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        } else if (armed && drag < thresholdPx * 0.8f) {
                            armed = false
                        }
                    },
                )
            }
        } else {
            Modifier
        }

    val source = remember { MutableInteractionSource() }
    val bubbleModifier =
        Modifier
            .widthIn(max = 280.dp)
            .clip(shape).background(if (mine) c.accent.copy(alpha = 0.22f) else c.veil(0.08f))
            .let {
                if (hasMenu) {
                    it.combinedClickable(
                        interactionSource = source,
                        indication = null,
                        onLongClickLabel = optionsLabel,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuOpen = true
                        },
                        onClick = {},
                    )
                } else {
                    it
                }
            }.padding(horizontal = 12.dp, vertical = 7.dp)

    Box(modifier.fillMaxWidth().then(swipe)) {
        if (canReply) {
            SwipeReplyIcon(progress = (drag / thresholdPx).coerceIn(0f, 1f), modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp))
        }
        val shift = Modifier.offset { IntOffset(drag.roundToInt(), 0) }
        Row(
            Modifier.fillMaxWidth().then(shift),
            horizontalArrangement = Arrangement.spacedBy(6.dp, if (mine) Alignment.End else Alignment.Start),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (mine) {
                TimeLabel(time)
            } else if (firstOfGroup) {
                ChatAvatar(line, Modifier.align(Alignment.Top), onClick = onAvatarClick)
            } else {
                Spacer(Modifier.width(32.dp))
            }
            Box(Modifier.weight(1f, fill = false)) {
                BubbleBody(
                    line,
                    emojiOnly,
                    rooms,
                    onQuoteClick,
                    onJoinRoom,
                    bubbleModifier,
                    header = if (firstOfGroup) {
                        { SenderHeader(line.fid ?: line.fromId, line.name, info?.first, info?.second, host, if (mine) null else onAvatarClick) { menuOpen = true } }
                    } else {
                        null
                    },
                    ghost = if (firstOfGroup) {
                        null
                    } else {
                        {
                            Column(Modifier.widthOnly()) {
                                SenderHeader(leader.fid ?: leader.fromId, leader.name, info?.first, info?.second, host, null) {}
                                leader.reply?.let { ReplyQuote(name = it.name, text = it.text, kind = it.kind, onClick = null) }
                                BasicText(leader.text, style = MvTheme.type.body)
                            }
                        }
                    },
                )
            }
            if (!mine) {
                TimeLabel(time)
            } else if (firstOfGroup) {
                ChatAvatar(line.copy(avatar = line.avatar ?: selfRemotePhoto), Modifier.align(Alignment.Top), localUri = selfPhoto)
            } else {
                Spacer(Modifier.width(32.dp))
            }
        }
    }

    if (menuOpen) {
        ChatMessageMenu(
            mine = mine,
            blockName = line.name,
            onDismiss = { menuOpen = false },
            onReply = if (canReply) onReply else null,
            onCopy =
                if (copyText.isNotEmpty()) {
                    {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("chat", copyText))
                    }
                } else {
                    null
                },
            onReport = if (!mine && canReply) onReport else null,
            onBlock = if (!mine) onBlock else null,
            preview = {
                val plain =
                    Modifier
                        .widthIn(max = 280.dp)
                        .let { if (emojiOnly) it else it.clip(shape).background(if (mine) c.accent.copy(alpha = 0.22f) else c.raised) }
                        .let { if (emojiOnly) it else it.padding(horizontal = 12.dp, vertical = 7.dp) }
                BubbleBody(line, emojiOnly, rooms, null, null, plain)
            },
        )
    }
}

@Composable
private fun BubbleBody(
    line: TogetherChatMessage,
    emojiOnly: Boolean,
    rooms: Map<String, PublicTogetherRoom>,
    onQuoteClick: ((String) -> Unit)?,
    onJoinRoom: ((String) -> Unit)?,
    modifier: Modifier,
    header: (@Composable () -> Unit)? = null,
    ghost: (@Composable () -> Unit)? = null,
) {
    val c = MvTheme.colors
    Column(modifier) {
        header?.invoke()
        ghost?.invoke()
        line.reply?.let { quote ->
            ReplyQuote(
                name = quote.name,
                text = quote.text,
                kind = quote.kind,
                onClick = if (quote.mid.isNotEmpty() && onQuoteClick != null) ({ onQuoteClick(quote.mid) }) else null,
            )
        }
        // Teks bawaan ajakan ikut disembunyikan kalau room-nya sudah berakhir; teks ketikan sendiri tetap.
        val invite = line.attachment?.takeIf { it.kind == TogetherAttachmentKind.Link }?.let { att -> parseTogetherLink(att.url)?.let { it to att.url } }
        val staleInvite =
            invite != null && rememberRoomGone(invite.first) &&
                (line.text.trim() == stringResource(R.string.together_share_public_text, "").trim() ||
                    line.text.trim() == stringResource(R.string.together_share_public_text, invite.second).trim())
        if (line.text.isNotEmpty() && !staleInvite) {
            val style = if (emojiOnly) MvTheme.type.body.copy(color = c.ink, fontSize = 36.sp, lineHeight = 44.sp) else MvTheme.type.body.copy(color = c.ink)
            BasicText(line.text, style = style)
        }
        line.attachment?.let { att ->
            Spacer(Modifier.height(if (line.text.isNotEmpty()) 6.dp else 2.dp))
            when (att.kind) {
                TogetherAttachmentKind.Image -> ChatImage(key = line.mid.ifEmpty { att.url }, url = att.url)
                TogetherAttachmentKind.Link -> {
                    val code = remember(att.url) { parseTogetherLink(att.url) }
                    if (code != null) {
                        ChatRoomCard(
                            code = code,
                            room = rooms[code.lowercase()],
                            onJoin = onJoinRoom?.let { join -> { join(code) } },
                        )
                    } else {
                        ChatLinkCard(att.url)
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun SenderHeader(fid: String, name: String, username: String?, points: Int?, host: Boolean, onOpen: (() -> Unit)?, onLongClick: () -> Unit) {
    val tap = if (onOpen != null) Modifier.combinedClickable(onClick = onOpen, onLongClick = onLongClick) else Modifier
    val c = MvTheme.colors
    val title = points?.let(::listenerTitleOf)
    Column(Modifier.padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                name,
                style = MvTheme.type.bodyMedium.copy(color = if (host) c.accent else title?.tint() ?: c.ink, fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).then(tap),
            )
        }
        AccountBadge(fid, title)
    }
}

@Composable
private fun rememberSelfInfo(): Pair<String?, Int?> {
    val own = rememberOwnProfile("", null)
    val signedIn by Friends.me.collectAsState()
    val profile by Friends.profile.collectAsState()
    val points = listenerScore(own.libSongs, own.totalPlays)
    LaunchedEffect(points, signedIn) { if (points > 0) Friends.publishPoints(points) }
    val username = signedIn?.let { Friends.shownUsername(it, profile?.username) }
    return username to points
}

private fun isEmojiOnly(line: TogetherChatMessage): Boolean {
    if (line.attachment != null || line.reply != null) return false
    val t = line.text.trim()
    if (t.isEmpty() || t.length > 16) return false
    return t.all {
        it.isSurrogate() || it == ' ' || it == '\u200D' || it == '\uFE0F' || it == '\u203C' || it == '\u2049' || it.code in 0x2190..0x2BFF
    }
}

@Composable
internal fun SwipeReplyIcon(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    Box(
        modifier
            .size(32.dp)
            .graphicsLayer {
                alpha = progress
                scaleX = 0.6f + 0.4f * progress
                scaleY = 0.6f + 0.4f * progress
            }.clip(CircleShape)
            .background(c.veil(0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        MvIcon(ReplyIcon, contentDescription = null, tint = c.ink, size = 16.dp)
    }
}

@Composable
internal fun ChatMessageMenu(
    mine: Boolean,
    blockName: String,
    onDismiss: () -> Unit,
    onReply: (() -> Unit)?,
    onCopy: (() -> Unit)?,
    onReport: (() -> Unit)?,
    onBlock: (() -> Unit)?,
    onDeleteForMe: (() -> Unit)? = null,
    onDeleteForAll: (() -> Unit)? = null,
    preview: @Composable () -> Unit,
) {
    val c = MvTheme.colors
    val dismissLabel = stringResource(R.string.together_chat_menu_dismiss)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val view = LocalView.current
        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window
            if (window != null) {
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.setDimAmount(0.5f)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    val attrs = window.attributes
                    attrs.blurBehindRadius = 32
                    window.attributes = attrs
                }
            }
        }
        val outside = remember { MutableInteractionSource() }
        val inside = remember { MutableInteractionSource() }
        Box(
            Modifier
                .fillMaxSize()
                .clickable(interactionSource = outside, indication = null, onClick = onDismiss)
                .semantics { contentDescription = dismissLabel },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .clickable(interactionSource = inside, indication = null, onClick = {}),
                horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
            ) {
                preview()
                Spacer(Modifier.height(12.dp))
                val card = RoundedCornerShape(18.dp)
                Column(Modifier.width(236.dp).mvPopupSurface(card).clip(card).padding(vertical = 6.dp)) {
                    onReply?.let { act -> MenuRow(stringResource(R.string.together_chat_reply), ReplyIcon, false) { onDismiss(); act() } }
                    onCopy?.let { act -> MenuRow(stringResource(R.string.together_chat_copy), CopyIcon, false) { onDismiss(); act() } }
                    onDeleteForMe?.let { act -> MenuRow(stringResource(R.string.friends_delete_me), DeleteIcon, false) { onDismiss(); act() } }
                    onDeleteForAll?.let { act -> MenuRow(stringResource(R.string.friends_delete_all), DeleteIcon, true) { onDismiss(); act() } }
                    onReport?.let { act -> MenuRow(stringResource(R.string.together_chat_report), ReportIcon, false) { onDismiss(); act() } }
                    onBlock?.let { act -> MenuRow(stringResource(R.string.together_chat_block, blockName), BlockIcon, true) { onDismiss(); act() } }
                }
            }
        }
    }
}

private val DeleteIcon = mvStrokeIcon("ChatDelete", "M4 7 L20 7 M9 7 L9 4 L15 4 L15 7 M6 7 L7 21 L17 21 L18 7")

@Composable
private fun MenuRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    danger: Boolean,
    onClick: () -> Unit,
) {
    val c = MvTheme.colors
    val tint = if (danger) c.danger else c.ink
    Row(
        Modifier.fillMaxWidth().mvTap(0.98f, onClick = onClick).padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            label,
            style = MvTheme.type.bodyMedium.copy(color = tint),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        MvIcon(icon, contentDescription = null, tint = tint, size = 18.dp)
    }
}

/** true kalau room di undangan sudah tidak ada. Dicek ulang tiap menit selama kartunya tampil. */
@Composable
internal fun rememberRoomGone(code: String): Boolean {
    val model = (LocalContext.current.applicationContext as id.my.aurely.app.AurelyApp).togetherModel
    val gone by model.goneRooms.collectAsState()
    val dead = code.lowercase() in gone
    LaunchedEffect(code, dead) {
        while (!dead) {
            model.checkRoom(code)
            kotlinx.coroutines.delay(id.my.aurely.app.together.ROOM_RECHECK_MS)
        }
    }
    return dead
}

@Composable
internal fun ChatRoomCard(
    code: String,
    room: PublicTogetherRoom?,
    onJoin: (() -> Unit)?,
    live: Boolean = true,
) {
    if (rememberRoomGone(code)) {
        ChatMediaCard(
            header = stringResource(R.string.together_title),
            coverUrl = null,
            title = stringResource(R.string.together_chat_room_ended),
            detail = null,
            subtitle = stringResource(R.string.together_chat_room_ended_hint),
            button = "",
            onClick = null,
        )
        return
    }
    val title = room?.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.together_chat_room_card_fallback)
    val subtitle =
        when {
            room == null -> stringResource(R.string.together_chat_room_card_code, code.uppercase())
            // Potret saat diundang: jumlah pendengar tidak ditampilkan karena sudah basi.
            !live -> "@" + room.host
            else -> stringResource(R.string.together_chat_room_card_listening, "@" + room.host, room.listeners)
        }
    ChatMediaCard(
        header = stringResource(R.string.together_title),
        coverUrl = room?.coverUrl,
        title = title,
        detail = room?.nowPlaying,
        subtitle = subtitle,
        button = stringResource(R.string.together_join),
        onClick = onJoin,
    )
}

/** Kartu lagu / room, dipakai public chat dan chat pribadi. */
@Composable
internal fun ChatMediaCard(
    header: String,
    coverUrl: String?,
    title: String,
    detail: String?,
    subtitle: String,
    button: String,
    onClick: (() -> Unit)?,
) {
    val c = MvTheme.colors
    Column(Modifier.fillMaxWidth().widthIn(min = 220.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MvIcon(HeadphonesIcon, contentDescription = null, tint = c.inkMuted, size = 14.dp)
            Spacer(Modifier.width(6.dp))
            BasicText(header, style = MvTheme.type.caption.copy(color = c.inkMuted, fontWeight = FontWeight.SemiBold))
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(c.veil(0.12f)), contentAlignment = Alignment.Center) {
                if (coverUrl != null) {
                    RemoteImage(url = coverUrl, modifier = Modifier.fillMaxSize(), onError = {})
                } else {
                    MvIcon(HeadphonesIcon, contentDescription = null, tint = c.inkMuted, size = 22.dp)
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                BasicText(title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                detail?.let {
                    BasicText(it, style = MvTheme.type.caption.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BasicText(subtitle, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onClick != null) {
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.veil(0.10f))
                    .mvTap(0.97f, onClick = onClick)
                    .semantics { contentDescription = button },
                contentAlignment = Alignment.Center,
            ) {
                BasicText(button, style = MvTheme.type.bodyMedium.copy(color = c.ink))
            }
        }
    }
}

@Composable
private fun ChatAvatar(
    line: TogetherChatMessage,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    localUri: String? = null,
) {
    val c = MvTheme.colors
    val photo = line.avatar
    val openLabel = stringResource(R.string.together_profile_open, line.name)
    val tap = if (onClick != null) Modifier.mvTap(0.9f, onClickLabel = openLabel, onClick = onClick) else Modifier
    Box(modifier.size(32.dp).clip(CircleShape).background(c.veil(0.12f)).then(tap), contentAlignment = Alignment.Center) {
        if (photo != null || localUri != null) {
            ProfileAvatar(photoUrl = photo, name = line.name, size = 32.dp, description = line.name, localUri = localUri)
        } else {
            AvatarFace(
                face = line.face,
                fallbackText = initialsOf(line.name),
                size = 24.dp,
                textColor = c.ink,
                textStyle = MvTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

@Composable
internal fun ReplyQuote(
    name: String,
    text: String,
    kind: TogetherAttachmentKind?,
    onClick: (() -> Unit)?,
) {
    val c = MvTheme.colors
    val body =
        text.ifEmpty {
            stringResource(if (kind == TogetherAttachmentKind.Image) R.string.together_chat_quote_image else R.string.together_chat_quote_link)
        }
    Row(
        Modifier
            .padding(top = 4.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(c.veil(0.08f))
            .let { if (onClick != null) it.mvTap(0.98f, onClick = onClick) else it },
    ) {
        Box(Modifier.width(3.dp).heightIn(min = 32.dp).background(c.accent))
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            BasicText(
                name,
                style = MvTheme.type.caption.copy(color = c.accent, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(body, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ChatLinkCard(url: String) {
    val c = MvTheme.colors
    val uri = LocalUriHandler.current
    val label = stringResource(R.string.together_chat_open_link)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(c.veil(0.08f))
            .mvTap(0.98f, onClick = { openChatUrl(uri, url) })
            .semantics { contentDescription = label }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
            MvIcon(LinkIcon, contentDescription = null, tint = c.ink, size = 16.dp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                togetherLinkHost(url).ifEmpty { url },
                style = MvTheme.type.bodyMedium.copy(color = c.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(url.removePrefix("https://"), style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ChatImage(
    key: String,
    url: String,
) {
    val c = MvTheme.colors
    val uri = LocalUriHandler.current
    var loaded by rememberSaveable(key) { mutableStateOf(false) }
    var failed by rememberSaveable(key) { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val tapToLoad = stringResource(R.string.together_chat_image_tap)
    if (loaded && !failed) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 280.dp)
                .clip(shape)
                .background(c.veil(0.08f))
                .mvTap(0.99f, onClick = { openChatUrl(uri, url) }),
        ) {
            RemoteImage(
                url = url,
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 280.dp),
                contentScale = ContentScale.Fit,
                onError = { failed = true },
            )
        }
    } else {
        Column(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(shape)
                .background(c.veil(0.08f))
                .mvTap(0.98f, onClick = { if (failed) openChatUrl(uri, url) else loaded = true })
                .semantics { contentDescription = tapToLoad }
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            MvIcon(ImageIcon, contentDescription = null, tint = c.inkMuted, size = 22.dp)
            BasicText(
                stringResource(if (failed) R.string.together_chat_image_failed else R.string.together_chat_image_tap),
                style = MvTheme.type.bodyMedium.copy(color = c.ink, textAlign = TextAlign.Center),
            )
            BasicText(
                togetherLinkHost(url).ifEmpty { url },
                style = MvTheme.type.caption.copy(color = c.inkMuted, textAlign = TextAlign.Center),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun openChatUrl(
    handler: androidx.compose.ui.platform.UriHandler,
    url: String,
) {
    if (!url.startsWith("https://")) return
    try {
        handler.openUri(url)
    } catch (_: Exception) {
    }
}

@Composable
private fun ChatInput(
    replyTo: TogetherChatMessage?,
    onClearReply: () -> Unit,
    onSend: (String, String?) -> Boolean,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    var text by remember { mutableStateOf("") }
    val send = {
        val t = text.trim()
        if (t.isNotEmpty() && onSend(t, replyTo?.mid?.takeIf { it.isNotEmpty() })) {
            text = ""
            onClearReply()
        }
    }
    val sendLabel = stringResource(R.string.together_chat_send)
    Column(modifier.fillMaxWidth()) {
        if (replyTo != null) {
            val cancel = stringResource(R.string.together_chat_reply_cancel)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.veil(0.08f))
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(3.dp).height(30.dp).background(c.accent))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    BasicText(
                        stringResource(R.string.together_chat_replying_to, replyTo.name),
                        style = MvTheme.type.caption.copy(color = c.accent, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(
                        replyTo.text.ifEmpty {
                            stringResource(if (replyTo.attachment?.kind == TogetherAttachmentKind.Image) R.string.together_chat_quote_image else R.string.together_chat_quote_link)
                        },
                        style = MvTheme.type.caption.copy(color = c.inkMuted),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    Modifier.size(32.dp).clip(CircleShape).mvTap(0.9f, onClick = onClearReply).semantics { contentDescription = cancel },
                    contentAlignment = Alignment.Center,
                ) {
                    MvIcon(MvIcons.Close, contentDescription = null, tint = c.inkMuted, size = 16.dp)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().height(44.dp).clip(CircleShape).background(c.veil(0.08f)).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                if (text.isEmpty()) BasicText(stringResource(R.string.together_chat_input_hint), style = MvTheme.type.body.copy(color = c.inkMuted))
                BasicTextField(
                    value = text,
                    onValueChange = { text = it.take(CHAT_INPUT_MAX) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    textStyle = MvTheme.type.body.copy(color = c.ink),
                    cursorBrush = SolidColor(c.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val ready = text.isNotBlank()
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (ready) c.accent.copy(alpha = 0.35f) else c.veil(0.12f))
                    .mvTap(0.9f, onClick = { send() })
                    .semantics { contentDescription = sendLabel },
                contentAlignment = Alignment.Center,
            ) {
                MvIcon(SearchIcons.ArrowLeft, contentDescription = null, tint = if (ready) c.ink else c.inkMuted, modifier = Modifier.graphicsLayer { rotationZ = 90f })
            }
        }
    }
}

private const val CHAT_INPUT_MAX = TOGETHER_MAX_CHAT + 520
