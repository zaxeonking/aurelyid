package id.my.aurely.shared.domain.download.run

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
