package com.musicverse.shared.domain.track

/** Jenis isi tautan Apple Music yang bisa diimpor. */
enum class AppleKind(
    val path: String,
) {
    Playlist("playlist"),
    Album("album"),
    Artist("artist"),
    Song("song"),
}

/** Jenis isi tautan YouTube / YouTube Music yang bisa diimpor. */
enum class YoutubeKind {
    Playlist,
    Album,
    Artist,
    Song,
}

/**
 * Tautan Apple Music / YouTube Music yang sudah dikenali. Tautan Spotify tetap lewat [validateSpotifyPlaylistUrl];
 * tipe ini hanya untuk layanan lain. [key] = ID stabil untuk playlist hasil impor (`apple:playlist:pl.xxx`,
 * `ytm:album:MPREb_xxx`): berbeda dari ID Spotify (22 karakter) sehingga tidak pernah bentrok dan tidak pernah
 * dianggap sumber "Segarkan dari Spotify".
 */
sealed interface ImportLink {
    val normalizedUrl: String
    val key: String

    data class Apple(
        /** Kode negara dua huruf dari tautan (mis. `id`, `us`); null bila tautan tidak memuatnya. */
        val storefront: String?,
        val kind: AppleKind,
        val id: String,
        override val normalizedUrl: String,
    ) : ImportLink {
        override val key: String get() = "apple:${kind.path}:$id"
    }

    data class Youtube(
        val kind: YoutubeKind,
        val id: String,
        override val normalizedUrl: String,
    ) : ImportLink {
        override val key: String get() = "ytm:${kind.name.lowercase()}:$id"
    }
}

/** Layanan pemilik sebuah tautan, hanya dari nama host (tanpa menilai isinya). */
enum class MusicLinkService { Apple, Youtube }

private val SCHEME = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)
private val APPLE_HOSTS = setOf("music.apple.com", "embed.music.apple.com", "geo.music.apple.com", "classical.music.apple.com")
private val YOUTUBE_HOSTS = setOf("music.youtube.com", "www.youtube.com", "youtube.com", "m.youtube.com", "youtu.be")
private val STOREFRONT = Regex("^[A-Za-z]{2}$")
private val DIGITS = Regex("^[0-9]+$")
private val APPLE_PLAYLIST_ID = Regex("^pl\\.[A-Za-z0-9._-]+$")
private val YOUTUBE_ID = Regex("^[A-Za-z0-9_-]{11}$")
private val YOUTUBE_LIST_ID = Regex("^[A-Za-z0-9_-]{10,}$")
private val YOUTUBE_BROWSE_ID = Regex("^[A-Za-z0-9_-]{8,}$")

private class LinkParts(
    val host: String,
    val segments: List<String>,
    val query: Map<String, String>,
)

private fun splitLink(input: String): LinkParts? {
    var value = input.trim()
    if (value.isEmpty() || value.any { it.isWhitespace() }) return null
    SCHEME.find(value)?.let { match ->
        val scheme = match.value.dropLast(3).lowercase()
        if (scheme != "http" && scheme != "https") return null
        value = value.substring(match.value.length)
    }
    val noFragment = value.substringBefore('#')
    val beforeQuery = noFragment.substringBefore('?')
    val queryText = if (noFragment.contains('?')) noFragment.substringAfter('?') else ""
    val host =
        beforeQuery
            .substringBefore('/')
            .substringAfterLast('@')
            .substringBefore(':')
            .lowercase()
            .removeSuffix(".")
    if (host.isEmpty()) return null
    val segments = beforeQuery.substringAfter('/', "").split('/').filter { it.isNotEmpty() }
    val query = LinkedHashMap<String, String>()
    for (pair in queryText.split('&')) {
        if (pair.isEmpty()) continue
        val name = pair.substringBefore('=')
        if (name !in query) query[name] = pair.substringAfter('=', "")
    }
    return LinkParts(host, segments, query)
}

/** Layanan pemilik [input] bila host-nya Apple Music atau YouTube/YouTube Music; null untuk yang lain (termasuk Spotify). */
fun musicLinkService(input: String): MusicLinkService? {
    val parts = splitLink(input) ?: return null
    return when (parts.host) {
        in APPLE_HOSTS -> MusicLinkService.Apple
        in YOUTUBE_HOSTS -> MusicLinkService.Youtube
        else -> null
    }
}

/**
 * Tautan Apple Music: `music.apple.com/{negara}/playlist/{nama}/pl.xxx`, `/album/{nama}/{id}`,
 * `/album/{nama}/{id}?i={lagu}` (satu lagu), `/song/{nama}/{id}`, `/artist/{nama}/{id}`. Negara boleh tidak ada.
 * Playlist pribadi (`/library/...`, `p.xxx`) tidak bisa dibuka tanpa akun, jadi ditolak (null).
 */
fun parseAppleMusicLink(input: String): ImportLink.Apple? {
    val parts = splitLink(input) ?: return null
    if (parts.host !in APPLE_HOSTS) return null
    var segments = parts.segments
    var storefront: String? = null
    if (segments.firstOrNull()?.let { STOREFRONT.matches(it) } == true) {
        storefront = segments.first().lowercase()
        segments = segments.drop(1)
    }
    val kindName = segments.firstOrNull() ?: return null
    val rest = segments.drop(1)
    val (kind, id) =
        when (kindName.lowercase()) {
            "playlist" -> AppleKind.Playlist to rest.lastOrNull { APPLE_PLAYLIST_ID.matches(it) }
            "album" -> {
                val song = parts.query["i"]?.takeIf { DIGITS.matches(it) }
                if (song != null) AppleKind.Song to song else AppleKind.Album to rest.lastOrNull { DIGITS.matches(it) }
            }
            "song" -> AppleKind.Song to rest.lastOrNull { DIGITS.matches(it) }
            "artist" -> AppleKind.Artist to rest.lastOrNull { DIGITS.matches(it) }
            else -> return null
        }
    if (id == null) return null
    val prefix = "https://music.apple.com/${storefront ?: "us"}"
    return ImportLink.Apple(storefront, kind, id, "$prefix/${kind.path}/$id")
}

/**
 * Tautan YouTube Music / YouTube: `playlist?list=`, `watch?v=&list=` (playlist bila `list` bisa diimpor, selain itu
 * satu lagu), `browse/MPRE...` (album), `browse/VL...` (playlist), `channel/UC...` / `browse/UC...` (artis),
 * `youtu.be/{id}` dan `shorts|embed|live/{id}` (satu lagu). Campuran otomatis (`RD...`), "Disukai" (`LM`) dan
 * "Tonton nanti" (`WL`) tidak bisa dibuka tanpa akun, jadi ditolak.
 */
fun parseYoutubeMusicLink(input: String): ImportLink.Youtube? {
    val parts = splitLink(input) ?: return null
    if (parts.host !in YOUTUBE_HOSTS) return null
    val first = parts.segments.firstOrNull()
    val list = parts.query["list"]?.takeIf(::isImportableYoutubeList)
    val video = parts.query["v"]?.takeIf { YOUTUBE_ID.matches(it) }
    return when {
        parts.host == "youtu.be" ->
            list?.let(::youtubePlaylist) ?: first?.takeIf { YOUTUBE_ID.matches(it) }?.let(::youtubeSong)
        first == "playlist" -> list?.let(::youtubePlaylist)
        first == "watch" -> list?.let(::youtubePlaylist) ?: video?.let(::youtubeSong)
        first == "browse" -> parts.segments.getOrNull(1)?.let(::youtubeBrowse)
        first == "channel" -> parts.segments.getOrNull(1)?.takeIf { it.startsWith("UC") }?.let(::youtubeBrowse)
        first == "shorts" || first == "embed" || first == "live" ->
            parts.segments.getOrNull(1)?.takeIf { YOUTUBE_ID.matches(it) }?.let(::youtubeSong)
        else -> null
    }
}

private fun isImportableYoutubeList(id: String): Boolean {
    // `LM` (Disukai) dan `WL` (Tonton nanti) terlalu pendek untuk lolos pola ini, jadi sudah tertolak di sini.
    if (!YOUTUBE_LIST_ID.matches(id)) return false
    // `RDCLAK...` = playlist kurasi YouTube Music (bisa); `RDAMVM...`, `RDEM...`, `RDMM...` = campuran (tidak bisa).
    return !id.startsWith("RD") || id.startsWith("RDCLAK")
}

private fun youtubePlaylist(id: String) =
    ImportLink.Youtube(YoutubeKind.Playlist, id, "https://music.youtube.com/playlist?list=$id")

private fun youtubeSong(id: String) = ImportLink.Youtube(YoutubeKind.Song, id, "https://music.youtube.com/watch?v=$id")

private fun youtubeBrowse(id: String): ImportLink.Youtube? {
    if (!YOUTUBE_BROWSE_ID.matches(id)) return null
    return when {
        id.startsWith("MPRE") -> ImportLink.Youtube(YoutubeKind.Album, id, "https://music.youtube.com/browse/$id")
        id.startsWith("UC") -> ImportLink.Youtube(YoutubeKind.Artist, id, "https://music.youtube.com/channel/$id")
        id.startsWith("VL") && isImportableYoutubeList(id.removePrefix("VL")) -> youtubePlaylist(id.removePrefix("VL"))
        else -> null
    }
}

/** Tautan Apple Music atau YouTube Music yang bisa diimpor, atau null (bukan tautan layanan itu / bentuknya tak didukung). */
fun parseMusicLink(input: String): ImportLink? =
    when (musicLinkService(input)) {
        MusicLinkService.Apple -> parseAppleMusicLink(input)
        MusicLinkService.Youtube -> parseYoutubeMusicLink(input)
        null -> null
    }
