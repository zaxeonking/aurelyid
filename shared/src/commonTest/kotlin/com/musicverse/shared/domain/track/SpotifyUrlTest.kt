package com.musicverse.shared.domain.track

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ekspektasi diambil dari `validateSpotifyPlaylistUrl`/`extractTrackId` legacy yang dijalankan di Node. */
class SpotifyUrlTest {
    private val id = "37i9dQZF1DXcBWIGoYBM5M"
    private val normalized = "https://open.spotify.com/playlist/$id"

    private fun assertValid(input: String) {
        assertEquals(PlaylistUrlValidation.Valid(id, normalized), validateSpotifyPlaylistUrl(input), input)
    }

    private fun assertInvalid(
        input: String,
        reason: PlaylistUrlInvalidReason,
    ) {
        assertEquals(PlaylistUrlValidation.Invalid(reason), validateSpotifyPlaylistUrl(input), input)
    }

    @Test
    fun acceptsDocumentedFormats() {
        assertValid("https://open.spotify.com/playlist/$id")
        assertValid("https://open.spotify.com/intl-id/playlist/$id?si=abc")
        assertValid("https://open.spotify.com/intl-pt-br/playlist/$id")
        assertValid("https://open.spotify.com/embed/playlist/$id")
        assertValid("https://open.spotify.com/user/someone/playlist/$id")
        assertValid("spotify:playlist:$id")
        assertValid("open.spotify.com/playlist/$id")
        assertValid("HTTPS://OPEN.SPOTIFY.COM/playlist/$id")
        assertValid("https://open.spotify.com:443/playlist/$id")
    }

    @Test
    fun rejectsInvalidInput() {
        assertInvalid("  ", PlaylistUrlInvalidReason.Empty)
        assertInvalid("https://example.com/playlist/$id", PlaylistUrlInvalidReason.Host)
        assertInvalid("https://open.spotify.com/album/abc", PlaylistUrlInvalidReason.NotPlaylist)
        assertInvalid("https://open.spotify.com/user/a/playlist", PlaylistUrlInvalidReason.NotPlaylist)
        assertInvalid("https://open.spotify.com/playlist/", PlaylistUrlInvalidReason.Id)
        assertInvalid("https://open.spotify.com/playlist/short", PlaylistUrlInvalidReason.Id)
        assertInvalid("ftp://open.spotify.com/playlist/$id", PlaylistUrlInvalidReason.Format)
        assertInvalid("javascript:alert(1)", PlaylistUrlInvalidReason.Format)
    }

    @Test
    fun extractsTrackId() {
        val track = "4uLU6hMCjMI75M1A2tKUQC"
        assertEquals(track, extractSpotifyTrackId("https://open.spotify.com/track/$track"))
        assertEquals(track, extractSpotifyTrackId("https://open.spotify.com/track/$track?si=x"))
        assertEquals(track, extractSpotifyTrackId("https://open.spotify.com/intl-id/track/$track"))
        assertNull(extractSpotifyTrackId("https://open.spotify.com/playlist/abc"))
        assertNull(extractSpotifyTrackId("https://example.com/track/abc"))
        assertNull(extractSpotifyTrackId("not a url"))
        assertNull(extractSpotifyTrackId("https://open.spotify.com/track/"))
        assertNull(extractSpotifyTrackId("https://open.spotify.com/track/ab-c"))
    }

    @Test
    fun safeHttpUrl() {
        assertTrue(isSafeHttpUrl("https://img.example/x.jpg"))
        assertTrue(isSafeHttpUrl("http://img.example/x.jpg"))
        assertFalse(isSafeHttpUrl("javascript:alert(1)"))
        assertFalse(isSafeHttpUrl("ftp://x/y"))
        assertFalse(isSafeHttpUrl(""))
        assertFalse(isSafeHttpUrl(null))
    }
}
