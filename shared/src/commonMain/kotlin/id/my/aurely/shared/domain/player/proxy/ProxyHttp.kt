package id.my.aurely.shared.domain.player.proxy

data class ProxyRange(
    val start: Long,
    val end: Long?,
)

data class ProxyRequestLine(
    val method: String,
    val token: String,
)

data class ProxyHead(
    val status: Int,
    val reason: String,
    val headers: List<String>,
) {
    fun toWire(): String =
        buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
            for (h in headers) append(h).append("\r\n")
            append("Connection: close\r\n\r\n")
        }
}

sealed interface ProxyPlan {
    data class Passthrough(
        val contentType: String,
    ) : ProxyPlan

    data class NotSatisfiable(
        val total: Long,
    ) : ProxyPlan

    data class Ranged(
        val partial: Boolean,
        val start: Long,
        val endFinal: Long,
        val total: Long,
        val contentType: String,
    ) : ProxyPlan {
        val length: Long get() = endFinal - start + 1
    }
}

object ProxyHttp {
    const val CHUNK_BYTES: Long = 1024L * 1024L
    const val PATH_PREFIX: String = "/s/"
    const val DEFAULT_CONTENT_TYPE: String = "audio/mp4"

    private val RANGE = Regex("bytes=(\\d*)-(\\d*)")
    private val CONTENT_RANGE = Regex("bytes\\s+(\\d+)-(\\d+)/(\\d+)")

    fun parseRange(header: String?): ProxyRange? {
        val m = RANGE.find(header ?: return null) ?: return null
        val startText = m.groupValues[1]
        if (startText.isEmpty()) return null
        val start = startText.toLongOrNull() ?: return null
        val endText = m.groupValues[2]
        val end = if (endText.isEmpty()) null else endText.toLongOrNull() ?: return null
        return ProxyRange(start, end)
    }

    fun parseRequestLine(line: String): ProxyRequestLine? {
        val parts = line.split(" ")
        if (parts.size < 2 || !parts[1].startsWith(PATH_PREFIX)) return null
        return ProxyRequestLine(parts[0], parts[1].substring(PATH_PREFIX.length))
    }

    fun firstChunkEnd(
        start: Long,
        end: Long?,
    ): Long {
        val chunkEnd = if (start > Long.MAX_VALUE - CHUNK_BYTES) Long.MAX_VALUE else start + CHUNK_BYTES - 1
        return if (end != null && end >= 0) minOf(end, chunkEnd) else chunkEnd
    }

    fun totalLength(
        status: Int,
        contentRange: String?,
        contentLength: Long,
    ): Long =
        if (status == 206) {
            CONTENT_RANGE.find(contentRange.orEmpty())?.groupValues?.get(3)?.toLongOrNull() ?: -1L
        } else {
            contentLength
        }

    fun plan(
        total: Long,
        range: ProxyRange?,
        contentType: String,
    ): ProxyPlan {
        if (total <= 0) return ProxyPlan.Passthrough(contentType)
        val start = range?.start ?: 0L
        val end = range?.end
        val endFinal = if (end != null && end >= 0) minOf(end, total - 1) else total - 1
        if (start > endFinal) return ProxyPlan.NotSatisfiable(total)
        return ProxyPlan.Ranged(range != null, start, endFinal, total, contentType)
    }

    fun headFor(plan: ProxyPlan): ProxyHead =
        when (plan) {
            is ProxyPlan.Passthrough ->
                ProxyHead(200, "OK", listOf("Content-Type: ${plan.contentType}", "Accept-Ranges: none"))
            is ProxyPlan.NotSatisfiable ->
                ProxyHead(
                    416,
                    "Range Not Satisfiable",
                    listOf("Content-Range: bytes */${plan.total}", "Content-Length: 0"),
                )
            is ProxyPlan.Ranged ->
                if (plan.partial) {
                    ProxyHead(
                        206,
                        "Partial Content",
                        listOf(
                            "Content-Type: ${plan.contentType}",
                            "Accept-Ranges: bytes",
                            "Content-Range: bytes ${plan.start}-${plan.endFinal}/${plan.total}",
                            "Content-Length: ${plan.length}",
                        ),
                    )
                } else {
                    ProxyHead(
                        200,
                        "OK",
                        listOf(
                            "Content-Type: ${plan.contentType}",
                            "Accept-Ranges: bytes",
                            "Content-Length: ${plan.length}",
                        ),
                    )
                }
        }

    fun notFound(): ProxyHead = ProxyHead(404, "Not Found", listOf("Content-Length: 0"))

    fun badGateway(): ProxyHead = ProxyHead(502, "Bad Gateway", listOf("Content-Length: 0"))

    fun upstreamError(code: Int): ProxyHead = ProxyHead(code, "Upstream Error", listOf("Content-Length: 0"))

    fun localUrl(
        port: Int,
        token: String,
    ): String = "http://127.0.0.1:$port$PATH_PREFIX$token"

    fun isProxyable(url: String): Boolean {
        val lower = url.trimStart().lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }
}
