package id.my.aurely.app.ui.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Build
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import id.my.aurely.shared.playerui.AMBIENT_DRIFT_PERIOD_MS
import id.my.aurely.shared.playerui.BatteryReading
import id.my.aurely.shared.playerui.batteryPercent
import id.my.aurely.shared.playerui.formatAmbientClock
import id.my.aurely.shared.playerui.volumeIndexAt
import kotlinx.coroutines.delay
import java.util.Calendar

@Stable
class AmbientClock(val text: String, val driftTick: Long)

private fun readClock(context: Context): AmbientClock {
    val cal = Calendar.getInstance()
    val text = formatAmbientClock(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), DateFormat.is24HourFormat(context))
    return AmbientClock(text, System.currentTimeMillis() / AMBIENT_DRIFT_PERIOD_MS)
}

@Composable
fun rememberAmbientClock(): AmbientClock {
    val context = LocalContext.current
    var clock by remember { mutableStateOf(readClock(context)) }
    LaunchedEffect(context) {
        while (true) {
            clock = readClock(context)
            delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
        }
    }
    return clock
}

private fun readBattery(intent: Intent?): BatteryReading? {
    intent ?: return null
    val percent =
        batteryPercent(
            intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
        ) ?: return null
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
    val full = status == BatteryManager.BATTERY_STATUS_FULL
    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || (full && plugged)
    return BatteryReading(percent = percent, charging = charging, full = full && plugged)
}

@Composable
fun rememberBatteryReading(): BatteryReading? {
    val context = LocalContext.current.applicationContext
    var reading by remember { mutableStateOf<BatteryReading?>(null) }
    DisposableEffect(context) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) {
                    reading = readBattery(intent)
                }
            }
        val sticky =
            runCatching {
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            }.getOrNull()
        reading = readBattery(sticky)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return reading
}

enum class NetKind { Wifi, Cellular, Ethernet, Other, Offline }

data class NetReading(val kind: NetKind, val validated: Boolean)

private val OfflineReading = NetReading(NetKind.Offline, false)

private fun NetworkCapabilities.toReading(): NetReading {
    val kind =
        when {
            hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetKind.Wifi
            hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetKind.Cellular
            hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetKind.Ethernet
            else -> NetKind.Other
        }
    return NetReading(kind, hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
}

private fun readNet(cm: ConnectivityManager?): NetReading {
    cm ?: return OfflineReading
    val network = runCatching { cm.activeNetwork }.getOrNull() ?: return OfflineReading
    val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull() ?: return OfflineReading
    return caps.toReading()
}

@Composable
fun rememberNetReading(): NetReading {
    val context = LocalContext.current.applicationContext
    var net by remember { mutableStateOf(OfflineReading) }
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        net = readNet(cm)
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    net = if (modern) caps.toReading() else readNet(cm)
                }

                override fun onAvailable(network: Network) {
                    if (!modern) net = readNet(cm)
                }

                override fun onLost(network: Network) {
                    net = if (modern) OfflineReading else readNet(cm)
                }
            }
        val registered =
            runCatching {
                if (cm == null) {
                    false
                } else {
                    if (modern) {
                        cm.registerDefaultNetworkCallback(callback)
                    } else {
                        cm.registerNetworkCallback(
                            NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),
                            callback,
                        )
                    }
                    true
                }
            }.getOrDefault(false)
        onDispose { if (registered) runCatching { cm?.unregisterNetworkCallback(callback) } }
    }
    return net
}

@Stable
class SystemVolume(private val audio: AudioManager?) {
    val max: Int = (audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 1).coerceAtLeast(1)
    var index by mutableIntStateOf(readIndex())
        private set

    private var lastNonZero = (max / 2).coerceAtLeast(1)

    private fun readIndex(): Int = runCatching { audio?.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrNull() ?: 0

    fun refresh() {
        index = readIndex().also { if (it > 0) lastNonZero = it }
    }

    fun setFraction(fraction: Float) {
        val target = volumeIndexAt(fraction, max)
        runCatching { audio?.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
        index = readIndex().also { if (it > 0) lastNonZero = it }
    }

    fun toggleMute() {
        setFraction((if (index > 0) 0 else lastNonZero).toFloat() / max)
    }
}

@Composable
fun rememberSystemVolume(): SystemVolume {
    val context = LocalContext.current.applicationContext
    return remember(context) { SystemVolume(context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager) }
}
