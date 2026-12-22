package id.my.aurely.app.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvSheetAction
import id.my.aurely.app.friends.Friends
import id.my.aurely.app.friends.Mirror
import id.my.aurely.shared.domain.playlist.isLikedPlaylistId

/** Dua cara berbagi playlist: salinan lewat tautan, atau bareng yang tersinkron. */
@Composable
internal fun ShareChoiceSheet(playlistId: String, name: String, onCopy: () -> Unit, onTogether: () -> Unit) {
    val app = LocalContext.current.applicationContext as AurelyApp
    val me by Friends.me.collectAsState()
    Column {
        MvSheetAction(
            label = stringResource(R.string.share_copy),
            hint = stringResource(R.string.share_copy_hint),
            onClick = onCopy,
        )
        if (!isLikedPlaylistId(playlistId)) {
            MvSheetAction(
                label = stringResource(R.string.share_together),
                hint = stringResource(if (me == null) R.string.friends_need_account else R.string.share_together_hint),
                enabled = me != null,
                onClick = {
                    onTogether()
                    Mirror.share(app, playlistId, name)
                },
            )
        }
    }
}
