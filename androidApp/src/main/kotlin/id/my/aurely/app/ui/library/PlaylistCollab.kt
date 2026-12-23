package id.my.aurely.app.ui.library

import id.my.aurely.app.designsystem.StreakLabel
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvPill
import id.my.aurely.app.designsystem.MvSheetAction
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.friends.CollabList
import id.my.aurely.app.friends.Collabs
import id.my.aurely.app.friends.Friends
import id.my.aurely.app.friends.Mirror
import id.my.aurely.app.friends.shownStreak
import id.my.aurely.app.friends.streakDay
import id.my.aurely.app.ui.image.ProfileAvatar
import id.my.aurely.shared.domain.track.Track

@Composable
internal fun rememberCollab(playlistId: String): CollabList? {
    val app = LocalContext.current.applicationContext as AurelyApp
    val lists by Collabs.lists.collectAsState()
    val me by Friends.me.collectAsState()
    return remember(lists, me, playlistId) { Mirror.linked(app, lists, playlistId) }
}

@Composable
internal fun PlaylistPeople(collab: CollabList?, onClick: () -> Unit) {
    val c = MvTheme.colors
    val me by Friends.me.collectAsState()
    val mine = me ?: return
    Row(
        Modifier.padding(top = 8.dp).clip(MvTheme.shapes.control).clickable(onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(c.veil(0.16f)), contentAlignment = Alignment.Center) {
            BasicText("+", style = MvTheme.type.bodyLarge.copy(color = c.ink))
        }
        val members = collab?.members ?: listOf(mine)
        members.take(4).forEach {
            val name = collab?.names?.get(it) ?: Friends.myName()
            val photo = (collab?.photos?.get(it) ?: Friends.myPhoto()).ifEmpty { null }
            ProfileAvatar(photoUrl = photo, name = name, size = 28.dp, description = name)
        }
        val label = members.joinToString { collab?.names?.get(it) ?: Friends.myName() }
        BasicText(
            label,
            style = MvTheme.type.bodyMedium.copy(color = c.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (collab != null && collab.members.size >= 2) {
            val fire = shownStreak(collab.streak, collab.streakDay)
            if (fire > 0) StreakLabel(fire, MvTheme.type.bodyMedium.copy(color = c.inkMuted), dim = collab.streakDay < streakDay())
        }
    }
}

@Composable
internal fun PeopleSheet(playlistId: String, onAdd: () -> Unit, onDone: () -> Unit) {
    val c = MvTheme.colors
    val collab = rememberCollab(playlistId)
    val tracks by Collabs.tracks.collectAsState()
    val me by Friends.me.collectAsState()
    val mine = me ?: return
    // Tindakan yang menunggu tap kedua: fid anggota, atau "" untuk berhenti/keluar.
    var ask by remember { mutableStateOf<String?>(null) }
    val shared = collab?.id
    DisposableEffect(shared) {
        if (shared != null) Collabs.show(shared)
        onDispose { if (shared != null) Collabs.close() }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MvSheetAction(label = stringResource(R.string.collab_add_person), onClick = onAdd)
        (collab?.members ?: listOf(mine)).forEach {
            val name = collab?.names?.get(it) ?: Friends.myName()
            val photo = (collab?.photos?.get(it) ?: Friends.myPhoto()).ifEmpty { null }
            val owner = collab == null || collab.owner == it
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileAvatar(photoUrl = photo, name = name, size = 40.dp, description = name)
                Column(Modifier.weight(1f)) {
                    BasicText(name, style = MvTheme.type.bodyMedium.copy(color = c.ink))
                    val songs = tracks.count { t -> t.by == it }
                    val role = if (owner) stringResource(R.string.collab_owner) else null
                    val count = if (collab != null) stringResource(R.string.library_track_count, songs) else null
                    BasicText(listOfNotNull(role, count).joinToString(" \u2022 "), style = MvTheme.type.caption.copy(color = c.inkMuted))
                }
                if (collab != null && collab.owner == mine && it != mine) {
                    MvPill(
                        text = stringResource(if (ask == it) R.string.collab_tap_again else R.string.collab_remove),
                        onClick = {
                            if (ask == it) {
                                Collabs.kick(collab, it)
                                ask = null
                            } else {
                                ask = it
                            }
                        },
                    )
                }
            }
        }
        if (collab != null) {
            val label = if (collab.owner == mine) R.string.collab_stop else R.string.collab_quit
            MvSheetAction(
                label = stringResource(if (ask == "") R.string.collab_tap_again else label),
                onClick = {
                    if (ask == "") {
                        Collabs.leave(collab)
                        onDone()
                    } else {
                        ask = ""
                    }
                },
            )
        }
    }
}

@Composable
internal fun InviteSheet(playlistId: String, name: String, tracks: List<Track>) {
    val c = MvTheme.colors
    val context = LocalContext.current
    val app = context.applicationContext as AurelyApp
    val links by Friends.links.collectAsState()
    val collab = rememberCollab(playlistId)
    var sent by remember { mutableStateOf(emptySet<String>()) }
    // Playlist yang baru dibuat belum punya kode, jadi tidak perlu dibaca dari server.
    fun withRef(use: (String) -> Unit): Boolean {
        val fresh = collab == null
        val id = Mirror.ensure(app, playlistId, name) ?: return false
        if (fresh) use(id) else Collabs.refFor(id, use)
        return true
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(MvTheme.shapes.card).background(c.veil(0.08f)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(name, style = MvTheme.type.sectionTitle.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(stringResource(R.string.collab_by, Friends.myName()), style = MvTheme.type.caption.copy(color = c.inkMuted))
            tracks.take(4).forEach {
                BasicText("${it.title} \u00B7 ${it.artistText}", style = MvTheme.type.caption.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        BasicText(stringResource(R.string.collab_invite_hint), style = MvTheme.type.caption.copy(color = c.inkMuted))
        if (links.none { it.accepted }) {
            BasicText(stringResource(R.string.collab_no_friends), style = MvTheme.type.body.copy(color = c.inkMuted))
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            links.filter { it.accepted && !it.chatOff && it.fid !in collab?.members.orEmpty() }.forEach { friend ->
                Column(
                    Modifier.width(72.dp).clickable(enabled = friend.fid !in sent) {
                        if (withRef { Friends.sendCollab(friend, it, name) }) sent = sent + friend.fid
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ProfileAvatar(photoUrl = friend.photo?.ifEmpty { null }, name = friend.name, size = 48.dp, description = friend.name)
                    BasicText(
                        if (friend.fid in sent) stringResource(R.string.collab_sent) else friend.name,
                        style = MvTheme.type.caption.copy(color = c.inkMuted),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MvPill(
                text = stringResource(R.string.collab_copy_link),
                onClick = {
                    withRef { ref ->
                        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(name, Collabs.LINK_BASE + ref))
                    }
                },
            )
            MvPill(
                text = stringResource(R.string.collab_share_link),
                onClick = {
                    withRef { ref ->
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Collabs.LINK_BASE + ref)
                        context.startActivity(Intent.createChooser(send, null))
                    }
                },
            )
        }
    }
}

@Composable
internal fun CollabHistorySheet(collabId: String) {
    val c = MvTheme.colors
    val plays by Collabs.plays.collectAsState()
    val current by Collabs.open.collectAsState()
    DisposableEffect(collabId) {
        Collabs.show(collabId)
        onDispose { Collabs.close() }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (plays.isEmpty()) {
            BasicText(stringResource(R.string.collab_history_empty), style = MvTheme.type.body.copy(color = c.inkMuted))
        }
        plays.forEach {
            Column {
                BasicText(it.title, style = MvTheme.type.body.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(
                    "${current?.names?.get(it.by).orEmpty()} \u00B7 ${DateFormat.format("d MMM HH:mm", it.atMs)}",
                    style = MvTheme.type.caption.copy(color = c.inkMuted),
                )
            }
        }
    }
}
