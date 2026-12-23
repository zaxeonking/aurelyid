package id.my.aurely.app.ui.friends

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import id.my.aurely.app.ui.edgeToEdgeDialog
import id.my.aurely.app.designsystem.MvIcons
import id.my.aurely.app.designsystem.MvSettingSwitchRow
import id.my.aurely.app.designsystem.mvStrokeIcon
import id.my.aurely.app.designsystem.StreakLabel
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import id.my.aurely.app.ui.image.RolePill
import id.my.aurely.app.roles.rememberRole
import id.my.aurely.app.designsystem.MvButtonVariant
import id.my.aurely.app.designsystem.MvButton
import id.my.aurely.app.designsystem.mvTap
import id.my.aurely.app.designsystem.mvPlace
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.key
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import android.content.Context
import android.content.ClipboardManager
import android.content.ClipData
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import id.my.aurely.app.MainActivity
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvIcon
import id.my.aurely.app.designsystem.MvIconButton
import id.my.aurely.app.designsystem.MvPill
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.friends.Collabs
import id.my.aurely.app.friends.FriendLink
import id.my.aurely.app.friends.Friends
import id.my.aurely.app.friends.Person
import id.my.aurely.app.friends.shownStreak
import id.my.aurely.app.friends.streakDay
import id.my.aurely.app.shell.ShellIcons
import id.my.aurely.app.ui.image.ProfileAvatar
import id.my.aurely.app.ui.player.PlayerIcons
import id.my.aurely.shared.history.listenerTitleOf
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

@Composable
fun FriendsHost() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Friends.start(context) }
    val screen by Friends.screen.collectAsState()
    val reduce = MvTheme.motion.reduce
    val offset = remember { Animatable(1f) }
    var shown by remember { mutableStateOf<String?>(null) }
    SideEffect { screen?.let { shown = it } }
    LaunchedEffect(screen != null) {
        val goal = if (screen != null) 0f else 1f
        if (reduce) offset.snapTo(goal) else offset.animateTo(goal, tween(260, easing = FastOutSlowInEasing))
        if (goal == 1f) shown = null
    }
    (screen ?: shown)?.let { target -> FriendsDialog(target) { offset.value } }
    FriendProfileHost()
}

@Composable
private fun FriendsDialog(target: String, offset: () -> Float) {
    val density = LocalDensity.current
    val links by Friends.links.collectAsState()
    val chat = links.firstOrNull { it.fid == target && it.accepted }
    val collabId = target.takeIf { it.startsWith("collab:") }?.removePrefix("collab:")
    val back = {
        if (Friends.screen.value != null) Friends.screen.value =
            when {
                links.any { it.accepted && target == "person:" + it.fid } -> ""
                target == "requests" || target == "qr" || target.startsWith("person:") -> "find"
                target.isNotEmpty() -> ""
                else -> null
            }
    }
    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            view.edgeToEdgeDialog()
            (view.parent as? DialogWindowProvider)?.window?.setWindowAnimations(0)
        }
        CompositionLocalProvider(LocalDensity provides density) {
            val c = MvTheme.colors
            val failed by Friends.failed.collectAsState()
            Column(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationX = offset() * size.width }
                    .background(c.bg)
                    .systemBarsPadding()
                    .imePadding(),
            ) {
                if (chat != null) {
                    ChatHeader(chat, back)
                } else {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        MvIconButton(ShellIcons.ArrowLeft, stringResource(R.string.action_close), onClick = back)
                        BasicText(
                            Collabs.open.collectAsState().value?.takeIf { it.id == collabId }?.name
                                ?: stringResource(
                                    when (target) {
                                        "find" -> R.string.friends_find
                                        "requests" -> R.string.friends_requests
                                        "qr" -> R.string.qr_title
                                        else -> R.string.friends_title
                                    },
                                ),
                            style = MvTheme.type.sectionTitle.copy(color = c.ink),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(start = 4.dp),
                        )
                    }
                }
                if (failed) {
                    BasicText(
                        stringResource(R.string.friends_failed),
                        style = MvTheme.type.caption.copy(color = c.danger),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                val depth = if (target.isEmpty()) 0 else if (target == "find") 1 else 2
                val lastDepth = remember { intArrayOf(depth) }
                val slide = remember(target) { (if (depth >= lastDepth[0]) 48 else -48).also { lastDepth[0] = depth } }
                key(target) {
                Column(Modifier.weight(1f).fillMaxWidth().friendEnter(x = slide, y = 0, scale = 1f)) {
                if (chat != null) {
                    Chat(chat)
                } else if (collabId != null) {
                    CollabDetail(collabId)
                } else if (target.startsWith("person:")) {
                    FriendPerson(target.removePrefix("person:"), links)
                } else {
                    when (target) {
                        "qr" -> FriendQr()
                        "find" -> FindFriends(links)
                        "requests" -> Requests(links)
                        else -> FriendList(links)
                    }
                }
                }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.FriendList(links: List<FriendLink>) {
    val c = MvTheme.colors
    val me by Friends.me.collectAsState()
    val blocked by Friends.blocked.collectAsState()
    val mine = me
    if (mine == null) {
        BasicText(stringResource(R.string.friends_need_account), style = MvTheme.type.body.copy(color = c.inkMuted), modifier = Modifier.padding(24.dp))
        return
    }
    val pinned by Friends.pinned.collectAsState()
    val friends = links.filter { it.accepted }.sortedByDescending { it.pair in pinned }
    var held by remember { mutableStateOf<String?>(null) }
    val cleared by Friends.cleared.collectAsState()
    LaunchedEffect(friends.map { it.pair }) { friends.forEach { Friends.loadCleared(it.pair) } }
    val chats = friends.filter { it.lastAtMs > (cleared[it.pair] ?: 0L) || !Friends.drafts[it.pair]?.first.isNullOrBlank() }
    val listState = rememberLazyListState()
    val fabShown = !listState.canScrollBackward || listState.lastScrolledBackward || !listState.canScrollForward
    val fab by animateFloatAsState(if (fabShown) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 420f), label = "fab")
    Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (chats.isEmpty()) {
                item { BasicText(stringResource(R.string.friends_no_chats), style = MvTheme.type.body.copy(color = c.inkMuted)) }
            }
            itemsIndexed(chats, key = { _, it -> it.pair }) { index, link ->
                val listening = !link.chatOff && link.playing.isNotEmpty() && System.currentTimeMillis() - link.playingAtMs < LISTENING_FRESH_MS
                val visible = link.lastAtMs > (cleared[link.pair] ?: 0L)
                val preview = if (listening) stringResource(R.string.friends_listening, link.playing) else if (!visible) "" else if (Friends.lastHidden(link)) stringResource(R.string.friends_deleted_msg) else link.lastText
                Box(mvPlace().friendEnter(index).friendScrollFx(listState, link.pair)) {
                val draft = if (link.chatOff) null else Friends.drafts[link.pair]?.first?.takeIf { it.isNotBlank() }?.replace('\n', ' ')
                ChatListRow(
                    link = link,
                    preview = preview,
                    draft = draft,
                    fromMe = draft == null && !listening && visible && link.lastFromMe && preview.isNotEmpty(),
                    pinned = link.pair in pinned,
                    onClick = { Friends.screen.value = link.fid },
                    onLongClick = { held = link.pair },
                )
                }
            }
        }
        friends.firstOrNull { it.pair == held }?.let { FriendSheet(it, onDismiss = { held = null }, onRemoved = {}) }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(20.dp).friendEnter(index = 5, scale = 0.4f).graphicsLayer {
                translationY = (1f - fab) * 110.dp.toPx()
                rotationZ = (1f - fab) * 45f
            },
        ) {
            Box(
                Modifier.size(56.dp).mvTap(0.86f, onClick = { Friends.screen.value = "find" }).clip(CircleShape).background(c.veil(0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                MvIcon(PlayerIcons.Users, contentDescription = stringResource(R.string.friends_find), tint = c.ink, size = 26.dp)
            }
            if (links.any { it.incoming }) Box(Modifier.align(Alignment.TopEnd).size(14.dp).friendPulse().clip(CircleShape).background(c.accent))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatListRow(
    link: FriendLink,
    preview: String,
    draft: String?,
    fromMe: Boolean,
    pinned: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val c = MvTheme.colors
    val infos by Friends.infos.collectAsState()
    LaunchedEffect(link.fid) { Friends.requestInfo(link.fid) }
    val info = infos[link.fid]
    val presence = rememberPresence(link.fid)
    val title = info?.let { listenerTitleOf(it.second ?: 0) }
    val fire = shownStreak(link.streak, link.streakDay)
    Row(
        Modifier.fillMaxWidth().clip(MvTheme.shapes.card).combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box {
            ProfileTap(link.fid, link.name, link.photo) {
                ProfileAvatar(photoUrl = link.photo, name = link.name, size = 56.dp, description = link.name)
            }
            if (!link.chatOff) PresenceDot(presence, Modifier.align(Alignment.BottomEnd))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        link.name,
                        style = MvTheme.type.bodyMedium.copy(color = c.ink, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (fire > 0) StreakLabel(fire, MvTheme.type.bodyMedium.copy(color = c.inkMuted), dim = link.streakDay < streakDay())
                    if (pinned) MvIcon(MvIcons.Pin, contentDescription = null, tint = c.inkMuted, size = 14.dp)
                }
                if (link.lastAtMs > 0) BasicText(chatTime(link.lastAtMs), style = MvTheme.type.caption.copy(color = c.inkFaint))
            }
            Row(
                Modifier.padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AccountBadge(link.fid, title)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (fromMe) {
                    Ticks(link.lastAtMs, link, Modifier)
                    BasicText(stringResource(R.string.friends_you_prefix), style = MvTheme.type.caption.copy(color = c.inkMuted, fontWeight = FontWeight.Bold))
                }
                val label = stringResource(R.string.friends_draft)
                BasicText(
                    buildAnnotatedString {
                        if (draft == null) {
                            append(preview)
                        } else {
                            withStyle(SpanStyle(color = Color(0xFF22C55E), fontWeight = FontWeight.Bold)) { append(label) }
                            append(" ")
                            append(draft)
                        }
                    },
                    style = MvTheme.type.caption.copy(color = if (link.unread) c.ink else c.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (link.unread) Box(Modifier.size(10.dp).clip(CircleShape).background(c.accent))
            }
        }
    }
}

private fun chatTime(ms: Long): String =
    DateFormat.format(if (DateUtils.isToday(ms)) "HH:mm" else "dd/MM/yy", ms).toString()

@Composable
private fun MenuRow(icon: ImageVector, label: String, count: Int = 0, onClick: () -> Unit) {
    val c = MvTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(MvTheme.shapes.card).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(c.ink), contentAlignment = Alignment.Center) {
            MvIcon(icon, contentDescription = null, tint = c.bg, size = 22.dp)
        }
        BasicText(label, style = MvTheme.type.bodyMedium.copy(color = c.ink), modifier = Modifier.weight(1f))
        if (count > 0) BasicText("$count", style = MvTheme.type.bodyMedium.copy(color = c.accent))
    }
}

@Composable
private fun ColumnScope.Requests(links: List<FriendLink>) {
    val c = MvTheme.colors
    val waiting = links.filter { !it.accepted }.sortedByDescending { it.incoming }
    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (waiting.isEmpty()) {
            item { BasicText(stringResource(R.string.friends_no_requests), style = MvTheme.type.body.copy(color = c.inkMuted)) }
        }
        items(waiting, key = { it.pair }) { link ->
            FriendRow(link, stringResource(if (link.incoming) R.string.friends_wants else R.string.friends_waiting)) {
                if (link.incoming) {
                    MvPill(text = stringResource(R.string.friends_accept), onClick = { Friends.accept(link) })
                    MvPill(text = stringResource(R.string.friends_reject), onClick = { Friends.reject(link) })
                } else {
                    MvPill(text = stringResource(R.string.friends_cancel), onClick = { Friends.remove(link) })
                }
            }
        }
    }
}

@Composable
private fun FriendRow(
    link: FriendLink,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    actions: @Composable () -> Unit,
) = PersonRow(link.fid, link.name, link.photo, subtitle, onClick, onLongClick, actions)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PersonRow(
    fid: String,
    name: String,
    photo: String?,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    actions: @Composable () -> Unit,
) {
    val c = MvTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MvTheme.shapes.card)
            .background(c.veil(0.08f))
            .then(if (onClick != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick) else Modifier)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ProfileTap(fid, name, photo) {
            ProfileAvatar(photoUrl = photo, name = name, size = 40.dp, description = name)
        }
        Column(Modifier.weight(1f)) {
            BasicText(name, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.profileTap(fid, name, photo, onLongClick))
            rememberRole(fid)?.let { RolePill(it) }
            if (subtitle.isNotEmpty()) {
                BasicText(
                    subtitle,
                    style = MvTheme.type.caption.copy(color = c.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (subtitle.startsWith("@")) Modifier.profileTap(fid, name, photo, onLongClick) else Modifier,
                )
            }
        }
        actions()
    }
}

@Composable
internal fun Ticks(atMs: Long, link: FriendLink, modifier: Modifier) {
    val c = MvTheme.colors
    val read = link.readAtMs >= atMs
    val delivered = read || link.deliveredAtMs >= atMs
    val tint = if (read) c.ink else c.inkFaint
    Box(modifier) {
        MvIcon(MvIcons.Check, contentDescription = null, tint = tint, size = 14.dp)
        if (delivered) MvIcon(MvIcons.Check, contentDescription = null, modifier = Modifier.padding(start = 5.dp), tint = tint, size = 14.dp)
    }
}

private const val LISTENING_FRESH_MS = 15 * 60_000L

@Composable
internal fun Field(value: String, hint: String, modifier: Modifier, cursorAtEnd: Boolean = false, onChange: (String) -> Unit) {
    val c = MvTheme.colors
    Box(modifier.clip(MvTheme.shapes.control).background(c.veil(0.08f)).padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (value.isEmpty()) BasicText(hint, style = MvTheme.type.body.copy(color = c.inkMuted))
        val style = MvTheme.type.body.copy(color = c.ink)
        if (cursorAtEnd) {
            // Teks yang dipulihkan: kursor mulai di akhir, bukan di depan.
            var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
            BasicTextField(
                value = if (field.text == value) field else TextFieldValue(value, TextRange(value.length)),
                onValueChange = {
                    field = it
                    if (it.text != value) onChange(it.text)
                },
                maxLines = 4,
                textStyle = style,
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                maxLines = 4,
                textStyle = style,
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun MyIdLine(mine: String, showUsername: Boolean = true) {
    val c = MvTheme.colors
    val profile by Friends.profile.collectAsState()
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(MvTheme.shapes.card).background(c.veil(0.08f)).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(stringResource(R.string.friends_id_label), style = MvTheme.type.caption.copy(color = c.inkMuted))
            SelectionContainer { BasicText(mine, style = MvTheme.type.bodyMedium.copy(color = c.ink)) }
            Friends.shownUsername(mine, profile?.username)?.takeIf { showUsername }?.let { BasicText("@$it", style = MvTheme.type.caption.copy(color = c.inkMuted)) }
        }
        MvPill(
            text = stringResource(if (copied) R.string.friends_copied else R.string.friends_copy),
            onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("id", mine))
                copied = true
            },
        )
    }
}

@Composable
private fun ColumnScope.FindFriends(links: List<FriendLink>) {
    val c = MvTheme.colors
    val me by Friends.me.collectAsState()
    val blocked by Friends.blocked.collectAsState()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Person>?>(null) }
    var held by remember { mutableStateOf<String?>(null) }
    if (me == null) {
        BasicText(stringResource(R.string.friends_need_account), style = MvTheme.type.body.copy(color = c.inkMuted), modifier = Modifier.padding(24.dp))
        return
    }
    LaunchedEffect(query, me) {
        var current = true
        results = null
        try {
            delay(350)
            Friends.search(query) { if (current) results = it }
            awaitCancellation()
        } finally {
            current = false
        }
    }
    Field(query, stringResource(R.string.friends_search_hint), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        query = it.take(21).lowercase()
    }
    val friends = links.filter { it.accepted && it.fid !in blocked }.sortedBy { it.name.lowercase() }
    val q = query.trim().removePrefix("@")
    val matches = friends.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.fid == q }
    val others = if (q.isEmpty()) emptyList() else results.orEmpty().filter { p -> p.fid !in blocked && friends.none { it.fid == p.fid } }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (q.isEmpty()) {
                item {
                    MenuRow(PlayerIcons.Users, stringResource(R.string.friends_requests), links.count { it.incoming }) {
                        Friends.screen.value = "requests"
                    }
                }
                item { MenuRow(id.my.aurely.app.ui.together.TogetherQrIcon, stringResource(R.string.qr_title)) { Friends.screen.value = "qr" } }
                item { me?.let { MyIdLine(it) } }
            }
            items(matches, key = { "friend:" + it.fid }) { link ->
                PersonRow(link.fid, link.name, link.photo, "", onClick = { Friends.screen.value = link.fid }, onLongClick = { held = link.pair }) {
                    MvPill(text = stringResource(R.string.friends_chat), onClick = { Friends.screen.value = link.fid })
                }
            }
            items(others, key = { it.fid }) { person ->
                val link = links.firstOrNull { it.fid == person.fid }
                PersonRow(
                    person.fid,
                    person.label,
                    person.photo,
                    if (person.username.isNotBlank() && person.name.isNotBlank()) "@${person.username}" else "",
                    onClick = { profileTarget.value = ProfileTarget(person.fid, person.label, person.photo) },
                ) {
                    when {
                        link == null -> MvPill(text = stringResource(R.string.friends_add), onClick = { Friends.request(person.fid, person.label, person.photo) })
                        link.incoming -> MvPill(text = stringResource(R.string.friends_accept), onClick = { Friends.accept(link) })
                        else -> MvPill(text = stringResource(R.string.friends_cancel), onClick = { Friends.remove(link) })
                    }
                }
            }
            if (q.isEmpty() && blocked.isNotEmpty()) {
                item(key = "blocked-title") {
                    BasicText(
                        stringResource(R.string.friends_blocked_title),
                        style = MvTheme.type.sectionTitle.copy(color = c.ink),
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                items(blocked.entries.toList(), key = { "block:" + it.key }) { (fid, name) ->
                    val link = links.firstOrNull { it.fid == fid && it.accepted }
                    PersonRow(
                        fid,
                        link?.name ?: name.ifBlank { fid },
                        link?.photo,
                        "",
                        onClick = { if (link != null) Friends.screen.value = fid },
                    ) {
                        MvPill(text = stringResource(R.string.friends_unblock), onClick = { Friends.unblock(fid) })
                    }
                }
            }
            if (matches.isEmpty() && others.isEmpty() && (q.isNotEmpty() || blocked.isEmpty())) {
                item {
                    BasicText(
                        stringResource(
                            when {
                                q.isEmpty() -> R.string.friends_empty
                                results == null -> R.string.friends_searching
                                else -> R.string.friends_no_result
                            },
                        ),
                        style = MvTheme.type.body.copy(color = c.inkMuted),
                    )
                }
            }
        }
        friends.firstOrNull { it.pair == held }?.let { FriendSheet(it, onDismiss = { held = null }, onRemoved = {}) }
    }
}

private val ShareEyeIcon = mvStrokeIcon("FriendShareEye", "M2 12 C7 4 17 4 22 12 C17 20 7 20 2 12 Z M12 9 A3 3 0 1 0 12 15 A3 3 0 1 0 12 9 Z")

@Composable
internal fun MyFriendProfile() {
    val c = MvTheme.colors
    val me by Friends.me.collectAsState()
    val profile by Friends.profile.collectAsState()
    val mine = me ?: return
    val saved = profile ?: return
    var username by remember(saved.username) { mutableStateOf(saved.username.orEmpty()) }
    var status by remember { mutableStateOf<Int?>(null) }
    val sharing by Friends.shareListening.collectAsState()
    val changed = username.isNotBlank() && username != saved.username.orEmpty()
    val failed = status == R.string.friends_username_invalid || status == R.string.friends_username_taken
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MyIdLine(mine, showUsername = false)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(stringResource(R.string.friends_username_hint), style = MvTheme.type.caption.copy(color = c.inkMuted))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(username, stringResource(R.string.friends_username_hint), Modifier.weight(1f)) {
                    username = it.trim().removePrefix("@").lowercase().take(20)
                    status = null
                }
                MvButton(
                    text = stringResource(R.string.friends_save),
                    enabled = changed,
                    onClick = {
                        username = Friends.cleanUsername(username)
                        if (!Friends.isUsername(username)) {
                            status = R.string.friends_username_invalid
                        } else {
                            Friends.saveProfile(username) { ok -> status = if (ok) R.string.friends_saved else R.string.friends_username_taken }
                        }
                    },
                )
            }
            BasicText(
                stringResource(status ?: R.string.friends_public_hint),
                style = MvTheme.type.caption.copy(color = if (failed) c.danger else c.inkFaint),
            )
        }
        MvSettingSwitchRow(
            checked = sharing,
            onCheckedChange = { Friends.setShareListening(it) },
            icon = ShareEyeIcon,
            label = stringResource(R.string.friends_share_label),
            hint = stringResource(R.string.friends_share_hint),
        )
    }
}

@Composable
internal fun FriendAction(fid: String, name: String, photo: String?, onBlocked: () -> Unit) {
    val me by Friends.me.collectAsState()
    val links by Friends.links.collectAsState()
    val blocked by Friends.blocked.collectAsState()
    val failed by Friends.failed.collectAsState()
    if (me == null || me == fid || !Friends.isCode(fid)) return
    val link = links.firstOrNull { it.fid == fid }
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable
            fun action(label: Int, main: Boolean = true, onClick: () -> Unit) {
                MvButton(
                    text = stringResource(label),
                    onClick = onClick,
                    modifier = Modifier.weight(1f),
                    variant = if (main) MvButtonVariant.Primary else MvButtonVariant.Secondary,
                    large = true,
                    horizontalPadding = 8.dp,
                )
            }
            when {
                fid in blocked -> action(R.string.friends_unblock) { Friends.unblock(fid) }
                link == null -> action(R.string.friends_add) { Friends.request(fid, name, photo) }
                link.accepted -> action(R.string.friends_chat) { Friends.screen.value = fid }
                link.incoming -> {
                    action(R.string.friends_accept) { Friends.accept(link) }
                    action(R.string.friends_reject, main = false) { Friends.reject(link) }
                }
                else -> action(R.string.friends_cancel, main = false) { Friends.remove(link) }
            }
            if (fid !in blocked) {
                action(R.string.friends_block, main = false) {
                    Friends.block(fid, name)
                    onBlocked()
                }
            }
        }
        if (failed) BasicText(stringResource(R.string.friends_failed), style = MvTheme.type.caption.copy(color = MvTheme.colors.danger))
    }
}
