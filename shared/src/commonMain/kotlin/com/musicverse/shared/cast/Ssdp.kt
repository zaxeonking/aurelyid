package com.musicverse.shared.cast

/** Satu balasan SSDP untuk M-SEARCH. [location] = alamat dokumen deskripsi perangkat. */
data class SsdpResponse(
    val location: String,
    val usn: String?,
    val st: String?,
)

/** Pesan SSDP (penemuan perangkat UPnP lewat UDP multicast). Murni; soketnya ada di sisi platform. */
object Ssdp {
    const val MULTICAST_HOST = "239.255.255.250"
    const val PORT = 1900

    /** Pemutar media (TV, speaker DLNA) menjawab salah satu dari dua target ini. */
    val SEARCH_TARGETS =
        listOf(
            "urn:schemas-upnp-org:device:MediaRenderer:1",
            "urn:schemas-upnp-org:service:AVTransport:1",
        )

    fun mSearch(
        target: String,
        maxWaitSeconds: Int = 2,
    ): String =
        "M-SEARCH * HTTP/1.1\r\n" +
            "HOST: $MULTICAST_HOST:$PORT\r\n" +
            "MAN: \"ssdp:discover\"\r\n" +
            "MX: $maxWaitSeconds\r\n" +
            "ST: $target\r\n" +
            "USER-AGENT: MusicVerse/1 UPnP/1.1\r\n" +
            "\r\n"

    /** Urai balasan `HTTP/1.1 200 OK`; null bila bukan balasan 200 atau tanpa `LOCATION` http://. */
    fun parseResponse(text: String): SsdpResponse? {
        val lines = text.split("\r\n", "\n")
        val first = lines.firstOrNull()?.trim() ?: return null
        if (!first.startsWith("HTTP/1.") || !first.contains(" 200")) return null
        val headers = HashMap<String, String>()
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            headers.putIfAbsent(line.substring(0, colon).trim().lowercase(), line.substring(colon + 1).trim())
        }
        val location = headers["location"]?.takeIf { it.startsWith("http://") } ?: return null
        return SsdpResponse(location, headers["usn"], headers["st"])
    }
}
