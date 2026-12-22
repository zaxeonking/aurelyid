package id.my.aurely.shared.search

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.error.PlayerErrorCode
import id.my.aurely.shared.data.remote.LINK_UNAVAILABLE
import id.my.aurely.shared.data.remote.SPOTIFY_INVALID_LINK
import id.my.aurely.shared.data.remote.SPOTIFY_INVALID_QUERY
import id.my.aurely.shared.domain.track.PlaylistUrlInvalidReason

const val SEARCH_INVALID_URL = "invalid_url"

fun PlaylistUrlInvalidReason.userMessage(): String =
    when (this) {
        PlaylistUrlInvalidReason.Empty -> "Paste a Spotify, Apple Music or YouTube Music link first."
        PlaylistUrlInvalidReason.Format -> "Invalid link format. Example: https://open.spotify.com/playlist/…"
        PlaylistUrlInvalidReason.Host -> "The link must come from Spotify, Apple Music or YouTube Music."
        PlaylistUrlInvalidReason.NotPlaylist ->
            "This link is not a Spotify playlist or song. Albums and artists are not supported yet."
        PlaylistUrlInvalidReason.Id -> "Invalid playlist ID. Copy the link from Spotify again."
    }

fun unsupportedLinkFailure(): SearchFailure =
    SearchFailure(
        code = SEARCH_INVALID_URL,
        message = "This Apple Music or YouTube Music link can't be imported. Use a public playlist, album, artist or song link.",
    )

fun invalidUrlFailure(reason: PlaylistUrlInvalidReason): SearchFailure =
    SearchFailure(code = SEARCH_INVALID_URL, message = reason.userMessage())

fun searchFailureOf(error: MvError): SearchFailure? =
    when {
        error is MvError.BadResponse && error.detail == SPOTIFY_INVALID_LINK ->
            SearchFailure(code = SEARCH_INVALID_URL, message = "Invalid Spotify song link.")
        error is MvError.BadResponse && error.detail == SPOTIFY_INVALID_QUERY ->
            SearchFailure(code = SPOTIFY_INVALID_QUERY, message = "The song title is empty, so audio cannot be searched.")
        error is MvError.Playback && error.code == PlayerErrorCode.NoAudio ->
            SearchFailure(code = "no_audio", message = "The server has no audio for this song.")
        error is MvError.BadResponse && error.detail == LINK_UNAVAILABLE ->
            SearchFailure(
                code = LINK_UNAVAILABLE,
                message = "This link can't be opened. It may be private, removed, or unavailable in your region.",
            )
        error == MvError.Unsupported -> SearchFailure(code = "network")
        else -> failureOf(error)
    }
