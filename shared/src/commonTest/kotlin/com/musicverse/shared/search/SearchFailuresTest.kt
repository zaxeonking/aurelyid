package com.musicverse.shared.search

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.core.error.StorageError
import com.musicverse.shared.data.remote.SPOTIFY_INVALID_LINK
import com.musicverse.shared.data.remote.SPOTIFY_INVALID_QUERY
import com.musicverse.shared.domain.track.PlaylistUrlInvalidReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchFailuresTest {
    @Test
    fun invalidInputErrorsKeepTheirOwnMessage() {
        val link = searchFailureOf(MvError.BadResponse(SPOTIFY_INVALID_LINK))
        assertEquals("invalid_url", link?.code)
        assertEquals("Invalid Spotify song link.", link?.userMessage())
        val query = searchFailureOf(MvError.BadResponse(SPOTIFY_INVALID_QUERY))
        assertEquals("invalid_query", query?.code)
        assertEquals("The song title is empty, so audio cannot be searched.", query?.userMessage())
    }

    @Test
    fun otherErrorsFollowTheGenericMapping() {
        assertEquals(
            "The server is having problems. Try again.",
            searchFailureOf(MvError.BadResponse("apa saja"))?.userMessage(),
        )
        assertEquals(
            "The server is having problems. Try again.",
            searchFailureOf(MvError.Network(timedOut = true))?.userMessage(),
        )
        assertEquals(
            "An unexpected error occurred. Try again.",
            searchFailureOf(MvError.Unexpected("IllegalStateException"))?.userMessage(),
        )
    }

    @Test
    fun noAudioKeepsItsOwnMessage() {
        val f = searchFailureOf(MvError.Playback(PlayerErrorCode.NoAudio))
        assertEquals("no_audio", f?.code)
        assertEquals("The server has no audio for this song.", f?.userMessage())
    }

    @Test
    fun unsupportedBackupIsAServerProblem() {
        val f = searchFailureOf(MvError.Unsupported)
        assertEquals("network", f?.code)
        assertEquals("The server is having problems. Try again.", f?.userMessage())
    }

    @Test
    fun errorsTheSpotifyPathNeverProducesStayGeneric() {
        val generic = "An unexpected error occurred. Try again."
        val unreachable =
            listOf(
                MvError.Playback(PlayerErrorCode.ResolveFailed),
                MvError.Playback(PlayerErrorCode.Unknown),
                MvError.Storage(StorageError.Limit),
                MvError.PermissionDenied,
            )
        for (error in unreachable) {
            assertEquals(generic, searchFailureOf(error)?.userMessage(), error.toString())
        }
    }

    @Test
    fun cancellationIsNotAFailure() {
        assertNull(searchFailureOf(MvError.Cancelled))
    }

    @Test
    fun playlistUrlMessagesMatchLegacy() {
        assertEquals(
            "The link must come from Spotify, Apple Music or YouTube Music.",
            invalidUrlFailure(PlaylistUrlInvalidReason.Host).userMessage(),
        )
        assertEquals("invalid_url", invalidUrlFailure(PlaylistUrlInvalidReason.Empty).code)
        assertEquals(
            "Paste a Spotify, Apple Music or YouTube Music link first.",
            PlaylistUrlInvalidReason.Empty.userMessage(),
        )
        assertEquals(
            "This link is not a Spotify playlist or song. Albums and artists are not supported yet.",
            PlaylistUrlInvalidReason.NotPlaylist.userMessage(),
        )
    }
}
