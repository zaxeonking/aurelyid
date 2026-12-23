package id.my.aurely.app.ui.settings

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.my.aurely.app.designsystem.MvButton
import id.my.aurely.app.designsystem.MvButtonVariant
import id.my.aurely.app.designsystem.MvConfirmDialog
import id.my.aurely.app.designsystem.MvIconButton
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.app.feedback.AdminApi
import id.my.aurely.app.feedback.AdminFeedback
import id.my.aurely.app.feedback.AdminThread
import id.my.aurely.app.feedback.OfficialMessage
import id.my.aurely.app.roles.Boosts
import id.my.aurely.app.roles.INFINITE
import id.my.aurely.app.roles.Roles
import id.my.aurely.app.shell.ShellIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AdminTab(val label: String) { Push("Notifikasi"), Inbox("Masukan"), Chat("Chat"), Stats("Stats"), Collab("Collaborator") }

private val PushTypes =
    listOf("announcement", "artist_release", "share_updated", "together_invite", "together_chat", "friend_request", "friend_accept", "friend_reject", "friend_message")

private enum class PushTarget(val label: String) { Me("HP saya"), Uids("UID"), All("Semua") }

@Composable
internal fun AdminScreen(
    contentPadding: PaddingValues,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MvTheme.colors
    var tab by remember { mutableStateOf(AdminTab.Push) }
    var chatUid by remember { mutableStateOf("") }
    BackHandler { if (chatUid.isNotEmpty()) chatUid = "" else onUp() }
    Column(
        modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 32.dp)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MvIconButton(ShellIcons.ArrowLeft, "Kembali", onClick = onUp)
            BasicText("Admin", style = MvTheme.type.settingsTitle.copy(color = c.ink), modifier = Modifier.padding(start = 8.dp))
        }
        Choices(AdminTab.entries, tab, { it.label }) {
            tab = it
            chatUid = ""
        }
        when (tab) {
            AdminTab.Push -> PushPanel()
            AdminTab.Inbox ->
                InboxPanel(onChat = {
                    chatUid = it
                    tab = AdminTab.Chat
                })
            AdminTab.Chat -> ChatPanel(chatUid) { chatUid = it }
            AdminTab.Stats -> StatsPanel()
            AdminTab.Collab -> CollaboratorPanel()
        }
    }
}

@Composable
private fun <T> Choices(all: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        all.forEach {
            MvButton(label(it), onClick = { onPick(it) }, variant = if (it == selected) MvButtonVariant.Primary else MvButtonVariant.Secondary)
        }
    }
}

@Composable
private fun Field(value: String, hint: String, max: Int, lines: Int = 1, onChange: (String) -> Unit) {
    val c = MvTheme.colors
    Column(Modifier.fillMaxWidth().mvSurface(MvSurfaceRole.Raised, MvTheme.shapes.card, solid = true).padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (value.isEmpty()) BasicText(hint, style = MvTheme.type.caption.copy(color = c.inkFaint))
        BasicTextField(
            value = value,
            onValueChange = { onChange(it.take(max)) },
            singleLine = lines == 1,
            minLines = lines,
            textStyle = MvTheme.type.body.copy(color = c.ink),
            cursorBrush = SolidColor(c.accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Note(text: String) {
    if (text.isNotEmpty()) BasicText(text, style = MvTheme.type.caption.copy(color = MvTheme.colors.inkMuted))
}

@Composable
private fun time(at: Long): String =
    DateUtils.formatDateTime(LocalContext.current, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)

@Composable
private fun PushPanel() {
    val scope = rememberCoroutineScope()
    var type by remember { mutableStateOf(PushTypes.first()) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var route by remember { mutableStateOf("") }
    var target by remember { mutableStateOf(PushTarget.Me) }
    var uids by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmAll by remember { mutableStateOf(false) }
    var pickType by remember { mutableStateOf(false) }

    fun send() {
        val list =
            when (target) {
                PushTarget.Me -> listOfNotNull(AdminApi.myUid)
                PushTarget.Uids -> uids.split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
                PushTarget.All -> null
            }
        busy = true
        note = ""
        scope.launch {
            val r = AdminApi.push(type, title, body, route, list)
            note =
                when {
                    !r.ok -> "Gagal: ${r.error}"
                    r.data.optString("mode") == "topic" -> "Terkirim ke semua."
                    else -> "Terkirim ${r.data.optInt("sent")} dari ${r.data.optInt("targets")} perangkat."
                }
            busy = false
        }
    }

    MvButton("Jenis: $type", onClick = { pickType = !pickType }, variant = MvButtonVariant.Secondary, modifier = Modifier.fillMaxWidth())
    if (pickType) {
        PushTypes.forEach {
            MvButton(it, onClick = { type = it; pickType = false }, variant = MvButtonVariant.Secondary, modifier = Modifier.fillMaxWidth())
        }
    }
    Field(title, "Judul", 80) { title = it }
    Field(body, "Isi pesan", 240, lines = 3) { body = it }
    Field(route, "Link aurely:// (opsional)", 512) { route = it }
    Choices(PushTarget.entries, target, { it.label }) { target = it }
    if (target == PushTarget.Uids) Field(uids, "UID, pisahkan dengan koma", 4000, lines = 2) { uids = it }
    MvButton(
        if (busy) "Mengirim…" else "Kirim",
        onClick = { if (target == PushTarget.All) confirmAll = true else send() },
        enabled = !busy && title.isNotBlank(),
        modifier = Modifier.fillMaxWidth(),
    )
    Note(note)
    if (confirmAll) {
        MvConfirmDialog(
            title = "Kirim ke semua?",
            message = "Notifikasi \"$title\" masuk ke HP semua pengguna.",
            confirmText = "Kirim",
            dismissText = "Batal",
            onConfirm = { confirmAll = false; send() },
            onDismiss = { confirmAll = false },
        )
    }
}

@Composable
private fun InboxPanel(onChat: (String) -> Unit) {
    val c = MvTheme.colors
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<AdminFeedback>?>(null) }
    var drafts by remember { mutableStateOf(mapOf<String, String>()) }
    var note by remember { mutableStateOf("Memuat…") }
    var deleting by remember { mutableStateOf<String?>(null) }

    suspend fun load() {
        val next = AdminApi.feedback()
        if (next != null) items = next
        note = if (next == null) "Gagal memuat." else if (next.isEmpty()) "Belum ada masukan." else ""
    }
    LaunchedEffect(Unit) { load() }

    MvButton("Muat ulang", onClick = { scope.launch { load() } }, variant = MvButtonVariant.Secondary)
    Note(note)
    items.orEmpty().forEach { item ->
        Column(
            Modifier.fillMaxWidth().mvSurface(MvSurfaceRole.Card, MvTheme.shapes.card, solid = true).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Note("${time(item.at)}, dari ${item.source} ${item.version}")
            BasicText(item.message, style = MvTheme.type.body.copy(color = c.ink))
            Note(if (item.contact.isNotEmpty()) "Kontak: ${item.contact}" else item.uid?.let { "UID: $it" } ?: "Tanpa login dan kontak, tidak bisa dibalas.")
            item.reply?.let { Note("Balasan: $it") }
            val uid = item.uid
            val draft = drafts[item.id].orEmpty()
            if (uid != null) Field(draft, if (item.reply == null) "Tulis balasan" else "Ganti balasan", 2000, lines = 2) { drafts = drafts + (item.id to it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (uid != null) {
                    MvButton("Balas", enabled = draft.isNotBlank(), onClick = {
                        scope.launch {
                            val r = AdminApi.reply(item.id, draft)
                            if (r.ok) {
                                drafts = drafts - item.id
                                load()
                                note = if (r.data.optBoolean("notified")) "Balasan terkirim." else "Balasan disimpan, tanpa notif."
                            } else {
                                note = "Gagal: ${r.error}"
                            }
                        }
                    })
                    MvButton("Chat", onClick = { onChat(uid) }, variant = MvButtonVariant.Secondary)
                }
                MvButton("Hapus", onClick = { deleting = item.id }, variant = MvButtonVariant.Secondary)
            }
        }
    }
    deleting?.let { id ->
        MvConfirmDialog(
            title = "Hapus masukan?",
            message = "Masukan ini dihapus dari server.",
            confirmText = "Hapus",
            dismissText = "Batal",
            onConfirm = {
                deleting = null
                scope.launch {
                    val r = AdminApi.delete(id)
                    if (r.ok) load() else note = "Gagal: ${r.error}"
                }
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun ChatPanel(open: String, onOpen: (String) -> Unit) {
    val c = MvTheme.colors
    val scope = rememberCoroutineScope()
    var threads by remember { mutableStateOf<List<AdminThread>?>(null) }
    var messages by remember(open) { mutableStateOf<List<OfficialMessage>?>(null) }
    var target by remember { mutableStateOf("") }
    var text by remember(open) { mutableStateOf("") }
    var note by remember(open) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    suspend fun load() {
        val failed =
            if (open.isEmpty()) {
                AdminApi.threads()?.also { threads = it } == null
            } else {
                AdminApi.messages(open)?.also { messages = it } == null
            }
        if (failed) note = "Gagal memuat."
    }
    LaunchedEffect(open) {
        while (true) {
            load()
            delay(10_000)
        }
    }

    if (open.isEmpty()) {
        Field(target, "UID user", 128) { target = it }
        MvButton("Mulai", enabled = target.isNotBlank(), onClick = { onOpen(target.trim()) })
        if (threads?.isEmpty() == true) Note("Belum ada chat.")
        threads.orEmpty().forEach { t ->
            Note("${t.uid}, ${time(t.last.at)}")
            MvButton(
                (if (t.last.fromAdmin) "Kamu: " else "") + t.last.text.take(40),
                onClick = { onOpen(t.uid) },
                variant = MvButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        MvButton("Daftar chat", onClick = { onOpen("") }, variant = MvButtonVariant.Secondary)
        Note(open)
        messages.orEmpty().forEach { m ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = if (m.fromAdmin) Alignment.End else Alignment.Start) {
                Column(
                    Modifier.fillMaxWidth(0.85f).mvSurface(if (m.fromAdmin) MvSurfaceRole.Raised else MvSurfaceRole.Card, MvTheme.shapes.card, solid = true).padding(12.dp),
                ) {
                    BasicText(m.text, style = MvTheme.type.body.copy(color = c.ink))
                    Note((if (m.fromAdmin) "Admin, " else "") + time(m.at))
                }
            }
        }
        Field(text, "Tulis pesan", 2000, lines = 2) { text = it }
        MvButton("Kirim", enabled = !busy && text.isNotBlank(), onClick = {
            busy = true
            scope.launch {
                val r = AdminApi.sendChat(open, text)
                if (r.ok) {
                    text = ""
                    note = if (r.data.optBoolean("notified")) "" else "Pesan disimpan, tanpa notif."
                    load()
                } else {
                    note = "Gagal: ${r.error}"
                }
                busy = false
            }
        })
    }
    Note(note)
}

private val StatFields =
    listOf(
        "songs" to "Songs",
        "playlists" to "Playlists",
        "likes" to "Likes",
        "minutes" to "Menit didengar",
        "plays" to "Times played",
        "uniqueTracks" to "Different songs",
        "uniqueArtists" to "Different artists",
        "activeDays" to "Active days (maks 30)",
    )

private val FidPattern = Regex("[0-9a-f]{12}")

private enum class StatTarget(val label: String) { One("Satu user"), All("Semua user") }

@Composable
private fun StatsPanel() {
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf(StatTarget.One) }
    var fid by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf<Boosts?>(null) }
    var values by remember { mutableStateOf(mapOf<String, String>()) }
    var note by remember { mutableStateOf("Memuat…") }
    var busy by remember { mutableStateOf(false) }
    var confirmAll by remember { mutableStateOf(false) }

    val key = if (target == StatTarget.All) null else fid.trim().lowercase()
    val valid = key == null || FidPattern.matches(key)

    suspend fun load() {
        val r = AdminApi.boost()
        saved = if (r.ok) Boosts.parse(r.data) else null
        note = if (r.ok) "" else "Gagal memuat: ${r.error}"
    }
    LaunchedEffect(Unit) { load() }
    // Kolom diisi bonus yang sedang berlaku untuk target terpilih.
    LaunchedEffect(saved, key) {
        val current = if (key == null) saved?.all else saved?.users?.get(key)
        values = current.orEmpty().mapValues { if (it.value == INFINITE) "\u221E" else it.value.toString() }
    }

    fun save() {
        val numbers =
            StatFields.associate { (name, _) ->
                val text = values[name].orEmpty().trim()
                name to
                    when {
                        text.isEmpty() -> 0
                        text == "\u221E" || text.equals("inf", ignoreCase = true) -> INFINITE
                        else -> text.toIntOrNull()?.takeIf { it in -1_000_000..1_000_000 }
                    }
            }
        if (numbers.values.any { it == null }) {
            note = "Isi angka bulat (maksimal 1.000.000) atau \u221E."
            return
        }
        busy = true
        note = ""
        scope.launch {
            val r = AdminApi.setStats(key, numbers.mapValues { it.value ?: 0 })
            if (r.ok) {
                load()
                Roles.refresh(force = true)
                note = "Tersimpan."
            } else {
                note = "Gagal: ${r.error}"
            }
            busy = false
        }
    }

    Note("Angka di sini ditambahkan ke angka asli. Kosong atau 0 = tanpa tambahan, minus = mengurangi, \u221E = tak hingga.")
    Choices(StatTarget.entries, target, { it.label }) { target = it }
    if (target == StatTarget.One) {
        Field(fid, "ID user (12 karakter, ada di profil)", 12) { fid = it }
        MvButton("Pakai ID saya", onClick = { fid = Roles.myFid.value.orEmpty() }, variant = MvButtonVariant.Secondary)
    }
    if (valid && saved != null) {
        StatFields.forEach { (name, label) ->
            Note(label)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Field(values[name].orEmpty(), "0", 8) { values = values + (name to it) }
                }
                MvButton("\u221E", onClick = { values = values + (name to "\u221E") }, variant = MvButtonVariant.Secondary)
            }
        }
        MvButton(
            if (busy) "Menyimpan…" else "Simpan",
            onClick = { if (key == null) confirmAll = true else save() },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (saved == null) MvButton("Muat ulang", onClick = { scope.launch { load() } }, variant = MvButtonVariant.Secondary)
    Note(note)
    if (confirmAll) {
        MvConfirmDialog(
            title = "Ubah semua user?",
            message = "Tambahan ini berlaku untuk profil semua pengguna.",
            confirmText = "Simpan",
            dismissText = "Batal",
            onConfirm = { confirmAll = false; save() },
            onDismiss = { confirmAll = false },
        )
    }
}

@Composable
private fun CollaboratorPanel() {
    val scope = rememberCoroutineScope()
    var fid by remember { mutableStateOf("") }
    var added by remember { mutableStateOf<List<String>>(emptyList()) }
    var fixed by remember { mutableStateOf<List<String>>(emptyList()) }
    var note by remember { mutableStateOf("Memuat…") }

    suspend fun load() {
        val r = AdminApi.boost()
        fun list(name: String) = r.data.optJSONArray(name)?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
        if (r.ok) {
            added = list("collaborators")
            fixed = list("envCollaborators")
        }
        note = if (r.ok) "" else "Gagal memuat: ${r.error}"
    }
    LaunchedEffect(Unit) { load() }

    fun set(id: String, on: Boolean) {
        scope.launch {
            val r = AdminApi.setCollaborator(id, on)
            if (r.ok) {
                fid = ""
                load()
                Roles.refresh(force = true)
            } else {
                note = "Gagal: ${r.error}"
            }
        }
    }

    val id = fid.trim().lowercase()
    Field(fid, "ID user (12 karakter, ada di profil)", 12) { fid = it }
    MvButton("Jadikan Collaborator", onClick = { set(id, true) }, enabled = FidPattern.matches(id), modifier = Modifier.fillMaxWidth())
    Note(note)
    added.forEach {
        Note(it)
        MvButton("Cabut", onClick = { set(it, false) }, variant = MvButtonVariant.Secondary)
    }
    fixed.forEach { Note("$it (dari COLLAB_UIDS di server, tidak bisa dicabut dari sini)") }
}
