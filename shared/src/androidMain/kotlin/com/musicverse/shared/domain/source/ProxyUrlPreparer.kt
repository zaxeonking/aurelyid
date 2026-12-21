package com.musicverse.shared.domain.source

import com.musicverse.shared.domain.player.proxy.LocalStreamProxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [PlayableUrlPreparer] lewat [LocalStreamProxy] (padanan `toPlayableUrl` + `proxyRemoteUrl` legacy): stream yang
 * meminta User-Agent disalurkan lewat proxy lokal, karena pembaca durasi dan pemutar tidak bisa mengirimnya sendiri
 * (dan proxy menyambung ulang koneksi yang putus). Tanpa User-Agent, atau proxy tidak tersedia = URL asli.
 */
class ProxyUrlPreparer(
    private val proxy: LocalStreamProxy,
) : PlayableUrlPreparer {
    override suspend fun prepare(stream: StreamSource): String {
        val userAgent = stream.userAgent
        if (userAgent.isNullOrEmpty()) return stream.url
        // Menyalakan server lokal (bind soket) tidak boleh di thread utama.
        return withContext(Dispatchers.IO) { proxy.proxyUrl(stream.url, userAgent) } ?: stream.url
    }
}
