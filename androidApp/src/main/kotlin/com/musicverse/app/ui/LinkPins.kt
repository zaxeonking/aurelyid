package com.musicverse.app.ui

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvButton
import com.musicverse.app.designsystem.MvButtonVariant
import com.musicverse.app.designsystem.MvIcons
import com.musicverse.shared.home.PinResult
import com.musicverse.shared.home.PinnedLink
import com.musicverse.shared.home.SPEED_DIAL_MAX_PINS
import com.musicverse.shared.home.SpeedDialLinks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Penyemat playlist/artis/album ke Speed dial Beranda. Kerjanya jalan di scope aplikasi, jadi tetap selesai walau
 * lembar menu/halaman pemanggilnya sudah ditutup.
 */
class LinkPinController(
    private val links: SpeedDialLinks,
    private val scope: CoroutineScope,
) {
    val pinned: StateFlow<List<PinnedLink>> get() = links.links

    fun toggle(
        link: PinnedLink,
        onResult: (PinResult) -> Unit,
    ) {
        scope.launch {
            links.restore()
            onResult(links.toggle(link))
        }
    }
}

/** Dipasang sekali di `AppRoot`; null = tombol sematkan tidak tampil (pratinjau/galeri). */
val LocalLinkPins = staticCompositionLocalOf<LinkPinController?> { null }

/** Status sematan [link] + aksi ganti, atau null bila tidak ada pengontrol. */
class LinkPinState(
    val pinned: Boolean,
    val toggle: () -> Unit,
)

@Composable
fun rememberLinkPin(link: PinnedLink): LinkPinState? {
    val controller = LocalLinkPins.current ?: return null
    val context = LocalContext.current
    val all by controller.pinned.collectAsState()
    val pinnedMsg = stringResource(R.string.notice_speed_dial_pinned)
    val unpinnedMsg = stringResource(R.string.notice_speed_dial_unpinned)
    val fullMsg = stringResource(R.string.notice_speed_dial_full, SPEED_DIAL_MAX_PINS)
    return LinkPinState(all.any { it.key == link.key }) {
        controller.toggle(link) { result ->
            val message =
                when (result) {
                    PinResult.Pinned -> pinnedMsg
                    PinResult.Unpinned -> unpinnedMsg
                    PinResult.Full -> fullMsg
                }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
}

/** Tombol kecil "Sematkan ke Speed dial" / "Lepas dari Speed dial" untuk halaman artis dan album/playlist. */
@Composable
fun PinToSpeedDialButton(
    link: PinnedLink,
    modifier: Modifier = Modifier,
) {
    val state = rememberLinkPin(link) ?: return
    MvButton(
        text = stringResource(if (state.pinned) R.string.menu_speed_dial_unpin else R.string.menu_speed_dial_pin),
        onClick = state.toggle,
        modifier = modifier,
        variant = MvButtonVariant.Secondary,
        leadingIcon = MvIcons.Pin,
    )
}
