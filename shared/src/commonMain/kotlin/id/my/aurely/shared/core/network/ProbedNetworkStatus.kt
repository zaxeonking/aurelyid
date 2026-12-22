package id.my.aurely.shared.core.network

enum class NetworkReading {
    Online,
    Offline,
    Unknown,
}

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
