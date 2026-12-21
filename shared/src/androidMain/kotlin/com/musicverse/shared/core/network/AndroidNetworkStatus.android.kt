package com.musicverse.shared.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * [NetworkStatus] Android: padanan `NetWatch.attach` + `NetWatch.isOnline` legacy (`NetWatch.java`).
 * Butuh izin `ACCESS_NETWORK_STATE` di manifest aplikasi (ditambahkan di `androidApp`). Tanpa izin,
 * `activeNetwork` melempar `SecurityException` dan [ProbedNetworkStatus] menjawab `true` (fail-open).
 *
 * Aturan baca (sama dengan legacy): `ConnectivityManager` tidak tersedia = [NetworkReading.Unknown];
 * tidak ada jaringan aktif atau kemampuannya tidak terbaca = [NetworkReading.Offline]; selain itu
 * [NetworkReading.Online] hanya bila ada `NET_CAPABILITY_INTERNET`. `NET_CAPABILITY_VALIDATED` sengaja tidak
 * dipakai (legacy tidak memakainya; portal captive tetap dihitung online).
 *
 * Tidak ada tes otomatis untuk berkas ini (butuh `ConnectivityManager` nyata atau Robolectric); lihat
 * `docs/migration/09-networking.md` §4c untuk langkah uji manual.
 */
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
