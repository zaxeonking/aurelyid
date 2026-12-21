package com.musicverse.shared.domain.track

import com.musicverse.shared.core.text.trimJs

/**
 * Aturan tautan Spotify (padanan `utils/spotifyUrl.ts`). Tanpa kelas URL milik JVM karena `commonMain` harus bebas
 * tipe platform; parser di bawah sengaja kecil dan hanya mencakup format yang didokumentasikan legacy.
 * Kasus tepi `new URL()` lain (backslash, IDN, port > 65535) tidak ditiru; yang tidak dikenali ditolak sebagai
 * tidak valid. Perilaku dicocokkan dengan legacy lewat tes yang nilainya diambil dari TS asli (`08` §6).
 */
private const val SPOTIFY_HOST = "open.spotify.com"
private val PLAYLIST_ID_PATTERN = Regex("^[A-Za-z0-9]{22}$")
private val TRACK_ID_PATTERN = Regex("^[A-Za-z0-9]+$")
private val URI_PATTERN = Regex("^spotify:playlist:([A-Za-z0-9]+)$", RegexOption.IGNORE_CASE)
private val SCHEME_PATTERN = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)
private val INTL_PATTERN = Regex("^intl-[a-z]{2,}(-[a-z]{2,})?$", RegexOption.IGNORE_CASE)
private val TRACK_URI_PATTERN = Regex("^spotify:track:([A-Za-z0-9]+)$", RegexOption.IGNORE_CASE)

enum class PlaylistUrlInvalidReason { Empty, Format, Host, NotPlaylist, Id }

sealed interface PlaylistUrlValidation {
    data class Valid(
        val playlistId: String,
        val normalizedUrl: String,
    ) : PlaylistUrlValidation

    data class Invalid(
        val reason: PlaylistUrlInvalidReason,
    ) : PlaylistUrlValidation
}

private class ParsedUrl(
    val scheme: String,
    val host: String,
    val segments: List<String>,
)

private fun parseUrl(value: String): ParsedUrl? {
    val schemeEnd = value.indexOf("://")
    if (schemeEnd <= 0) return null
    val scheme = value.substring(0, schemeEnd).lowercase()
    val rest = value.substring(schemeEnd + 3)
    val authorityEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
    val authority = rest.substring(0, authorityEnd)
    if (authority.any { it == '\\' || it.isWhitespace() }) return null
    // Userinfo diabaikan dan port hanya boleh angka, seperti `URL.hostname` (diverifikasi terhadap legacy).
    val hostPort = authority.substringAfterLast('@')
    val host = hostPort.substringBefore(':')
    val port = if (hostPort.contains(':')) hostPort.substringAfter(':') else null
    if (host.isEmpty()) return null
    if (port != null && (port.isEmpty() || !port.all { it in '0'..'9' })) return null
    val path = rest.substring(authorityEnd).takeWhile { it != '?' && it != '#' }
    return ParsedUrl(scheme, host.lowercase(), path.split('/').filter { it.isNotEmpty() })
}

private fun buildValid(playlistId: String): PlaylistUrlValidation =
    if (!PLAYLIST_ID_PATTERN.matches(playlistId)) {
        PlaylistUrlValidation.Invalid(PlaylistUrlInvalidReason.Id)
    } else {
        PlaylistUrlValidation.Valid(playlistId, "https://$SPOTIFY_HOST/playlist/$playlistId")
    }

/**
 * Memvalidasi dan menormalkan tautan playlist menjadi `https://open.spotify.com/playlist/{id}` (tanpa query).
 * Format: `/playlist/{id}`, `/intl-xx/playlist/{id}`, `/embed/playlist/{id}`, `/user/{nama}/playlist/{id}`,
 * dan `spotify:playlist:{id}`.
 */
fun validateSpotifyPlaylistUrl(input: String): PlaylistUrlValidation {
    val value = input.trim()
    if (value.isEmpty()) return PlaylistUrlValidation.Invalid(PlaylistUrlInvalidReason.Empty)

    URI_PATTERN.matchEntire(value)?.let { return buildValid(it.groupValues[1]) }

    val withScheme = if (SCHEME_PATTERN.containsMatchIn(value)) value else "https://$value"
    val url = parseUrl(withScheme) ?: return PlaylistUrlValidation.Invalid(PlaylistUrlInvalidReason.Format)
    if (url.scheme != "https" && url.scheme != "http") {
        return PlaylistUrlValidation.Invalid(PlaylistUrlInvalidReason.Format)
    }
    if (url.host != SPOTIFY_HOST) return PlaylistUrlValidation.Invalid(PlaylistUrlInvalidReason.Host)

    val segments = url.segments.toMutableList()
    if (segments.firstOrNull()?.let { INTL_PATTERN.matches(it) } == true) segments.removeAt(0)
    if (segments.firstOrNull() == "embed") segments.removeAt(0)
    if (segments.firstOrNull() == "user" && segments.size >= 4) {
        segments.removeAt(0)
        segments.removeAt(0)
    }
    if (segments.firstOrNull() != "playlist") {
        return PlaylistUrlValidation.Invalid(PlaylistUrlInvalidReason.NotPlaylist)
    }
    val id = segments.getOrNull(1) ?: return PlaylistUrlValidation.Invalid(PlaylistUrlInvalidReason.Id)
    return buildValid(id)
}

/** ID lagu dari `https://open.spotify.com/track/{id}`, atau null. */
fun extractSpotifyTrackId(trackUrl: String): String? {
    val url = parseUrl(trackUrl.trim()) ?: return null
    if (url.host != SPOTIFY_HOST) return null
    val index = url.segments.indexOf("track")
    val id = if (index >= 0) url.segments.getOrNull(index + 1) else null
    return if (id != null && TRACK_ID_PATTERN.matches(id)) id else null
}

/**
 * Padanan `extractSpotifyTrackLink` legacy: tautan atau URI lagu (`open.spotify.com/track/{id}`, `intl-xx`, `embed`,
 * tanpa skema, atau `spotify:track:{id}`) menjadi `https://open.spotify.com/track/{id}` tanpa query; selain itu null.
 * Seperti legacy, skema apa pun diterima (tidak hanya http/https) dan `/user/...` ditolak. Beda dari
 * [extractSpotifyTrackId], yang butuh skema dan menerima segmen `track` di posisi mana pun. Dipakai menurunkan kunci
 * unduhan (`downloadKeyOf`), jadi hasilnya harus sama dengan legacy. Kasus tepi `new URL()` lain: `08` §6 D15.
 */
fun extractSpotifyTrackLink(input: String): String? {
    val value = input.trimJs()
    TRACK_URI_PATTERN.matchEntire(value)?.let { return "https://$SPOTIFY_HOST/track/${it.groupValues[1]}" }

    val withScheme = if (SCHEME_PATTERN.containsMatchIn(value)) value else "https://$value"
    val url = parseUrl(withScheme) ?: return null
    if (url.host != SPOTIFY_HOST) return null

    val segments = url.segments.toMutableList()
    if (segments.firstOrNull()?.let { INTL_PATTERN.matches(it) } == true) segments.removeAt(0)
    if (segments.firstOrNull() == "embed") segments.removeAt(0)
    val id = if (segments.firstOrNull() == "track") segments.getOrNull(1) else null
    return if (id != null && TRACK_ID_PATTERN.matches(id)) "https://$SPOTIFY_HOST/track/$id" else null
}

/** True hanya untuk URL http(s) yang tampak valid (padanan kasar `isSafeHttpUrl`). */
fun isSafeHttpUrl(value: String?): Boolean {
    if (value.isNullOrEmpty()) return false
    val url = parseUrl(value.trim()) ?: return false
    return url.scheme == "https" || url.scheme == "http"
}
