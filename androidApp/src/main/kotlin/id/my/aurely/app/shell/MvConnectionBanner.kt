package id.my.aurely.app.shell

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import id.my.aurely.app.R
import id.my.aurely.app.designsystem.MvSurfaceRole
import id.my.aurely.app.designsystem.Bloub
import id.my.aurely.app.designsystem.BloubMood
import id.my.aurely.app.designsystem.MvTheme
import id.my.aurely.app.designsystem.mvSurface
import id.my.aurely.shared.domain.player.proxy.PlaybackBandwidthMeter
import kotlinx.coroutines.delay

enum class ConnState { Online, Offline, Weak }

private const val OFFLINE_DEBOUNCE_MS = 1_500L

private const val WEAK_AFTER_MS = 7_000L

@Composable
fun rememberConnectionState(loading: Boolean): State<ConnState> {
    val context = LocalContext.current
    val online = remember { mutableStateOf(true) }
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) return@DisposableEffect onDispose { }
        fun valid(caps: NetworkCapabilities?): Boolean =
            caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        try {
            online.value = valid(cm.activeNetwork?.let { cm.getNetworkCapabilities(it) })
        } catch (e: RuntimeException) {
            online.value = true
        }
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onLost(network: Network) {
                    online.value = false
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    online.value = valid(caps)
                }
            }
        val registered =
            try {
                cm.registerDefaultNetworkCallback(callback)
                true
            } catch (e: RuntimeException) {
                false
            }
        onDispose {
            if (registered) {
                try {
                    cm.unregisterNetworkCallback(callback)
                } catch (e: RuntimeException) {
                }
            }
        }
    }
    var showOffline by remember { mutableStateOf(false) }
    LaunchedEffect(online.value) {
        if (online.value) {
            showOffline = false
        } else {
            delay(OFFLINE_DEBOUNCE_MS)
            showOffline = true
        }
    }
    var weak by remember { mutableStateOf(false) }
    LaunchedEffect(loading, showOffline) {
        if (loading && !showOffline) {
            delay(WEAK_AFTER_MS)
            weak = true
        } else {
            weak = false
        }
    }
    var slowNet by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        var streak = 0
        while (true) {
            delay(1_000L)
            streak = if (PlaybackBandwidthMeter.isWeak()) streak + 1 else 0
            slowNet = streak >= 3
        }
    }
    return remember {
        derivedStateOf {
            when {
                showOffline -> ConnState.Offline
                weak || slowNet -> ConnState.Weak
                else -> ConnState.Online
            }
        }
    }
}

@Composable
fun MvConnectionBanner(state: ConnState, modifier: Modifier = Modifier) {
    val c = MvTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val text = stringResource(if (state == ConnState.Offline) R.string.net_offline else R.string.net_weak)
    Row(
        modifier
            .widthIn(max = 448.dp)
            .fillMaxWidth()
            .mvSurface(MvSurfaceRole.Raised, shape)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Bloub(
            mood = if (state == ConnState.Offline) BloubMood.Alert else BloubMood.Idle,
            size = 20.dp,
            body = c.coral,
            eye = c.card,
        )
        BasicText(
            text = text,
            style = MvTheme.type.caption.copy(color = c.ink, textAlign = TextAlign.Center),
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Stable
class BannerSlotState {
    val progress = Animatable(0f)
    var inLayout by mutableStateOf(false)
    var heightPx by mutableIntStateOf(0)

    fun visualPx(): Float = if (inLayout) heightPx * progress.value.coerceIn(0f, 1f) else 0f

    fun compensationPx(): Float = if (inLayout) heightPx * (1f - progress.value.coerceIn(0f, 1f)) else 0f
}

@Composable
fun MvConnectionBannerSlot(connState: State<ConnState>, slot: BannerSlotState) {
    val motion = MvTheme.motion
    val current = connState.value
    val bad = current != ConnState.Online
    var lastBad by remember { mutableStateOf(ConnState.Offline) }
    if (bad) lastBad = current
    LaunchedEffect(bad) {
        if (bad) {
            slot.inLayout = true
            slot.progress.animateTo(1f, if (motion.reduce) snap() else motion.spatialFast())
        } else {
            slot.progress.animateTo(0f, if (motion.reduce) snap() else motion.spatialFast())
            slot.inLayout = false
        }
    }
    if (slot.inLayout) {
        Box(
            Modifier
                .onSizeChanged { slot.heightPx = it.height }
                .padding(bottom = 8.dp)
                .graphicsLayer {
                    val p = slot.progress.value.coerceIn(0f, 1f)
                    alpha = p
                    translationY = (1f - p) * size.height * 0.5f
                },
        ) {
            MvConnectionBanner(lastBad)
        }
    }
}
