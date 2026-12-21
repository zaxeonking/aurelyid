package com.musicverse.shared.cast

/** Bagian URL http(s) yang dibutuhkan UPnP. [path] sudah termasuk query dan selalu diawali `/`. */
data class UpnpUrl(
    val scheme: String,
    val host: String,
    val port: Int,
    val path: String,
)

/** Pengurai URL kecil (tanpa java.net, jadi bisa di commonMain) dan penjaga alamat jaringan lokal. */
object UpnpUrls {
    /** Urai `http://host[:port]/path` atau `https://…`. IPv6 berkurung ditolak (jaringan rumah memakai IPv4). */
    fun parse(url: String): UpnpUrl? {
        val scheme =
            when {
                url.startsWith("http://") -> "http"
                url.startsWith("https://") -> "https"
                else -> return null
            }
        val rest = url.substring(scheme.length + 3)
        val authorityEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
        val authority = rest.substring(0, authorityEnd)
        if (authority.isEmpty() || '@' in authority || authority.startsWith("[")) return null
        val colon = authority.lastIndexOf(':')
        val host: String
        val port: Int
        if (colon >= 0) {
            host = authority.substring(0, colon)
            port = authority.substring(colon + 1).toIntOrNull() ?: return null
        } else {
            host = authority
            port = if (scheme == "https") 443 else 80
        }
        if (host.isEmpty() || port !in 1..65535) return null
        val tail = rest.substring(authorityEnd).substringBefore('#')
        val path =
            when {
                tail.isEmpty() -> "/"
                tail.startsWith("/") -> tail
                else -> "/$tail" // "?x=1" tanpa jalur
            }
        return UpnpUrl(scheme, host, port, path)
    }

    /**
     * Gabungkan [ref] (bisa relatif) dengan [base]. Hanya http(s) dan jalur relatif; bentuk `//host/…` ditolak
     * supaya perangkat tak bisa mengalihkan kendali ke host lain lewat skema-relatif.
     */
    fun resolve(
        base: String,
        ref: String,
    ): String? {
        val cleaned = ref.trim()
        if (cleaned.isEmpty()) return null
        if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) return cleaned
        if (cleaned.startsWith("//")) return null
        val b = parse(base) ?: return null
        val origin = "${b.scheme}://${b.host}:${b.port}"
        if (cleaned.startsWith("/")) return origin + cleaned
        val dir = b.path.substringBefore('?').substringBeforeLast('/', "")
        return "$origin$dir/$cleaned"
    }

    /** True untuk alamat IPv4 literal rumah/kantor: 10/8, 172.16/12, 192.168/16, 169.254/16. Loopback TIDAK termasuk. */
    fun isPrivateIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val n = parts.map { p -> if (p.isNotEmpty() && p.length <= 3 && p.all { it in '0'..'9' }) p.toInt() else return false }
        if (n.any { it !in 0..255 }) return false
        return when {
            n[0] == 10 -> true
            n[0] == 172 && n[1] in 16..31 -> true
            n[0] == 192 && n[1] == 168 -> true
            n[0] == 169 && n[1] == 254 -> true
            else -> false
        }
    }

    /** True bila [host] jelas menunjuk perangkat ini sendiri; URL seperti itu tak bisa dijangkau pemutar lain. */
    fun isLoopback(host: String): Boolean = host == "localhost" || host == "0.0.0.0" || host.startsWith("127.") || host == "::1"
}
