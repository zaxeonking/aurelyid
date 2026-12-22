package id.my.aurely.shared.search

import id.my.aurely.shared.core.text.trimJs
import id.my.aurely.shared.domain.track.PlaylistUrlValidation
import id.my.aurely.shared.domain.track.extractSpotifyTrackLink
import id.my.aurely.shared.domain.track.parseMusicLink
import id.my.aurely.shared.domain.track.validateSpotifyPlaylistUrl

sealed interface ImportInput {
    data object Empty : ImportInput

    data class Track(
        val url: String,
    ) : ImportInput

    data object Playlist : ImportInput

    data class Search(
        val query: String,
    ) : ImportInput
}

const val MAX_QUERY_LENGTH = 200

const val LIVE_SEARCH_MIN_LENGTH = 3

private val SCHEME_START = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)
private val SPOTIFY_URI_START = Regex("^spotify:", RegexOption.IGNORE_CASE)
private val SPOTIFY_HOST_START = Regex("^(www\\.)?open\\.spotify\\.com/", RegexOption.IGNORE_CASE)
private val OTHER_HOST_START =
    Regex("^((www|m|music|embed|geo|classical)\\.)?(music\\.apple\\.com|youtube\\.com|music\\.youtube\\.com)/|^youtu\\.be/", RegexOption.IGNORE_CASE)

fun classifyImportInput(input: String): ImportInput {
    val value = input.trimJs()
    if (value.isEmpty()) return ImportInput.Empty
    if (SCHEME_START.containsMatchIn(value) || SPOTIFY_URI_START.containsMatchIn(value) ||
        SPOTIFY_HOST_START.containsMatchIn(value) || OTHER_HOST_START.containsMatchIn(value)
    ) {
        val trackUrl = extractSpotifyTrackLink(value)
        return if (trackUrl != null) ImportInput.Track(trackUrl) else ImportInput.Playlist
    }
    return ImportInput.Search(value.take(MAX_QUERY_LENGTH))
}

fun ImportInput.kindOrNull(): SearchInputKind? =
    when (this) {
        ImportInput.Empty -> null
        is ImportInput.Track -> SearchInputKind.Track
        ImportInput.Playlist -> SearchInputKind.Playlist
        is ImportInput.Search -> SearchInputKind.Search
    }

fun liveLoadTarget(input: String): String? =
    when (val parsed = classifyImportInput(input)) {
        is ImportInput.Search -> parsed.query.takeIf { it.length >= LIVE_SEARCH_MIN_LENGTH }
        is ImportInput.Track -> parsed.url
        ImportInput.Playlist ->
            if (validateSpotifyPlaylistUrl(input) is PlaylistUrlValidation.Valid || parseMusicLink(input) != null) input.trimJs() else null
        ImportInput.Empty -> null
    }
