package com.musicverse.app.ui.player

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
import com.musicverse.shared.playerui.AMBIENT_DRIFT_PERIOD_MS
import com.musicverse.shared.playerui.BatteryReading
import com.musicverse.shared.playerui.batteryPercent
import com.musicverse.shared.playerui.formatAmbientClock
import com.musicverse.shared.playerui.volumeIndexAt
import kotlinx.coroutines.delay
import java.util.Calendar

/*
 * Pembaca status perangkat untuk mode ambient. Semuanya hidup HANYA selama layar ambient tersusun: penerima/callback
 * didaftarkan di DisposableEffect dan dilepas saat layar ditutup, jadi tidak ada pembaca yang tertinggal di latar.
 * ACCESS_NETWORK_STATE sudah ada di manifest; ACTION_BATTERY_CHANGED dan AudioManager tidak butuh izin.
 */

// ---------------------------------------------------------------------------------------------------------------
// Jam
// ---------------------------------------------------------------------------------------------------------------

@Stable
class AmbientClock(val text: String, val driftTick: Long)

private fun readClock(context: Context): AmbientClock {
    val cal = Calendar.getInstance()
    val text = formatAmbientClock(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), DateFormat.is24HourFormat(context))
    return AmbientClock(text, System.currentTimeMillis() / AMBIENT_DRIFT_PERIOD_MS)
}

/** Jam layar (ikut format 12/24 jam sistem). Diperbarui tepat saat pergantian menit, bukan dengan polling rapat. */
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

// ---------------------------------------------------------------------------------------------------------------
// Baterai
// ---------------------------------------------------------------------------------------------------------------

private fun readBattery(intent: Intent?): BatteryReading? {
    intent ?: return null
    val percent =
        batteryPercent(
            intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
        ) ?: return null
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
    val full = status == BatteryManager.BATTERY_STATUS_FULL
    // Mengisi = status CHARGING, atau penuh tapi masih tercolok (EXTRA_PLUGGED != 0).
    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || (full && plugged)
    return BatteryReading(percent = percent, charging = charging, full = full && plugged)
}

/**
 * Baterai real-time: `ACTION_BATTERY_CHANGED` itu sticky, jadi nilai awal langsung ada dan tiap perubahan level/colok
 * dicabut-pasang datang lewat penerima. `null` = level tidak diketahui (baterai disembunyikan).
 */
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
        // Siaran sistem: RECEIVER_NOT_EXPORTED aman (hanya membatasi aplikasi lain). Nilai kembalian = intent sticky saat ini.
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

// ---------------------------------------------------------------------------------------------------------------
// Jaringan
// ---------------------------------------------------------------------------------------------------------------

enum class NetKind { Wifi, Cellular, Ethernet, Other, Offline }

/** [validated] false = tersambung tapi sistem menilai belum ada internet (portal tawanan / sinyal lemah): ikon diredupkan. */
data class NetReading(val kind: NetKind, val validated: Boolean)

private val OfflineReading = NetReading(NetKind.Offline, false)

private fun NetworkCapabilities.toReading(): NetReading {
    val kind =
        when {
            hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetKind.Wifi
            hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetKind.Cellular
            hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetKind.Ethernet
            else -> NetKind.Other // mis. VPN tanpa transport dasar
        }
    return NetReading(kind, hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
}

private fun readNet(cm: ConnectivityManager?): NetReading {
    cm ?: return OfflineReading
    val network = runCatching { cm.activeNetwork }.getOrNull() ?: return OfflineReading
    val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull() ?: return OfflineReading
    return caps.toReading()
}

/**
 * Jenis jaringan aktif (Wi-Fi / data seluler / ...), real-time lewat callback jaringan bawaan sistem. API 24+ memakai
 * `registerDefaultNetworkCallback` (onLost = tak ada jaringan bawaan lagi); API 23 membaca ulang `activeNetwork` di tiap
 * kejadian karena callback-nya tidak membedakan jaringan bawaan.
 */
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

// ---------------------------------------------------------------------------------------------------------------
// Volume sistem
// ---------------------------------------------------------------------------------------------------------------

/**
 * Volume media sistem (`STREAM_MUSIC`): sama dengan tombol fisik dan panel volume HP, bukan gain internal mesin
 * (`EngineGain` dipakai ducking/sleep timer dan tidak boleh ditimpa dari UI). [index] mengikuti perubahan dari luar
 * (tombol fisik) lewat [refresh], dipanggil berkala oleh layar selama tidak sedang digeser.
 */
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

    /** [fraction] 0..1 dari geseran; flag 0 = tanpa panel volume sistem (layar ini punya penggesernya sendiri). */
    fun setFraction(fraction: Float) {
        val target = volumeIndexAt(fraction, max)
        runCatching { audio?.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
        index = readIndex().also { if (it > 0) lastNonZero = it }
    }

    /** Ketuk ikon speaker: bisukan, atau kembalikan ke volume terakhir yang bersuara. */
    fun toggleMute() {
        setFraction((if (index > 0) 0 else lastNonZero).toFloat() / max)
    }
}

@Composable
fun rememberSystemVolume(): SystemVolume {
    val context = LocalContext.current.applicationContext
    return remember(context) { SystemVolume(context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager) }
}
