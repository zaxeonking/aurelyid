package id.my.aurely.app.ui.friends

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.friends.Presence
import id.my.aurely.app.friends.PresenceState
import kotlinx.coroutines.delay

@Composable
internal fun rememberPresence(fid: String): PresenceState {
    var raw by remember(fid) { mutableStateOf("" to 0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    DisposableEffect(fid) {
        val stop = Presence.watch(fid) { state, at ->
            raw = state to at
            now = System.currentTimeMillis()
        }
        onDispose { stop() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            now = System.currentTimeMillis()
        }
    }
    return Presence.stateOf(raw.first, raw.second, now)
}

@StringRes
internal fun PresenceState.label(): Int =
    when (this) {
        PresenceState.Online -> R.string.presence_online
        PresenceState.Background -> R.string.presence_background
        PresenceState.Offline -> R.string.presence_offline
    }

/** Ikon status di pojok foto: bulat hijau online, bulan sabit latar belakang, cincin abu-abu offline. */
@Composable
internal fun PresenceDot(state: PresenceState, modifier: Modifier = Modifier) {
    val surface = MvTheme.colors.bg
    val text = stringResource(state.label())
    Canvas(modifier.size(17.dp).semantics { contentDescription = text }) {
        // Lingkaran warna latar memisahkan ikon dari foto.
        drawCircle(surface)
        val r = size.minDimension / 2f - 3.dp.toPx()
        when (state) {
            PresenceState.Online -> drawCircle(Color(0xFF23A55A), r)
            PresenceState.Background -> {
                val full = Path().apply { addOval(Rect(center, r)) }
                val bite = Path().apply { addOval(Rect(center + Offset(-r * 0.5f, -r * 0.5f), r * 0.8f)) }
                drawPath(Path.combine(PathOperation.Difference, full, bite), Color(0xFFF0B232))
            }
            PresenceState.Offline -> {
                val width = r * 0.55f
                drawCircle(Color(0xFF80848E), r - width / 2f, style = Stroke(width))
            }
        }
    }
}
