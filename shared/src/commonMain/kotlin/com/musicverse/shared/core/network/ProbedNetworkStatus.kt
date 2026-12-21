package com.musicverse.shared.core.network

/** Hasil satu pembacaan jaringan platform. [Unknown] = platform tidak bisa menjawab (bukan "offline"). */
enum class NetworkReading {
    Online,
    Offline,
    Unknown,
}

/**
 * [NetworkStatus] di atas satu fungsi pembaca milik platform. Seluruh aturan fail-open legacy (`NetWatch.isOnline`)
 * ada di sini supaya bisa dites di `commonTest`; pembaca platform (Android: `ConnectivityManager`) hanya menjawab
 * [NetworkReading] dan tidak memutuskan apa pun:
 * - [NetworkReading.Offline] = `false`; [NetworkReading.Online] dan [NetworkReading.Unknown] = `true`;
 * - pembaca melempar `RuntimeException` (mis. `SecurityException` karena izin hilang) = `true`, sama dengan legacy
 *   (`catch (RuntimeException) { return true; }`). Error non-RuntimeException (`Error`) sengaja tidak ditelan.
 */
class ProbedNetworkStatus(
    private val read: () -> NetworkReading,
) : NetworkStatus {
    override fun isOnline(): Boolean =
        try {
            read() != NetworkReading.Offline
        } catch (e: RuntimeException) {
            true
        }
}
