package id.my.aurely.shared.core.network

interface NetworkStatus {
    fun isOnline(): Boolean
}

object AssumeOnline : NetworkStatus {
    override fun isOnline(): Boolean = true
}
