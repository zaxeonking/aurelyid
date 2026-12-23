package id.my.aurely.app.ui.friends

import id.my.aurely.app.designsystem.StreakLabel
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvPill
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.friends.CollabList
import id.my.aurely.app.friends.Collabs
import id.my.aurely.app.friends.Friends
import id.my.aurely.app.friends.restoreLeft
import id.my.aurely.app.friends.shownStreak
import id.my.aurely.app.friends.streakDay
import id.my.aurely.app.ui.image.ProfileAvatar

@Composable
internal fun ColumnScope.CollabDetail(id: String) {
    val c = MvTheme.colors
    val current by Collabs.open.collectAsState()
    val me by Friends.me.collectAsState()
    DisposableEffect(id, me) {
        Collabs.show(id)
        onDispose { Collabs.close() }
    }
    val list = current?.takeIf { it.id == id }
    val pad = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
    if (me == null || list == null) {
        BasicText(stringResource(if (me == null) R.string.friends_need_account else R.string.friends_searching), style = MvTheme.type.body.copy(color = c.inkMuted), modifier = pad)
        return
    }
    if (me !in list.members) Invitation(list) else Inside(list, me.orEmpty())
}

@Composable
private fun Invitation(list: CollabList) {
    val c = MvTheme.colors
    val links by Friends.links.collectAsState()
    val link = links.firstOrNull { it.fid == list.owner }
    val owner = list.names[list.owner].orEmpty()
    val expired by Collabs.expired.collectAsState()
    Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText(stringResource(R.string.collab_invited, owner, list.name), style = MvTheme.type.body.copy(color = c.ink))
        if (expired == list.id) BasicText(stringResource(R.string.collab_link_expired), style = MvTheme.type.caption.copy(color = c.danger))
        when {
            list.members.size >= Collabs.MAX_MEMBERS -> BasicText(stringResource(R.string.collab_full), style = MvTheme.type.caption.copy(color = c.inkMuted))
            link?.accepted == true -> MvPill(text = stringResource(R.string.friends_join), onClick = { Collabs.join(list) })
            link?.incoming == true -> MvPill(text = stringResource(R.string.friends_accept), onClick = { Friends.accept(link) })
            link != null -> BasicText(stringResource(R.string.collab_wait), style = MvTheme.type.caption.copy(color = c.inkMuted))
            else -> {
                BasicText(stringResource(R.string.collab_need_friend), style = MvTheme.type.caption.copy(color = c.inkMuted))
                MvPill(text = stringResource(R.string.friends_add), onClick = { Friends.request(list.owner, owner, list.photos[list.owner]) })
            }
        }
    }
}

@Composable
private fun ColumnScope.Inside(list: CollabList, mine: String) {
    val c = MvTheme.colors
    val context = LocalContext.current
    val tracks by Collabs.tracks.collectAsState()
    val plays by Collabs.plays.collectAsState()
    val links by Friends.links.collectAsState()
    var history by remember { mutableStateOf(false) }
    var inviting by remember { mutableStateOf(false) }
    var noSong by remember { mutableStateOf(false) }
    var resetAsk by remember { mutableStateOf(false) }
    var resetDone by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf(false) }
    var kickAsk by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            list.members.forEach {
                val photo = list.photos[it]?.ifEmpty { null }
                val name = list.names[it].orEmpty()
                ProfileTap(it, name, photo) { ProfileAvatar(photoUrl = photo, name = name, size = 32.dp, description = name) }
            }
            val fire = shownStreak(list.streak, list.streakDay)
            if (fire > 0) StreakLabel(fire, MvTheme.type.bodyMedium.copy(color = c.ink), modifier = Modifier.padding(start = 8.dp), dim = list.streakDay < streakDay())
        }
        val left = restoreLeft(list.streak, list.streakDay, list.restoreUsed)
        if (left > 0) MvPill(text = stringResource(R.string.streak_restore, list.streak.toInt(), left.toInt()), onClick = { Collabs.restore(list.id) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MvPill(text = stringResource(R.string.collab_play_all), onClick = { Collabs.playFrom(0) })
            MvPill(text = stringResource(R.string.collab_add), onClick = { noSong = !Collabs.addCurrent(list) })
            MvPill(text = stringResource(R.string.collab_invite), onClick = { inviting = !inviting })
        }
        if (noSong) BasicText(stringResource(R.string.friends_no_song), style = MvTheme.type.caption.copy(color = c.inkMuted))
        if (inviting) {
            MvPill(
                text = stringResource(R.string.collab_share_link),
                onClick = {
                    Collabs.refFor(list.id) { ref ->
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Collabs.LINK_BASE + ref)
                        context.startActivity(Intent.createChooser(send, null))
                    }
                },
            )
            links.filter { it.accepted && !it.chatOff && it.fid !in list.members }.take(5).forEach { friend ->
                MvPill(text = stringResource(R.string.collab_send_to, friend.name), onClick = { Collabs.refFor(list.id) { Friends.sendCollab(friend, it, list.name) }; inviting = false })
            }
            if (list.owner == mine) {
                MvPill(
                    text = stringResource(if (resetAsk) R.string.collab_reset_confirm else R.string.collab_reset_link),
                    onClick = {
                        if (resetAsk) {
                            resetAsk = false
                            Collabs.resetLink(list.id) { resetDone = true }
                        } else {
                            resetAsk = true
                            resetDone = false
                        }
                    },
                )
                if (resetDone) BasicText(stringResource(R.string.collab_reset_done), style = MvTheme.type.caption.copy(color = c.inkMuted))
            }
        }
        if (list.owner == mine && list.members.size > 1) {
            MvPill(text = stringResource(R.string.collab_members), onClick = { managing = !managing; kickAsk = null })
            if (managing) {
                list.members.filter { it != list.owner }.forEach { fid ->
                    val name = list.names[fid].orEmpty()
                    MvPill(
                        text = stringResource(if (kickAsk == fid) R.string.collab_kick_confirm else R.string.collab_kick, name),
                        onClick = {
                            if (kickAsk == fid) {
                                Collabs.kick(list, fid)
                                kickAsk = null
                            } else {
                                kickAsk = fid
                            }
                        },
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to R.string.collab_songs, true to R.string.collab_history).forEach { (value, label) ->
                MvPill(text = stringResource(label), onClick = { history = value }, container = if (history == value) c.accent.copy(alpha = 0.3f) else c.card)
            }
        }
    }
    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (history) {
            items(plays, key = { it.id }) { play ->
                Column {
                    BasicText(play.title, style = MvTheme.type.body.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(
                        "${list.names[play.by].orEmpty()} · ${DateFormat.format("d MMM HH:mm", play.atMs)}",
                        style = MvTheme.type.caption.copy(color = c.inkMuted),
                        modifier = Modifier.profileTap(play.by, list.names[play.by].orEmpty(), list.photos[play.by]?.ifEmpty { null }),
                    )
                }
            }
        } else {
            itemsIndexed(tracks, key = { _, t -> t.key }) { index, item ->
                Row(
                    Modifier.fillMaxWidth().clip(MvTheme.shapes.card).background(c.veil(0.08f)).clickable { Collabs.playFrom(index) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val byName = list.names[item.by] ?: "?"
                    val byPhoto = list.photos[item.by]?.ifEmpty { null }
                    ProfileTap(item.by, byName, byPhoto) { ProfileAvatar(photoUrl = byPhoto, name = byName, size = 28.dp, description = byName) }
                    Column(Modifier.weight(1f)) {
                        BasicText(item.track.title, style = MvTheme.type.bodyMedium.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        BasicText(item.track.artistText, style = MvTheme.type.caption.copy(color = c.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (item.by == mine || list.owner == mine) MvPill(text = stringResource(R.string.friends_remove), onClick = { Collabs.removeTrack(list, item.key) })
                }
            }
            item {
                MvPill(
                    text = stringResource(if (list.owner == mine) R.string.collab_delete else R.string.collab_leave),
                    onClick = { Collabs.leave(list); Friends.screen.value = "" },
                )
            }
        }
    }
}
