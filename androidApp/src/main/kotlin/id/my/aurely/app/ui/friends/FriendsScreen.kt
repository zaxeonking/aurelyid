package id.my.aurely.app.ui.friends

import android.text.format.DateFormat
import android.text.format.DateUtils
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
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
import id.my.aurely.app.shell.ShellIcons
import id.my.aurely.app.ui.image.ProfileAvatar
import id.my.aurely.app.ui.player.PlayerIcons
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

/** Dipasang sekali di akar: menyalakan pendengar pertemanan dan menampilkan halaman Teman saat diminta. */
@Composable
fun FriendsHost() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Friends.start(context) }
    val screen by Friends.screen.collectAsState()
    screen?.let { FriendsDialog(it) }
}

@Composable
private fun FriendsDialog(target: String) {
    val density = LocalDensity.current
    val links by Friends.links.collectAsState()
    val chat = links.firstOrNull { it.fid == target && it.accepted }
    // Kembali dari chat = ke daftar; dari daftar = tutup.
    val collabId = target.takeIf { it.startsWith("collab:") }?.removePrefix("collab:")
    // Halaman yang dibuka dari daftar kembali ke asalnya; dari daftar = tutup.
    val back = {
        Friends.screen.value =
            when {
                target == "requests" -> "find"
                collabId != null -> "collab"
                target.isNotEmpty() -> ""
                else -> null
            }
    }
    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let {
                it.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                WindowCompat.setDecorFitsSystemWindows(it, false)
                it.setDimAmount(0f)
            }
        }
        // Jendela Dialog memakai kepadatan asli; pasang lagi kepadatan tema (ukuran UI).
        CompositionLocalProvider(LocalDensity provides density) {
            val c = MvTheme.colors
            val failed by Friends.failed.collectAsState()
            Column(Modifier.fillMaxSize().background(c.bg).systemBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MvIconButton(ShellIcons.ArrowLeft, stringResource(R.string.action_close), onClick = back)
                    BasicText(
                        chat?.let { l -> l.name + shownStreak(l.streak, l.streakDay).let { if (it > 0) "  \uD83D\uDD25 $it" else "" } }
                            ?: Collabs.open.collectAsState().value?.takeIf { it.id == collabId }?.name
                            ?: stringResource(
                                when (target) {
                                    "find" -> R.string.friends_find
                                    "requests" -> R.string.friends_requests
                                    "collab" -> R.string.collab_title
                                    else -> R.string.friends_title
                                },
                            ),
                        style = MvTheme.type.sectionTitle.copy(color = c.ink),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                    if (chat != null) {
                        MvPill(text = stringResource(R.string.friends_remove), onClick = { Friends.remove(chat); Friends.screen.value = "" })
                        MvPill(
                            text = stringResource(R.string.friends_block),
                            onClick = { Friends.block(chat.fid, chat.name); Friends.screen.value = "" },
                            modifier = Modifier.padding(start = 6.dp),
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
                if (chat != null) {
                    Chat(chat)
                } else if (collabId != null) {
                    CollabDetail(collabId)
                } else {
                    when (target) {
                        "find" -> FindFriends(links)
                        "requests" -> Requests(links)
                        "collab" -> CollabHome()
                        else -> FriendList(links)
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
    val friends = links.filter { it.accepted }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { MenuRow(PlayerIcons.Users, stringResource(R.string.collab_title)) { Friends.screen.value = "collab" } }
            if (friends.isEmpty()) {
                item { BasicText(stringResource(R.string.friends_empty), style = MvTheme.type.body.copy(color = c.inkMuted)) }
            }
            items(friends, key = { it.pair }) { link ->
                val listening = link.playing.isNotEmpty() && System.currentTimeMillis() - link.playingAtMs < LISTENING_FRESH_MS
                val subtitle = if (listening) stringResource(R.string.friends_listening, link.playing) else link.lastText
                val fire = shownStreak(link.streak, link.streakDay)
                FriendRow(link, if (fire > 0) "\uD83D\uDD25 $fire  $subtitle" else subtitle, onClick = { Friends.screen.value = link.fid }) {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (link.lastAtMs > 0) BasicText(chatTime(link.lastAtMs), style = MvTheme.type.caption.copy(color = c.inkFaint))
                        if (link.unread) Box(Modifier.size(9.dp).clip(CircleShape).background(c.ink))
                    }
                }
            }
        }
        // Tombol pojok kanan bawah: buka halaman cari teman. Titik = ada permintaan masuk.
        Box(Modifier.align(Alignment.BottomEnd).padding(20.dp)) {
            Box(
                Modifier.size(56.dp).clip(MvTheme.shapes.card).background(c.ink).clickable { Friends.screen.value = "find" },
                contentAlignment = Alignment.Center,
            ) {
                MvIcon(PlayerIcons.Plus, contentDescription = stringResource(R.string.friends_find), tint = c.bg, size = 26.dp)
            }
            if (links.any { it.incoming }) Box(Modifier.align(Alignment.TopEnd).size(14.dp).clip(CircleShape).background(c.accent))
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
    val blocked by Friends.blocked.collectAsState()
    val waiting = links.filter { !it.accepted }.sortedByDescending { it.incoming }
    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (waiting.isEmpty()) {
            item { BasicText(stringResource(R.string.friends_no_requests), style = MvTheme.type.body.copy(color = c.inkMuted)) }
        }
        items(waiting, key = { it.pair }) { link ->
            FriendRow(link, stringResource(if (link.incoming) R.string.friends_wants else R.string.friends_waiting)) {
                if (link.incoming) {
                    MvPill(text = stringResource(R.string.friends_accept), onClick = { Friends.accept(link) })
                    MvPill(text = stringResource(R.string.friends_reject), onClick = { Friends.remove(link) })
                } else {
                    MvPill(text = stringResource(R.string.friends_cancel), onClick = { Friends.remove(link) })
                }
            }
        }
        items(blocked.entries.toList(), key = { "block:" + it.key }) { (fid, name) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    stringResource(R.string.friends_blocked, name.ifBlank { fid }),
                    style = MvTheme.type.caption.copy(color = c.inkFaint),
                    modifier = Modifier.weight(1f),
                )
                MvPill(text = stringResource(R.string.friends_unblock), onClick = { Friends.unblock(fid) })
            }
        }
    }
}

@Composable
private fun FriendRow(
    link: FriendLink,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    actions: @Composable () -> Unit,
) = PersonRow(link.name, link.photo, subtitle, onClick, actions)

@Composable
private fun PersonRow(
    name: String,
    photo: String?,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    actions: @Composable () -> Unit,
) {
    val c = MvTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MvTheme.shapes.card)
            .background(c.veil(0.08f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ProfileAvatar(photoUrl = photo, name = name, size = 40.dp, description = name)
        Column(Modifier.weight(1f)) {
            BasicText(name, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) {
                BasicText(subtitle, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        actions()
    }
}

@Composable
private fun ColumnScope.Chat(link: FriendLink) {
    val c = MvTheme.colors
    val messages by Friends.messages.collectAsState()
    var text by remember(link.pair) { mutableStateOf("") }
    DisposableEffect(link.pair) {
        Friends.openChat(link)
        onDispose { Friends.closeChat() }
    }
    var noSong by remember(link.pair) { mutableStateOf(false) }
    LaunchedEffect(link.pair, link.lastAtMs) {
        while (link.unread && !MainActivity.resumed) delay(1_000)
        Friends.markRead(link)
    }
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
        reverseLayout = true,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom),
    ) {
        items(messages.asReversed(), key = { it.id }) { m ->
            Box(Modifier.fillMaxWidth(), contentAlignment = if (m.mine) Alignment.CenterEnd else Alignment.CenterStart) {
                Column(
                    Modifier
                        .widthIn(max = 280.dp)
                        .clip(MvTheme.shapes.card)
                        .background(if (m.mine) c.accent.copy(alpha = 0.28f) else c.veil(0.1f))
                        .then(if (m.kind == "song") Modifier.clickable { Friends.playSong(m.ref) } else Modifier)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    BasicText(m.text, style = MvTheme.type.body.copy(color = c.ink))
                    if (m.kind == "song") {
                        BasicText(stringResource(R.string.friends_tap_play), style = MvTheme.type.caption.copy(color = c.inkMuted))
                    }
                    if (m.kind == "collab" && !m.mine) {
                        MvPill(text = stringResource(R.string.collab_open), onClick = { Collabs.invited(m.ref) }, modifier = Modifier.padding(top = 6.dp))
                    }
                    if (m.kind == "invite" && !m.mine) {
                        MvPill(
                            text = stringResource(R.string.friends_join),
                            onClick = {
                                Friends.joinRequest.value = m.ref
                                Friends.screen.value = null
                            },
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    if (m.mine) Ticks(m.atMs, link, Modifier.align(Alignment.End))
                }
            }
        }
    }
    Row(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MvPill(text = stringResource(R.string.friends_send_song), onClick = { noSong = !Friends.sendCurrentSong(link) })
        MvPill(text = stringResource(R.string.friends_invite), onClick = { Friends.invite(link) })
    }
    if (noSong) {
        BasicText(
            stringResource(R.string.friends_no_song),
            style = MvTheme.type.caption.copy(color = c.inkMuted),
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Field(text, stringResource(R.string.together_chat_input_hint), Modifier.weight(1f)) { text = it.take(500) }
        MvPill(
            text = stringResource(R.string.together_chat_send),
            onClick = { if (Friends.send(link, text)) text = "" },
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** c1 = terkirim ke server, c2 redup = sampai di HP teman, c2 putih = sudah dibaca. */
@Composable
private fun Ticks(atMs: Long, link: FriendLink, modifier: Modifier) {
    val c = MvTheme.colors
    val read = link.readAtMs >= atMs
    val delivered = read || link.deliveredAtMs >= atMs
    BasicText(
        if (delivered) "\u2713\u2713" else "\u2713",
        style = MvTheme.type.caption.copy(color = if (read) c.ink else c.inkFaint),
        modifier = modifier,
    )
}

private const val LISTENING_FRESH_MS = 15 * 60_000L

@Composable
private fun Field(value: String, hint: String, modifier: Modifier, onChange: (String) -> Unit) {
    val c = MvTheme.colors
    Box(modifier.clip(MvTheme.shapes.control).background(c.veil(0.08f)).padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (value.isEmpty()) BasicText(hint, style = MvTheme.type.body.copy(color = c.inkMuted))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            maxLines = 4,
            textStyle = MvTheme.type.body.copy(color = c.ink),
            cursorBrush = SolidColor(c.accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MyIdLine(mine: String) {
    val c = MvTheme.colors
    val profile by Friends.profile.collectAsState()
    SelectionContainer {
        Column {
            profile?.username?.let { BasicText("@$it", style = MvTheme.type.bodyMedium.copy(color = c.ink)) }
            BasicText(stringResource(R.string.friends_my_code, mine), style = MvTheme.type.caption.copy(color = c.inkMuted))
        }
    }
}

@Composable
private fun ColumnScope.FindFriends(links: List<FriendLink>) {
    val c = MvTheme.colors
    val me by Friends.me.collectAsState()
    val blocked by Friends.blocked.collectAsState()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Person>?>(null) }
    if (me == null) {
        BasicText(stringResource(R.string.friends_need_account), style = MvTheme.type.body.copy(color = c.inkMuted), modifier = Modifier.padding(24.dp))
        return
    }
    // Menunggu ketikan berhenti; jawaban lama yang datang terlambat dibuang.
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
    val list = results?.filter { it.fid !in blocked }
    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (query.isEmpty()) {
            item {
                MenuRow(PlayerIcons.Users, stringResource(R.string.friends_requests), links.count { it.incoming }) {
                    Friends.screen.value = "requests"
                }
            }
            item { me?.let { MyIdLine(it) } }
        }
        if (list == null || list.isEmpty()) {
            item {
                BasicText(
                    stringResource(if (list == null) R.string.friends_searching else R.string.friends_no_result),
                    style = MvTheme.type.body.copy(color = c.inkMuted),
                )
            }
        }
        items(list.orEmpty(), key = { it.fid }) { person ->
            val link = links.firstOrNull { it.fid == person.fid }
            PersonRow(person.label, person.photo, if (person.username.isNotBlank() && person.name.isNotBlank()) "@${person.username}" else "") {
                when {
                    link == null -> MvPill(text = stringResource(R.string.friends_add), onClick = { Friends.request(person.fid, person.label, person.photo) })
                    link.accepted -> MvPill(text = stringResource(R.string.friends_chat), onClick = { Friends.screen.value = person.fid })
                    link.incoming -> MvPill(text = stringResource(R.string.friends_accept), onClick = { Friends.accept(link) })
                    else -> MvPill(text = stringResource(R.string.friends_cancel), onClick = { Friends.remove(link) })
                }
            }
        }
    }
}

/** Username dan publik/privat di profil sendiri (Pengaturan). */
@Composable
internal fun MyFriendProfile() {
    val c = MvTheme.colors
    val me by Friends.me.collectAsState()
    val profile by Friends.profile.collectAsState()
    val mine = me ?: return
    val saved = profile ?: return
    var username by remember(saved.username) { mutableStateOf(saved.username.orEmpty()) }
    var public by remember(saved.public) { mutableStateOf(saved.public) }
    var status by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SelectionContainer { BasicText(stringResource(R.string.friends_my_code, mine), style = MvTheme.type.caption.copy(color = c.inkMuted)) }
        Field(username, stringResource(R.string.friends_username_hint), Modifier.fillMaxWidth()) {
            username = it.trim().removePrefix("@").lowercase().take(20)
            status = null
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(true to R.string.friends_public, false to R.string.friends_private).forEach { (value, label) ->
                MvPill(
                    text = stringResource(label),
                    onClick = {
                        public = value
                        status = null
                    },
                    container = if (public == value) c.accent.copy(alpha = 0.3f) else c.card,
                )
            }
            MvPill(
                text = stringResource(R.string.friends_save),
                onClick = {
                    if (!Friends.isUsername(username)) {
                        status = R.string.friends_username_invalid
                    } else {
                        Friends.saveProfile(username, public) { ok -> status = if (ok) R.string.friends_saved else R.string.friends_username_taken }
                    }
                },
            )
        }
        val sharing by Friends.shareListening.collectAsState()
        MvPill(
            text = stringResource(if (sharing) R.string.friends_share_on else R.string.friends_share_off),
            onClick = { Friends.setShareListening(!sharing) },
            container = if (sharing) c.accent.copy(alpha = 0.3f) else c.card,
        )
        BasicText(
            stringResource(status ?: if (public) R.string.friends_public_hint else R.string.friends_private_hint),
            style = MvTheme.type.caption.copy(color = c.inkFaint),
        )
    }
}

/** Tombol pertemanan di bawah kartu profil pengirim chat publik; isinya mengikuti status hubungan. */
@Composable
internal fun FriendAction(fid: String, name: String, photo: String?, onBlocked: () -> Unit) {
    val me by Friends.me.collectAsState()
    val links by Friends.links.collectAsState()
    val blocked by Friends.blocked.collectAsState()
    val failed by Friends.failed.collectAsState()
    if (me == null || me == fid || !Friends.isCode(fid)) return
    val link = links.firstOrNull { it.fid == fid }
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                fid in blocked -> MvPill(text = stringResource(R.string.friends_unblock), onClick = { Friends.unblock(fid) })
                link == null -> MvPill(text = stringResource(R.string.friends_add), onClick = { Friends.request(fid, name, photo) })
                link.accepted -> MvPill(text = stringResource(R.string.friends_chat), onClick = { Friends.screen.value = fid })
                link.incoming -> {
                    MvPill(text = stringResource(R.string.friends_accept), onClick = { Friends.accept(link) })
                    MvPill(text = stringResource(R.string.friends_reject), onClick = { Friends.remove(link) })
                }
                else -> MvPill(text = stringResource(R.string.friends_cancel), onClick = { Friends.remove(link) })
            }
            if (fid !in blocked) {
                MvPill(
                    text = stringResource(R.string.friends_block),
                    onClick = {
                        Friends.block(fid, name)
                        onBlocked()
                    },
                )
            }
        }
        if (failed) BasicText(stringResource(R.string.friends_failed), style = MvTheme.type.caption.copy(color = MvTheme.colors.danger))
    }
}
