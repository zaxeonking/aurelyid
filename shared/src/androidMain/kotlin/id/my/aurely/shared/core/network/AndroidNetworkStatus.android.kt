package id.my.aurely.shared.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

fun androidNetworkStatus(context: Context): NetworkStatus {
    val manager = connectivityManagerOrNull(context)
    return ProbedNetworkStatus { readNetwork(manager) }
}

private fun connectivityManagerOrNull(context: Context): ConnectivityManager? =
    try {
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    } catch (e: RuntimeException) {
        null
    }

private fun readNetwork(manager: ConnectivityManager?): NetworkReading {
    if (manager == null) return NetworkReading.Unknown
    val network = manager.activeNetwork ?: return NetworkReading.Offline
    val capabilities = manager.getNetworkCapabilities(network) ?: return NetworkReading.Offline
    return if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
        NetworkReading.Online
    } else {
        NetworkReading.Offline
    }
}
