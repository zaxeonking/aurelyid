package com.musicverse.shared.domain.download.run

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Syarat unduhan di Android (`readConnectionType`, `readCharging`): "seluler" = jaringan aktif bertransport seluler
 * tanpa Wi-Fi/Ethernet; "tidak dicas" = status baterai bukan mengisi/penuh. Yang tidak bisa dibaca (izin tak ada,
 * layanan null, tanpa jaringan aktif) = false, jadi tidak memblokir unduhan (fail-open seperti legacy).
 *
 * Butuh `ACCESS_NETWORK_STATE` (sudah di manifest sejak Fase 9.2). Status baterai dibaca dari siaran lengket
 * `ACTION_BATTERY_CHANGED`, tanpa izin.
 */
class AndroidDownloadConditions(
    context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : DownloadConditionsReader {
    private val app = context.applicationContext

    override suspend fun read(): DownloadConditions =
        withContext(io) { DownloadConditions(cellular = isCellular(), unplugged = isUnplugged()) }

    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    private fun isCellular(): Boolean =
        try {
            val manager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = manager?.activeNetwork?.let { manager.getNetworkCapabilities(it) }
            caps != null &&
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } catch (e: RuntimeException) {
            false
        }

    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    private fun isUnplugged(): Boolean =
        try {
            val status =
                app
                    .registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    ?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            status != null &&
                status != -1 &&
                status != BatteryManager.BATTERY_STATUS_CHARGING &&
                status != BatteryManager.BATTERY_STATUS_FULL
        } catch (e: RuntimeException) {
            false
        }
}
