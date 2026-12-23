package id.my.aurely.app.ui.friends

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import id.my.aurely.app.friends.Friends
import id.my.aurely.app.friends.StoredProfile
import id.my.aurely.app.friends.loadProfile
import id.my.aurely.app.ui.together.ProfileSheet
import kotlinx.coroutines.flow.MutableStateFlow

internal data class ProfileTarget(val fid: String, val name: String, val photo: String?)

internal val profileTarget = MutableStateFlow<ProfileTarget?>(null)

@Composable
internal fun FriendProfileHost() {
    val current by profileTarget.collectAsState()
    val target = current ?: return
    val screen by Friends.screen.collectAsState()
    val openedOn = remember(target) { Friends.screen.value }
    LaunchedEffect(screen) { if (screen != openedOn) profileTarget.value = null }
    DisposableEffect(Unit) { onDispose { profileTarget.value = null } }
    key(target.fid) { FriendProfileSheet(target) }
}

@Composable
private fun FriendProfileSheet(target: ProfileTarget) {
    var stored by remember { mutableStateOf<StoredProfile?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        Friends.publicUsername(target.fid) { username = it }
        loadProfile(target.fid) {
            stored = it
            loaded = true
        }
    }
    val profile = stored?.profile?.copy(handle = username)
    val name = profile?.name?.ifBlank { null } ?: target.name
    val photo = profile?.avatar ?: target.photo
    ProfileSheet(
        fid = target.fid,
        name = name,
        photoUrl = photo,
        localUri = null,
        face = null,
        profile = profile,
        loading = !loaded,
        canBlock = false,
        onBlock = {},
        onEdit = null,
        onDismiss = { profileTarget.value = null },
        friendAction = { FriendAction(fid = target.fid, name = name, photo = photo, onBlocked = { profileTarget.value = null }) },
    )
}

@Composable
internal fun ProfileTap(fid: String, name: String, photo: String?, content: @Composable () -> Unit) {
    Box(Modifier.clip(CircleShape).clickable { profileTarget.value = ProfileTarget(fid, name, photo) }) { content() }
}

@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.profileTap(fid: String, name: String, photo: String?, onLongClick: (() -> Unit)? = null): Modifier =
    combinedClickable(onClick = { profileTarget.value = ProfileTarget(fid, name, photo) }, onLongClick = onLongClick)
