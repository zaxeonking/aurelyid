package id.my.aurely.app.ui.friends

import id.my.aurely.app.ui.together.ChatRoomCard
import id.my.aurely.app.ui.together.ChatMediaCard
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.ui.edgeToEdgeDialog
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.StreakLabel
import id.my.aurely.app.ui.together.widthOnly
import androidx.compose.foundation.layout.width
import id.my.aurely.app.ui.image.RolePill
import id.my.aurely.app.roles.rememberRole
import id.my.aurely.app.designsystem.mvTap
import id.my.aurely.app.designsystem.mvPlace
import id.my.aurely.app.designsystem.MvReveal
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import id.my.aurely.app.ui.together.ScrollToLatestButton
import androidx.compose.runtime.derivedStateOf
import android.text.format.DateFormat
import android.content.ClipData
import androidx.compose.animation.core.animate
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import id.my.aurely.app.ui.together.ChatMessageMenu
import id.my.aurely.app.ui.together.ReplyQuote
import id.my.aurely.app.ui.together.SwipeReplyIcon
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.my.aurely.app.MainActivity
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvConfirmDialog
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvIconButton
import id.my.aurely.app.designsystem.MvPill
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvStrokeIcon
import id.my.aurely.app.friends.Collabs
import id.my.aurely.app.friends.DirectMessage
import id.my.aurely.app.friends.FriendLink
import id.my.aurely.app.friends.Friends
import id.my.aurely.app.friends.restoreLeft
import id.my.aurely.app.friends.shownStreak
import id.my.aurely.app.friends.streakDay
import id.my.aurely.app.shell.ShellIcons
import id.my.aurely.app.ui.image.ProfileAvatar
import id.my.aurely.app.ui.image.TierIcon
import id.my.aurely.app.ui.image.labelRes
import id.my.aurely.app.ui.image.tint
import id.my.aurely.app.ui.image.titlePlate
import id.my.aurely.app.ui.player.PlayerIcons
import id.my.aurely.app.ui.together.rememberOwnProfile
import id.my.aurely.shared.history.ListenerTitle
import id.my.aurely.shared.history.listenerScore
import id.my.aurely.shared.history.listenerTitleOf
import kotlinx.coroutines.delay

private val SendIcon = mvStrokeIcon("FriendSend", "M3 4 L21 12 L3 20 L6 12 Z M6 12 L13 12")

private data class Speaker(
    val name: String,
    val username: String?,
    val photo: String?,
    val points: Int?,
)

@Composable
internal fun ChatHeader(link: FriendLink, onBack: () -> Unit) {
    val c = MvTheme.colors
    var username by remember(link.fid) { mutableStateOf<String?>(null) }
    var menu by remember(link.fid) { mutableStateOf(false) }
    LaunchedEffect(link.fid) { Friends.publicUsername(link.fid) { username = it } }
    val fire = shownStreak(link.streak, link.streakDay)
    val presence = rememberPresence(link.fid)
    var replayStreak by remember(link.fid) { mutableStateOf(false) }
    StreakCelebrationGate(link.fid, link.name, fire, link.streakDay - link.streak - link.restores, replayStreak) { replayStreak = false }
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MvIconButton(ShellIcons.ArrowLeft, stringResource(R.string.action_close), onClick = onBack)
            val openProfile = { profileTarget.value = ProfileTarget(link.fid, link.name, link.photo) }
            Box {
                Box(Modifier.clip(CircleShape).clickable(onClick = openProfile)) {
                    ProfileAvatar(photoUrl = link.photo, name = link.name, size = 42.dp, description = link.name)
                }
                if (!link.chatOff) PresenceDot(presence, Modifier.align(Alignment.BottomEnd))
            }
            Column(Modifier.weight(1f).clickable(onClick = openProfile)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(link.name, Modifier.weight(1f, fill = false), style = MvTheme.type.sectionTitle.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (fire > 0) StreakLabel(fire, MvTheme.type.bodyMedium.copy(color = c.inkMuted), Modifier.clickable { replayStreak = true }, dim = link.streakDay < streakDay())
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(username?.let { "@$it" } ?: "#${link.fid}", style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
            }
            MvIconButton(PlayerIcons.MoreVertical, stringResource(R.string.together_chat_message_options), onClick = { menu = !menu })
        }
        val left = restoreLeft(link.streak, link.streakDay, link.restoreUsed)
        if (left > 0 && !link.chatOff) MvPill(text = stringResource(R.string.streak_restore, link.streak.toInt(), left.toInt()), onClick = { Friends.restore(link) })
        if (menu) FriendSheet(link, onDismiss = { menu = false }, onRemoved = { Friends.screen.value = "" })
    }
}

private val ProfileIcon = mvStrokeIcon("FriendProfile", "M12 4 A4 4 0 1 0 12 12 A4 4 0 1 0 12 4 Z M4 21 C4 13 20 13 20 21")
private val UnfriendIcon = mvStrokeIcon("FriendRemove", "M9 4 A4 4 0 1 0 9 12 A4 4 0 1 0 9 4 Z M2 21 C2 13 14 13 15 19 M16 19 L22 19")
private val PinIcon = mvStrokeIcon("FriendPin", "M14 3 L21 10 L17 11 L13 15 L13 19 L5 11 L9 11 L13 7 Z M9 15 L3 21")
private val ReadIcon = mvStrokeIcon("FriendRead", "M2 12 C7 4 17 4 22 12 C17 20 7 20 2 12 Z M12 9 A3 3 0 1 0 12 15 A3 3 0 1 0 12 9 Z")
private val MuteIcon = mvStrokeIcon("FriendMute", "M6 17 L6 11 C6 3 18 3 18 11 L18 17 Z M10 20 L14 20 M3 3 L21 21")
private val ClearIcon = mvStrokeIcon("FriendClear", "M4 7 L20 7 M9 7 L9 4 L15 4 L15 7 M6 7 L7 21 L17 21 L18 7")
private val BlockIcon = mvStrokeIcon("FriendBlock", "M12 3 A9 9 0 1 0 12 21 A9 9 0 1 0 12 3 Z M5.6 5.6 L18.4 18.4")
private val IdIcon = mvStrokeIcon("FriendId", "M3 5 L21 5 L21 19 L3 19 Z M8 9 L8 15 M12 9 L12 15 C18 15 18 9 12 9")

@Composable
internal fun FriendSheet(link: FriendLink, onDismiss: () -> Unit, onRemoved: () -> Unit) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val pinned by Friends.pinned.collectAsState()
    val muted by Friends.muted.collectAsState()
    var username by remember(link.fid) { mutableStateOf<String?>(null) }
    var askUnfriend by remember(link.fid) { mutableStateOf(false) }
    var askClear by remember(link.fid) { mutableStateOf(false) }
    LaunchedEffect(link.fid) { Friends.publicUsername(link.fid) { username = it } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            view.edgeToEdgeDialog()
        }
        CompositionLocalProvider(LocalDensity provides density) {
            val c = MvTheme.colors
            val outside = remember { MutableInteractionSource() }
            val inside = remember { MutableInteractionSource() }
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(outside, null, onClick = onDismiss).statusBarsPadding(),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(c.bg)
                        .clickable(inside, null, onClick = {})
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.align(Alignment.CenterHorizontally).size(width = 36.dp, height = 4.dp).clip(CircleShape).background(c.veil(0.25f)))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        ProfileTap(link.fid, link.name, link.photo) {
                            ProfileAvatar(photoUrl = link.photo, name = link.name, size = 52.dp, description = link.name)
                        }
                        BasicText(
                            username?.let { "@$it" } ?: link.name,
                            style = MvTheme.type.sectionTitle.copy(color = c.ink),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.profileTap(link.fid, link.name, link.photo),
                        )
                    }
                    SheetGroup {
                        SheetRow(ProfileIcon, stringResource(R.string.friends_profile)) {
                            onDismiss()
                            profileTarget.value = ProfileTarget(link.fid, link.name, link.photo)
                        }
                        // Yang diblokir tidak bisa menghapus pertemanan (ditolak rules).
                        if (link.blockedBy.all { it == Friends.me.value }) SheetRow(UnfriendIcon, stringResource(R.string.friends_unfriend)) { askUnfriend = true }
                    }
                    SheetGroup {
                        SheetRow(PinIcon, stringResource(if (link.pair in pinned) R.string.friends_unpin else R.string.friends_pin)) {
                            Friends.togglePin(link.pair)
                            onDismiss()
                        }
                    }
                    SheetGroup {
                        SheetRow(ReadIcon, stringResource(R.string.friends_mark_read)) {
                            Friends.markRead(link)
                            onDismiss()
                        }
                        SheetRow(MuteIcon, stringResource(if (link.fid in muted) R.string.friends_unmute else R.string.friends_mute)) {
                            Friends.toggleMute(link.fid)
                            onDismiss()
                        }
                    }
                    SheetGroup {
                        SheetRow(ClearIcon, stringResource(R.string.friends_clear)) { askClear = true }
                        val blockedList by Friends.blocked.collectAsState()
                        val isBlocked = link.fid in blockedList
                        SheetRow(BlockIcon, stringResource(if (isBlocked) R.string.friends_unblock else R.string.friends_block)) {
                            if (isBlocked) Friends.unblock(link.fid) else Friends.block(link.fid, link.name)
                            onDismiss()
                            onRemoved()
                        }
                    }
                    SheetGroup {
                        SheetRow(IdIcon, stringResource(R.string.friends_copy_id)) {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("id", link.fid))
                            onDismiss()
                        }
                    }
                }
            }
            if (askUnfriend) {
                MvConfirmDialog(
                    title = stringResource(R.string.friends_unfriend_title, link.name),
                    message = stringResource(R.string.friends_unfriend_message),
                    confirmText = stringResource(R.string.friends_unfriend),
                    dismissText = stringResource(R.string.friends_back),
                    onConfirm = {
                        askUnfriend = false
                        Friends.remove(link)
                        onDismiss()
                        onRemoved()
                    },
                    onDismiss = { askUnfriend = false },
                )
            }
            if (askClear) {
                MvConfirmDialog(
                    title = stringResource(R.string.friends_clear_title),
                    message = stringResource(R.string.friends_clear_message),
                    confirmText = stringResource(R.string.friends_clear),
                    dismissText = stringResource(R.string.friends_back),
                    onConfirm = {
                        askClear = false
                        Friends.clearChat(link)
                        onDismiss()
                    },
                    onDismiss = { askClear = false },
                )
            }
        }
    }
}

@Composable
private fun SheetGroup(rows: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(MvTheme.shapes.card).background(MvTheme.colors.veil(0.08f)), content = rows)
}

@Composable
private fun SheetRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    val c = MvTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        MvIcon(icon, contentDescription = null, tint = c.ink, size = 22.dp)
        BasicText(label, style = MvTheme.type.bodyMedium.copy(color = c.ink))
    }
}

@Composable
internal fun ColumnScope.Chat(link: FriendLink) {
    val c = MvTheme.colors
    val messages by Friends.messages.collectAsState()
    var text by remember(link.pair) { mutableStateOf(Friends.drafts[link.pair]?.first.orEmpty()) }
    var replyTo by remember(link.pair) { mutableStateOf(Friends.drafts[link.pair]?.second) }
    // Draf yang baru dipulihkan bukan "sedang mengetik".
    var typed by remember(link.pair) { mutableStateOf(false) }
    SideEffect {
        val draft = text to replyTo
        // Hanya tulis kalau berubah: peta ini dipantau Compose.
        if (text.isEmpty() && replyTo == null) Friends.drafts.remove(link.pair) else if (Friends.drafts[link.pair] != draft) Friends.drafts[link.pair] = draft
    }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    DisposableEffect(link.pair) {
        Friends.openChat(link)
        onDispose { Friends.closeChat() }
    }
    LaunchedEffect(link.pair, link.lastAtMs) {
        while (link.unread && !MainActivity.resumed) delay(1_000)
        Friends.markRead(link)
    }

    val own = rememberOwnProfile("", null)
    val myPoints = listenerScore(own.libSongs, own.totalPlays)
    LaunchedEffect(myPoints) { if (myPoints > 0) Friends.publishPoints(myPoints) }
    var theirUsername by remember(link.fid) { mutableStateOf<String?>(null) }
    var theirPoints by remember(link.fid) { mutableStateOf<Int?>(null) }
    LaunchedEffect(link.fid) {
        Friends.publicInfo(link.fid) { username, points ->
            theirUsername = username
            theirPoints = points ?: 0
        }
    }
    LaunchedEffect(link.fid) { Friends.requestInfo(link.fid) }
    val photos by Friends.photos.collectAsState()
    val them = Speaker(link.name, theirUsername, photos[link.fid] ?: link.photo, theirPoints)
    val myFid by Friends.me.collectAsState()
    val myProfile by Friends.profile.collectAsState()
    val myUsername = Friends.shownUsername(myFid.orEmpty(), myProfile?.username)
    val self = Speaker(Friends.myName(), myUsername, null, myPoints)

    BasicText(
        stringResource(R.string.friends_safety_note),
        style = MvTheme.type.caption.copy(color = c.ink),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .clip(MvTheme.shapes.card)
                .background(Color(0xFFFBBF24).copy(alpha = 0.18f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
    )
    val cleared by Friends.cleared.collectAsState()
    LaunchedEffect(link.pair) { Friends.loadCleared(link.pair) }
    val clearedAt = cleared[link.pair] ?: 0L
    val hiddenAll by Friends.hidden.collectAsState()
    LaunchedEffect(link.pair) { Friends.loadHidden(link.pair) }
    val hiddenIds = hiddenAll[link.pair].orEmpty()
    val newestFirst = messages.asReversed().filter { it.atMs > clearedAt && it.id !in hiddenIds }
    var lastSeen by remember(link.pair) { mutableStateOf<String?>(null) }
    var unseen by remember(link.pair) { mutableStateOf(0) }
    val atBottom by remember(list) { derivedStateOf { list.firstVisibleItemIndex == 0 } }
    LaunchedEffect(newestFirst.firstOrNull()?.id) {
        val newest = newestFirst.firstOrNull() ?: return@LaunchedEffect
        val before = lastSeen
        lastSeen = newest.id
        val added = newestFirst.indexOfFirst { it.id == before }
        when {
            before == null -> list.scrollToItem(0)
            newest.mine || list.firstVisibleItemIndex <= added.coerceAtLeast(1) -> list.animateScrollToItem(0)
            added > 0 -> unseen += added
        }
    }
    LaunchedEffect(atBottom) { if (atBottom) unseen = 0 }
    LaunchedEffect(messages) {
        val target = replyTo ?: return@LaunchedEffect
        if (messages.none { it.id == target.id } && target.atMs >= (messages.firstOrNull()?.atMs ?: 0L)) replyTo = null
    }
    val openedAt = remember(link.pair) { System.currentTimeMillis() }
    val popped = remember(link.pair) { mutableSetOf<String>() }
    // Kepala tiap tumpukan, supaya bubble lanjutan selebar bubble paling atas.
    val leaders = remember(newestFirst) {
        var lead: DirectMessage? = null
        var prev: DirectMessage? = null
        newestFirst.asReversed().associate { m ->
            val p = prev
            val starts = p == null || p.mine != m.mine || m.atMs - p.atMs > 5 * 60_000L ||
                DateFormat.format("dd MMM yyyy", p.atMs).toString() != DateFormat.format("dd MMM yyyy", m.atMs).toString()
            if (starts) lead = m
            prev = m
            m.id to (lead ?: m)
        }
    }
    LaunchedEffect(link.pair, messages.size) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { if (messages.isNotEmpty() && it >= messages.size - 10) Friends.loadOlder(link) }
    }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 12.dp),
            state = list,
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Bottom),
        ) {
            itemsIndexed(newestFirst, key = { _, m -> m.id }) { index, m ->
                val day = DateFormat.format("dd MMM yyyy", m.atMs).toString()
                val older = newestFirst.getOrNull(index + 1)
                val fresh = remember(m.id) { m.atMs >= openedAt - 2_000 && popped.add(m.id) }
                // Menumpuk selama belum dipotong lawan bicara, lewat 5 menit, atau ganti hari.
                val first = older == null || older.mine != m.mine || m.atMs - older.atMs > 5 * 60_000L ||
                    DateFormat.format("dd MMM yyyy", older.atMs).toString() != day
                Column(
                    mvPlace().fillMaxWidth().padding(top = if (first) 8.dp else 0.dp).friendEnter(
                        y = if (fresh) 28 else 10,
                        scale = if (fresh) 0.6f else 0.97f,
                        origin = TransformOrigin(if (m.mine) 1f else 0f, 1f),
                    ),
                ) {
                    if (older == null || DateFormat.format("dd MMM yyyy", older.atMs).toString() != day) {
                        BasicText(
                            day,
                            style = MvTheme.type.caption.copy(color = c.inkFaint, fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp),
                        )
                    }
                    MessageRow(
                        m,
                        link,
                        them,
                        self,
                        myFid.orEmpty(),
                        firstOfGroup = first,
                        leader = leaders[m.id] ?: m,
                        onReply = { replyTo = m },
                        onQuoteClick = { mid ->
                            val at = newestFirst.indexOfFirst { it.id == mid }
                            if (at >= 0) scope.launch { list.animateScrollToItem(at) }
                        },
                    )
                }
            }
        }
        if (!atBottom && newestFirst.isNotEmpty()) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 8.dp)) {
                ScrollToLatestButton(count = unseen, onClick = { scope.launch { list.animateScrollToItem(0) } })
            }
        }
    }
    val typingSent = remember(link.pair) { longArrayOf(0L) }
    fun stopTyping() {
        if (typingSent[0] == 0L) return
        typingSent[0] = 0L
        if (!link.chatOff) Friends.setTyping(link, false)
    }
    LaunchedEffect(link.pair, text) {
        if (!typed || text.isBlank() || link.chatOff) return@LaunchedEffect stopTyping()
        val now = System.currentTimeMillis()
        if (now - typingSent[0] >= 2_500) {
            typingSent[0] = now
            Friends.setTyping(link, true)
        }
        delay(3_000)
        stopTyping()
    }
    DisposableEffect(link.pair) { onDispose { stopTyping() } }
    var theyType by remember(link.pair) { mutableStateOf(false) }
    LaunchedEffect(link.typingAtMs) {
        if (link.typingAtMs > 0 && kotlin.math.abs(System.currentTimeMillis() - link.typingAtMs) < 120_000) {
            theyType = true
            delay(7_000)
        }
        theyType = false
    }
    MvReveal(theyType && !link.chatOff) { TypingDots() }
    if (link.chatOff) {
        val blocked by Friends.blocked.collectAsState()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BasicText(stringResource(R.string.friends_chat_off), Modifier.weight(1f), style = MvTheme.type.caption.copy(color = c.inkMuted))
            if (link.fid in blocked) MvPill(text = stringResource(R.string.friends_unblock), onClick = { Friends.unblock(link.fid) })
        }
        return
    }
    replyTo?.let { target ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    stringResource(R.string.friends_replying_to, if (target.mine) stringResource(R.string.friends_you) else link.name),
                    style = MvTheme.type.caption.copy(color = c.accent, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(target.text, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            MvIcon(MvIcons.Close, contentDescription = null, modifier = Modifier.clickable { replyTo = null }.padding(10.dp), tint = c.inkMuted, size = 18.dp)
        }
    }
    val sendScale by animateFloatAsState(if (text.isBlank()) 0.86f else 1f, spring(dampingRatio = 0.45f, stiffness = 500f), label = "send")
    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Field(text, stringResource(R.string.together_chat_input_hint), Modifier.weight(1f), cursorAtEnd = true) {
            typed = true
            text = it
        }
        Box(
            Modifier
                .padding(start = 8.dp)
                .size(48.dp)
                .graphicsLayer {
                    scaleX = sendScale
                    scaleY = sendScale
                }
                .mvTap(0.82f, onClick = {
                    if (Friends.send(link, text, replyTo)) {
                        text = ""
                        replyTo = null
                    }
                })
                .clip(CircleShape)
                .background(c.accent),
            contentAlignment = Alignment.Center,
        ) {
            MvIcon(SendIcon, contentDescription = stringResource(R.string.together_chat_send), tint = c.bg, size = 22.dp)
        }
    }
}

/** Undangan room: data langsung kalau room-nya publik, kalau tidak potret saat diundang. */
@Composable
private fun InviteCard(m: DirectMessage) {
    val model = (LocalContext.current.applicationContext as AurelyApp).togetherModel
    val rooms by model.publicRooms.collectAsState()
    LaunchedEffect(m.ref) { model.refreshPublicRooms() }
    val live = rooms.firstOrNull { it.code.equals(m.ref, ignoreCase = true) }
    val snapshot = remember(m.card) { Friends.decodeRoomCard(m.ref, m.card) }
    ChatRoomCard(
        code = m.ref,
        room = live ?: snapshot,
        live = live != null,
        onJoin =
            if (m.mine) {
                null
            } else {
                {
                    Friends.joinRequest.value = m.ref
                    Friends.screen.value = null
                }
            },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    m: DirectMessage,
    link: FriendLink,
    who: Speaker,
    self: Speaker,
    myFid: String,
    firstOfGroup: Boolean,
    leader: DirectMessage,
    onReply: () -> Unit,
    onQuoteClick: (String) -> Unit,
) {
    val c = MvTheme.colors
    val time = DateFormat.format("HH:mm", m.atMs).toString()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentReply by rememberUpdatedState(onReply)
    var menuOpen by remember { mutableStateOf(false) }
    var askDeleteMe by remember { mutableStateOf(false) }
    var askDeleteAll by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf(0f) }
    var canDeleteAll by remember(m.id) { mutableStateOf(false) }
    LaunchedEffect(m.id, m.atMs, menuOpen, askDeleteAll) {
        if (!menuOpen && !askDeleteAll) return@LaunchedEffect
        val left = m.atMs + Friends.DELETE_ALL_WINDOW_MS - System.currentTimeMillis()
        canDeleteAll = m.mine && left > 0
        if (canDeleteAll) {
            delay(left)
            canDeleteAll = false
        }
        askDeleteAll = false
    }
    val thresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    val swipe =
        Modifier.pointerInput(m.id) {
            detectHorizontalDragGestures(
                onDragEnd = {
                    val fire = drag >= thresholdPx
                    scope.launch { animate(drag, 0f) { v, _ -> drag = v } }
                    if (fire) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentReply()
                    }
                },
                onDragCancel = { scope.launch { animate(drag, 0f) { v, _ -> drag = v } } },
                onHorizontalDrag = { change, dx ->
                    change.consume()
                    drag = (drag + dx * 0.55f).coerceIn(0f, thresholdPx * 1.6f)
                },
            )
        }
    val head: @Composable () -> Unit = {
        val sender = if (m.mine) self else who
        val senderFid = if (m.mine) myFid else link.fid
        val title = sender.points?.let(::listenerTitleOf)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                sender.name,
                style = MvTheme.type.bodyMedium.copy(color = title?.tint() ?: c.accent, fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).profileTap(senderFid, sender.name, sender.photo) { menuOpen = true },
            )
        }
        AccountBadge(senderFid, title)
    }
    val quoteName = m.reply?.let { if (it.from == link.fid) link.name else stringResource(R.string.friends_you) }
    Box(Modifier.fillMaxWidth().then(swipe)) {
    SwipeReplyIcon(progress = (drag / thresholdPx).coerceIn(0f, 1f), modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp))
        Row(
            Modifier.fillMaxWidth().offset { IntOffset(drag.roundToInt(), 0) },
            horizontalArrangement = Arrangement.spacedBy(6.dp, if (m.mine) Alignment.End else Alignment.Start),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (m.mine) {
                Ticks(m.atMs, link, Modifier)
                TimeLabel(time)
            } else if (!firstOfGroup) {
                Box(Modifier.width(34.dp))
            } else {
                Box(Modifier.align(Alignment.Top).clip(CircleShape).clickable { profileTarget.value = ProfileTarget(link.fid, who.name, who.photo) }) {
                    ProfileAvatar(photoUrl = who.photo, name = who.name, size = 34.dp, description = who.name)
                }
            }
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .widthIn(max = if (m.kind == "song" || m.kind == "invite") 280.dp else 260.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (m.mine) c.accent.copy(alpha = 0.22f) else c.veil(0.08f))
                    .combinedClickable(
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuOpen = true
                        },
                        onClick = { if (m.kind == "song") Friends.playSong(m.ref) },
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                if (!firstOfGroup) {
                    Column(Modifier.widthOnly(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        head()
                        BasicText(leader.text, style = MvTheme.type.body)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (firstOfGroup) head()
                m.reply?.let { quote ->
                    ReplyQuote(name = quoteName.orEmpty(), text = quote.text.ifEmpty { stringResource(R.string.friends_deleted_msg) }, kind = null, onClick = { onQuoteClick(quote.mid) })
                }
                val song = remember(m.kind, m.ref) { if (m.kind == "song") Friends.decodeTrack(m.ref) else null }
                val roomGone = m.kind == "invite" && id.my.aurely.app.ui.together.rememberRoomGone(m.ref)
                if (song == null && !roomGone) BasicText(m.text, style = MvTheme.type.body.copy(color = c.ink))
                if (song != null) {
                    ChatMediaCard(
                        header = stringResource(R.string.friends_card_song),
                        coverUrl = song.coverUrl,
                        title = song.title,
                        detail = song.artistText.takeIf { it.isNotBlank() },
                        subtitle = song.album,
                        button = stringResource(R.string.friends_card_play),
                        onClick = { Friends.playSong(m.ref) },
                    )
                }
                if (m.kind == "collab" && !m.mine) {
                    MvPill(text = stringResource(R.string.collab_open), onClick = { Collabs.invited(m.ref) })
                }
                if (m.kind == "invite") InviteCard(m)
                }
            }
            if (!m.mine) TimeLabel(time)
        }
    }

    val deletedText = stringResource(R.string.friends_deleted_msg)
    if (askDeleteMe) {
        DeleteConfirm(
            R.string.friends_delete_me_title,
            R.string.friends_delete_me_body,
            R.string.friends_delete_me,
            onConfirm = {
                askDeleteMe = false
                Friends.deleteForMe(link, m)
            },
            onDismiss = { askDeleteMe = false },
        )
    }
    if (askDeleteAll) {
        DeleteConfirm(
            R.string.friends_delete_all_title,
            R.string.friends_delete_all_body,
            R.string.friends_delete_all,
            onConfirm = {
                askDeleteAll = false
                Friends.deleteForAll(link, m, deletedText)
            },
            onDismiss = { askDeleteAll = false },
        )
    }

    if (menuOpen) {
        ChatMessageMenu(
            mine = m.mine,
            blockName = who.name,
            onDismiss = { menuOpen = false },
            onReply = onReply,
            onCopy = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("chat", m.text))
            },
            onReport = null,
            onBlock = null,
            onDeleteForMe = { askDeleteMe = true },
            onDeleteForAll = if (canDeleteAll) ({ askDeleteAll = true }) else null,
            preview = {
                BasicText(
                    m.text,
                    style = MvTheme.type.body.copy(color = c.ink),
                    modifier =
                        Modifier
                            .widthIn(max = 280.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.raised)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                )
            },
        )
    }
}

@Composable
private fun DeleteConfirm(title: Int, body: Int, confirm: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    MvConfirmDialog(
        title = stringResource(title),
        message = stringResource(body),
        confirmText = stringResource(confirm),
        dismissText = stringResource(R.string.friends_back),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
internal fun AccountBadge(fid: String?, title: ListenerTitle?) {
    val role = rememberRole(fid)
    if (role != null) RolePill(role) else title?.let { TitleBadge(it) }
}

@Composable
internal fun TitleBadge(title: ListenerTitle) {
    Row(
        Modifier.titlePlate(title).padding(start = 3.dp, end = 14.dp, top = 2.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TierIcon(title, 20.dp)
        BasicText(
            stringResource(title.labelRes()),
            style = MvTheme.type.caption.copy(color = Color.White, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}

@Composable
internal fun TimeLabel(time: String) {
    BasicText(time, style = MvTheme.type.caption.copy(color = MvTheme.colors.inkFaint))
}
