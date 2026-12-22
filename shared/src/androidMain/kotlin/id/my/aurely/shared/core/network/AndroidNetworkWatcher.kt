package id.my.aurely.shared.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build

class AndroidNetworkWatcher(
    context: Context,
    private val status: NetworkStatus,
    private val onChange: (Boolean) -> Unit,
) {
    private val manager: ConnectivityManager? =
        try {
            context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        } catch (e: RuntimeException) {
            null
        }
    private var callback: ConnectivityManager.NetworkCallback? = null

    val isStarted: Boolean get() = callback != null

    fun start() {
        val cm = manager ?: return
        if (callback != null) return
        val cb =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    report(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) { true }
                }

                override fun onLost(network: Network) {
                    report(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) { false }
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    capabilities: NetworkCapabilities,
                ) {
                    report(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    }
                }
            }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(cb)
            } else {
                val request =
                    NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
                cm.registerNetworkCallback(request, cb)
            }
            callback = cb
        } catch (e: RuntimeException) {
        }
    }

    fun stop() {
        val cb = callback ?: return
        callback = null
        try {
            manager?.unregisterNetworkCallback(cb)
        } catch (e: IllegalArgumentException) {
        }
    }

    private inline fun report(
        trusted: Boolean,
        value: () -> Boolean,
    ) {
        onChange(if (trusted) value() else status.isOnline())
    }
}
