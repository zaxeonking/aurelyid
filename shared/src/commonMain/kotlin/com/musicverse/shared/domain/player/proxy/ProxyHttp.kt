package com.musicverse.shared.domain.player.proxy

/** Rentang byte yang diminta pemutar. [end] null = sampai ujung berkas. */
data class ProxyRange(
    val start: Long,
    val end: Long?,
)

/** Baris permintaan `METODE /s/<token> ...` yang sudah diurai. */
data class ProxyRequestLine(
    val method: String,
    val token: String,
)

/** Kepala respons proxy ke pemutar; [toWire] = teks HTTP/1.1 siap tulis (ISO-8859-1). */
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

/** Keputusan bentuk respons setelah potongan pertama sumber terbuka. */
sealed interface ProxyPlan {
    /** Panjang sumber tak diketahui: salurkan apa adanya, tanpa seek dan tanpa sambung-ulang. */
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

/**
 * Logika HTTP murni proxy lokal (Fase 12, irisan 12.3b). Padanan bagian `StreamProxy.java` legacy 0.5.54.7 **[K]**
 * yang tidak menyentuh soket. Beda yang disengaja: header CORS dibuang (dulu untuk Web Audio di WebView; ExoPlayer
 * tidak butuh); `Range` yang tak bisa diurai (angka melebihi Long) dianggap tanpa Range, bukan memutus koneksi.
 */
object ProxyHttp {
    /** Potongan maksimum per permintaan ke sumber (sumber tertentu menolak Range tak terbatas) **[K]**. */
    const val CHUNK_BYTES: Long = 1024L * 1024L
    const val PATH_PREFIX: String = "/s/"
    const val DEFAULT_CONTENT_TYPE: String = "audio/mp4"

    private val RANGE = Regex("bytes=(\\d*)-(\\d*)")
    private val CONTENT_RANGE = Regex("bytes\\s+(\\d+)-(\\d+)/(\\d+)")

    /**
     * Padanan `RANGE.find` legacy: hanya bila awal ada. `bytes=-500` (sufiks) = tanpa Range -> berkas utuh **[K]**.
     * Rentang majemuk: hanya yang pertama dipakai.
     */
    fun parseRange(header: String?): ProxyRange? {
        val m = RANGE.find(header ?: return null) ?: return null
        val startText = m.groupValues[1]
        if (startText.isEmpty()) return null
        val start = startText.toLongOrNull() ?: return null
        val endText = m.groupValues[2]
        val end = if (endText.isEmpty()) null else endText.toLongOrNull() ?: return null
        return ProxyRange(start, end)
    }

    /** null = bukan permintaan ke `/s/` (legacy: 404). */
    fun parseRequestLine(line: String): ProxyRequestLine? {
        val parts = line.split(" ")
        if (parts.size < 2 || !parts[1].startsWith(PATH_PREFIX)) return null
        return ProxyRequestLine(parts[0], parts[1].substring(PATH_PREFIX.length))
    }

    /** Ujung potongan pertama ke sumber **[K]**. */
    fun firstChunkEnd(
        start: Long,
        end: Long?,
    ): Long {
        val chunkEnd = if (start > Long.MAX_VALUE - CHUNK_BYTES) Long.MAX_VALUE else start + CHUNK_BYTES - 1
        return if (end != null && end >= 0) minOf(end, chunkEnd) else chunkEnd
    }

    /** Panjang total berkas: dari `Content-Range` bila 206, selain itu `Content-Length`; -1 = tidak diketahui. */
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

    /** Sumber menolak (403/404/410/...): kode diteruskan apa adanya **[K]**. */
    fun upstreamError(code: Int): ProxyHead = ProxyHead(code, "Upstream Error", listOf("Content-Length: 0"))

    fun localUrl(
        port: Int,
        token: String,
    ): String = "http://127.0.0.1:$port$PATH_PREFIX$token"

    /** Hanya http/https yang bisa diproksikan (berkas lokal/`content://` tidak). */
    fun isProxyable(url: String): Boolean {
        val lower = url.trimStart().lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }
}
