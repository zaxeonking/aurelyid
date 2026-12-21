package com.musicverse.shared.sync.remote

/** Ukuran sampul baku (px sisi persegi) yang dipakai UI dan penyimpanan offline. */
object CoverSize {
    const val Thumb = 226
    const val Medium = 544
    const val Large = 1080

    /** Ukuran berkas yang disimpan di penyimpanan offline: satu berkas dipakai semua ukuran tampil. */
    const val Stored = Medium
}

/**
 * Merapikan alamat sampul dari layanan remote supaya benar-benar tampil dan tidak buram.
 * - YouTube Music memberi gambar kecil (`...=w60-h60-...`) di host `lh3|yt3.googleusercontent.com`: ukurannya dinaikkan.
 * - `i.ytimg.com/.../maxresdefault.jpg` sering 404 (tidak semua video punya): diganti `hqdefault.jpg` yang selalu ada.
 * Selain itu dikembalikan apa adanya; kosong = null. Penyaringan http(s) tetap di UI.
 */
fun tidyCoverUrl(
    url: String?,
    size: Int = CoverSize.Medium,
): String? {
    val raw = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    GOOGLE_SIZED.matchEntire(raw)?.let { return "${it.groupValues[1]}=w$size-h$size-l90-rj" }
    YT_MAXRES.matchEntire(raw)?.let { return "${it.groupValues[1]}/hqdefault.jpg" }
    return raw
}

/**
 * Seperti [tidyCoverUrl] tetapi mengenali lebih banyak layanan dan memilih varian sesuai [size]:
 * Google (`=wN-hN` dan `=sN`), Deezer (`/250x250-...`), iTunes (`/100x100bb.jpg`), Spotify (`ab67616d0000...`).
 * URL yang tidak dikenal dikembalikan apa adanya.
 */
fun resizeCoverUrl(
    url: String?,
    size: Int,
): String? {
    val tidy = tidyCoverUrl(url, size) ?: return null
    GOOGLE_SQUARE_S.matchEntire(tidy)?.let { return "${it.groupValues[1]}=s$size${it.groupValues[2]}" }
    DEEZER_SIZED.matchEntire(tidy)?.let {
        val px = size.coerceIn(56, 1000)
        return "${it.groupValues[1]}${px}x$px${it.groupValues[3]}"
    }
    ITUNES_SIZED.matchEntire(tidy)?.let {
        val px = size.coerceIn(60, 1200)
        return "${it.groupValues[1]}${px}x${px}bb${it.groupValues[3]}"
    }
    SPOTIFY_SIZED.matchEntire(tidy)?.let {
        val variant =
            when {
                size <= 64 -> "00004851"
                size <= 300 -> "00001e02"
                else -> "0000b273"
            }
        return "${it.groupValues[1]}$variant${it.groupValues[3]}"
    }
    return tidy
}

/**
 * Kunci stabil sampul TANPA ukuran: varian ukuran berbeda dari gambar yang sama memberi kunci yang sama, jadi
 * penyimpanan offline hanya menyimpan satu berkas per sampul. Teks kunci, bukan hash (hash dibuat di pemanggil).
 */
fun coverKeyText(url: String): String {
    val raw = url.trim()
    GOOGLE_SIZED.matchEntire(raw)?.let { return it.groupValues[1] }
    GOOGLE_SQUARE_S.matchEntire(raw)?.let { return it.groupValues[1] }
    YT_MAXRES.matchEntire(raw)?.let { return "${it.groupValues[1]}/hqdefault.jpg" }
    DEEZER_SIZED.matchEntire(raw)?.let { return it.groupValues[1] + "*" + it.groupValues[3] }
    ITUNES_SIZED.matchEntire(raw)?.let { return it.groupValues[1] + "*" + it.groupValues[3] }
    SPOTIFY_SIZED.matchEntire(raw)?.let { return it.groupValues[1] + "*" + it.groupValues[3] }
    return raw.substringBefore('#')
}

private val GOOGLE_SIZED = Regex("""^(https://(?:lh3|yt3)\.googleusercontent\.com/[^?=]+)=w\d+-h\d+[^?]*(?:\?.*)?$""")
private val GOOGLE_SQUARE_S = Regex("""^(https://(?:lh3|yt3)\.(?:googleusercontent|ggpht)\.com/[^?=]+)=s\d+((?:-[a-z0-9]+)*)$""")
private val YT_MAXRES = Regex("""^(https://i\.ytimg\.com/vi(?:_webp)?/[^/?]+)/maxresdefault(?:_live)?\.(?:jpg|webp)(?:\?.*)?$""")
private val DEEZER_SIZED = Regex("""^(https://(?:cdn-images|e-cdns-images)\.dzcdn\.net/images/[a-z]+/[0-9a-f]+/)(\d+)x\d+(-[^/?]*\.jpg)$""")
private val ITUNES_SIZED = Regex("""^(https://is\d*-ssl\.mzstatic\.com/image/thumb/.+/)(\d+)x\d+(?:bb|cc|sr)?(\.(?:jpg|png|webp))$""")
private val SPOTIFY_SIZED = Regex("""^(https://i\.scdn\.co/image/ab67616d)(0000(?:4851|1e02|b273))([0-9a-f]+)$""")
