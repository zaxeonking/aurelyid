package id.my.aurely.shared.domain.player.proxy

class ProxySource(
    val url: String,
    val userAgent: String,
    val createdAtMs: Long,
) {
    override fun toString(): String = "ProxySource(userAgent=$userAgent, createdAtMs=$createdAtMs)"
}

class ProxySourceRegistry(
    private val nowMs: () -> Long,
    private val newToken: () -> String,
    private val maxSources: Int = MAX_SOURCES,
    private val staleAfterMs: Long = STALE_AFTER_MS,
) {
    private val sources = LinkedHashMap<String, ProxySource>()

    val size: Int get() = sources.size

    fun register(
        url: String,
        userAgent: String?,
    ): String {
        val ua = userAgent.orEmpty()
        val existing = sources.entries.firstOrNull { it.value.url == url && it.value.userAgent == ua }
        if (existing != null) {
            sources[existing.key] = ProxySource(url, ua, nowMs())
            return existing.key
        }
        if (sources.size >= maxSources) {
            val cutoff = nowMs() - staleAfterMs
            sources.entries.removeAll { it.value.createdAtMs < cutoff }
            if (sources.size >= maxSources) sources.clear()
        }
        val token = newToken()
        sources[token] = ProxySource(url, ua, nowMs())
        return token
    }

    fun find(token: String): ProxySource? = sources[token]

    companion object {
        const val MAX_SOURCES: Int = 200
        const val STALE_AFTER_MS: Long = 30 * 60_000L
    }
}
