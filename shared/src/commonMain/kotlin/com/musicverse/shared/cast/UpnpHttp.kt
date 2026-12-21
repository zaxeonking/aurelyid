package com.musicverse.shared.cast

/** Jawaban HTTP; [body] sudah didekode UTF-8. */
class UpnpHttpResponse(
    val status: Int,
    val body: String,
)

/**
 * Port HTTP untuk UPnP. Implementasi nyata memakai soket mentah (bukan HttpURLConnection/OkHttp) supaya kebijakan
 * cleartext aplikasi tetap ketat: pemutar DLNA hanya bicara `http://` di jaringan rumah. Null = gagal sambung/baca.
 */
interface UpnpHttp {
    suspend fun get(url: String): UpnpHttpResponse?

    suspend fun post(
        url: String,
        soapAction: String,
        body: String,
    ): UpnpHttpResponse?
}

/** Penyusun permintaan dan pembaca jawaban HTTP/1.1 untuk [UpnpHttp] berbasis soket. Murni (tanpa soket). */
object RawHttp {
    const val MAX_RESPONSE_BYTES = 512 * 1024

    fun buildGet(url: UpnpUrl): ByteArray =
        (
            "GET ${url.path} HTTP/1.1\r\nHost: ${hostHeader(url)}\r\nUser-Agent: MusicVerse/1 UPnP/1.1\r\n" +
                "Accept: */*\r\nConnection: close\r\n\r\n"
        ).encodeToByteArray()

    fun buildPost(
        url: UpnpUrl,
        soapAction: String,
        body: String,
    ): ByteArray {
        val payload = body.encodeToByteArray()
        val head =
            "POST ${url.path} HTTP/1.1\r\nHost: ${hostHeader(url)}\r\nUser-Agent: MusicVerse/1 UPnP/1.1\r\n" +
                "Content-Type: text/xml; charset=\"utf-8\"\r\nSOAPAction: $soapAction\r\n" +
                "Content-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
        return head.encodeToByteArray() + payload
    }

    private fun hostHeader(url: UpnpUrl): String = if (url.port == 80) url.host else "${url.host}:${url.port}"

    private fun headerEnd(bytes: ByteArray): Int {
        for (i in 0..bytes.size - 4) {
            if (bytes[i] == CR && bytes[i + 1] == LF && bytes[i + 2] == CR && bytes[i + 3] == LF) return i
        }
        return -1
    }

    private fun headersOf(
        bytes: ByteArray,
        end: Int,
    ): Pair<Int, Map<String, String>>? {
        val lines = bytes.decodeToString(0, end).split("\r\n")
        val statusLine = lines.firstOrNull() ?: return null
        val parts = statusLine.split(' ')
        if (parts.size < 2 || !parts[0].startsWith("HTTP/1.")) return null
        val status = parts[1].toIntOrNull() ?: return null
        val headers = HashMap<String, String>()
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon > 0) headers.putIfAbsent(line.substring(0, colon).trim().lowercase(), line.substring(colon + 1).trim())
        }
        return status to headers
    }

    /**
     * True bila [bytes] sudah memuat satu jawaban utuh (kepala + badan menurut Content-Length atau chunked), sehingga
     * pembaca soket boleh berhenti tanpa menunggu server menutup sambungan. Tanpa keduanya: false (baca sampai tutup).
     */
    fun isComplete(bytes: ByteArray): Boolean {
        val end = headerEnd(bytes)
        if (end < 0) return false
        val (status, headers) = headersOf(bytes, end) ?: return false
        val bodyStart = end + 4
        if (status in 100..199 || status == 204 || status == 304) return true
        if (headers["transfer-encoding"]?.lowercase()?.contains("chunked") == true) {
            return dechunk(bytes, bodyStart) != null
        }
        val length = headers["content-length"]?.toIntOrNull() ?: return false
        return bytes.size - bodyStart >= length
    }

    /** Urai jawaban lengkap atau terputus-tutup. Null bila kepala rusak atau badan terpotong. */
    fun parseResponse(bytes: ByteArray): UpnpHttpResponse? {
        val end = headerEnd(bytes)
        if (end < 0) return null
        val (status, headers) = headersOf(bytes, end) ?: return null
        val bodyStart = end + 4
        val body: ByteArray =
            if (headers["transfer-encoding"]?.lowercase()?.contains("chunked") == true) {
                dechunk(bytes, bodyStart) ?: return null
            } else {
                val declared = headers["content-length"]?.toIntOrNull()
                val available = bytes.size - bodyStart
                if (declared != null) {
                    if (available < declared) return null
                    bytes.copyOfRange(bodyStart, bodyStart + declared)
                } else {
                    bytes.copyOfRange(bodyStart, bytes.size)
                }
            }
        return UpnpHttpResponse(status, body.decodeToString())
    }

    /** Gabungkan potongan chunked mulai [from]; null bila belum ada potongan penutup `0` atau formatnya rusak. */
    private fun dechunk(
        bytes: ByteArray,
        from: Int,
    ): ByteArray? {
        val out = ArrayList<Byte>()
        var pos = from
        while (true) {
            val lineEnd = indexOfCrlf(bytes, pos)
            if (lineEnd < 0) return null
            val sizeText = bytes.decodeToString(pos, lineEnd).substringBefore(';').trim()
            val size = sizeText.toIntOrNull(16) ?: return null
            if (size < 0) return null
            pos = lineEnd + 2
            if (size == 0) return out.toByteArray()
            if (pos + size + 2 > bytes.size) return null
            for (i in pos until pos + size) out.add(bytes[i])
            pos += size + 2
            if (out.size > MAX_RESPONSE_BYTES) return null
        }
    }

    private fun indexOfCrlf(
        bytes: ByteArray,
        from: Int,
    ): Int {
        var i = from
        while (i < bytes.size - 1) {
            if (bytes[i] == CR && bytes[i + 1] == LF) return i
            i++
        }
        return -1
    }

    private const val CR: Byte = 13
    private const val LF: Byte = 10
}
