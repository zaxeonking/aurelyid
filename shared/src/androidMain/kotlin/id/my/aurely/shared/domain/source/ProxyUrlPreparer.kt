package id.my.aurely.shared.domain.source

import id.my.aurely.shared.domain.player.proxy.LocalStreamProxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ProxyUrlPreparer(
    private val proxy: LocalStreamProxy,
) : PlayableUrlPreparer {
    override suspend fun prepare(stream: StreamSource): String {
        val userAgent = stream.userAgent
        if (userAgent.isNullOrEmpty()) return stream.url
        return withContext(Dispatchers.IO) { proxy.proxyUrl(stream.url, userAgent) } ?: stream.url
    }
}
