package id.my.aurely.app.ui.together

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import id.my.aurely.app.AurelyApp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvSheetAction
import id.my.aurely.app.ui.player.PlayerIcons
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.together.TogetherRole
import id.my.aurely.shared.together.TogetherStatus

@Composable
fun TogetherSuggestAction(
    tracks: List<Track>,
    label: String?,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val model = (context.applicationContext as AurelyApp).togetherModel
    val status by model.status.collectAsState()
    val role = (status as? TogetherStatus.InRoom)?.role
    if (tracks.isEmpty()) return
    if (role == TogetherRole.Host) {
        if (tracks.size < 2) return
        val noneText = stringResource(R.string.together_host_add_none)
        MvSheetAction(
            label = stringResource(R.string.together_host_add_playlist),
            hint = stringResource(R.string.together_host_add_playlist_hint),
            icon = PlayerIcons.Users,
            onClick = {
                val added = model.addToRoomQueue(tracks)
                val text = if (added > 0) context.getString(R.string.together_host_added_many, added) else noneText
                Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                dismiss()
            },
        )
        return
    }
    val asGuest = role == TogetherRole.Guest
    if (!asGuest) return
    val requestsAllowed by model.guestRequestsAllowed.collectAsState()
    if (!requestsAllowed) return
    val many = tracks.size > 1
    val failedText = stringResource(R.string.together_suggest_failed)
    val sentOne = stringResource(R.string.together_suggest_sent)
    MvSheetAction(
        label = stringResource(if (many) R.string.together_suggest_playlist else R.string.together_suggest),
        hint = stringResource(if (many) R.string.together_suggest_playlist_hint else R.string.together_suggest_hint),
        icon = PlayerIcons.Users,
        onClick = {
            val text =
                if (many) {
                    val sent = model.suggestMany(tracks, label)
                    if (sent > 0) context.getString(R.string.together_suggest_sent_many, sent) else failedText
                } else {
                    if (model.suggest(tracks.first())) sentOne else failedText
                }
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            dismiss()
        },
    )
}
