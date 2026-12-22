package id.my.aurely.app.ui.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.LocalMvOverlays
import id.my.aurely.app.designsystem.MvPill
import id.my.aurely.app.designsystem.MvSheetAction
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.friends.FriendLink
import id.my.aurely.app.friends.Friends
import id.my.aurely.app.ui.image.ProfileAvatar
import id.my.aurely.app.ui.player.PlayerIcons
import id.my.aurely.shared.domain.track.Track

/** Baris "Kirim ke teman" di menu titik tiga lagu. Tidak tampil untuk lagu lokal atau bila belum punya teman. */
@Composable
internal fun SendToFriendAction(track: Track, dismiss: () -> Unit) {
    val links by Friends.links.collectAsState()
    val overlays = LocalMvOverlays.current
    val label = stringResource(R.string.friends_send_to)
    if (links.none { it.accepted } || Friends.encodeTrack(track) == null) return
    MvSheetAction(
        label = label,
        icon = PlayerIcons.Users,
        onClick = {
            dismiss()
            overlays.showSheet(label) { _ -> FriendPicker(stringResource(R.string.together_chat_send)) { Friends.sendTrack(it, track) } }
        },
    )
}

/** Daftar teman dengan satu tombol per orang; sesudah diketuk berubah jadi "Terkirim". */
@Composable
internal fun FriendPicker(action: String, onPick: (FriendLink) -> Unit) {
    val c = MvTheme.colors
    val links by Friends.links.collectAsState()
    var done by remember { mutableStateOf(emptySet<String>()) }
    Column(
        Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        links.filter { it.accepted }.forEach { link ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProfileTap(link.fid, link.name, link.photo) {
                    ProfileAvatar(photoUrl = link.photo, name = link.name, size = 36.dp, description = link.name)
                }
                Box(Modifier.weight(1f)) {
                    BasicText(
                        link.name,
                        style = MvTheme.type.bodyMedium.copy(color = c.ink),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.profileTap(link.fid, link.name, link.photo),
                    )
                }
                val sent = link.pair in done
                MvPill(
                    text = if (sent) stringResource(R.string.friends_sent) else action,
                    onClick = {
                        if (!sent) {
                            done = done + link.pair
                            onPick(link)
                        }
                    },
                )
            }
        }
    }
}
