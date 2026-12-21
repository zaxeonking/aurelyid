package com.musicverse.shared.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build

/**
 * Pengawas perubahan jaringan (Fase 12, irisan 12.6): mengirim `onChange(online)` saat status daring berubah, untuk
 * `SystemEvent.NetworkChanged` (mesin Fase 11 menunggu jaringan lalu me-resolve/memuat ulang). Pelengkap
 * [androidNetworkStatus] yang hanya polling. Butuh `ACCESS_NETWORK_STATE` (sudah ada di manifest).
 *
 * PERHATIAN: callback datang di thread `ConnectivityThread`, BUKAN thread utama; pemanggil mengalihkan ke dispatcher
 * coordinator dan menyaring duplikat ([DistinctOnline]).
 *
 * - API 24+: `registerDefaultNetworkCallback` (jaringan bawaan): `onAvailable` = daring, `onLost` = luring (tidak ada
 *   jaringan bawaan; bila ada pengganti, `onAvailable` menyusul), `onCapabilitiesChanged` = ada/tidaknya INTERNET.
 * - API 23 (minSdk): `registerNetworkCallback` dengan syarat INTERNET; callback hanya memicu pembacaan ulang
 *   [status] (`activeNetwork` saat `onLost` mungkin belum diperbarui **[I]**; belum diuji).
 * Tanpa `ConnectivityManager` atau pendaftaran gagal (izin hilang) = diam (fail-open, seperti [androidNetworkStatus]).
 */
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
            // izin hilang / batas callback sistem: tanpa pengawas (status polling tetap jalan)
        }
    }

    fun stop() {
        val cb = callback ?: return
        callback = null
        try {
            manager?.unregisterNetworkCallback(cb)
        } catch (e: IllegalArgumentException) {
            // sudah terlepas
        }
    }

    /** [trusted] (API 24+) = nilai dari callback dipercaya; selain itu baca ulang [status]. */
    private inline fun report(
        trusted: Boolean,
        value: () -> Boolean,
    ) {
        onChange(if (trusted) value() else status.isOnline())
    }
}
