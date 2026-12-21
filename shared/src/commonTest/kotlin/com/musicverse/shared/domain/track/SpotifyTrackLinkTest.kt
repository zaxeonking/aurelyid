package com.musicverse.shared.domain.track

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Ekspektasi dari `extractSpotifyTrackLink` legacy (`utils/spotifyUrl.ts`) yang dijalankan di Node [V]. Kasus tepi
 * `new URL()` yang SENGAJA berbeda (D15) tidak diuji di sini; lihat `08` §6.
 */
class SpotifyTrackLinkTest {
    private val base = "https://open.spotify.com/track"

    private fun link(input: String) = extractSpotifyTrackLink(input)

    @Test
    fun acceptsPlainAndNormalizedForms() {
        assertEquals("$base/abc123", link("https://open.spotify.com/track/abc123"))
        assertEquals("$base/abc123", link("http://open.spotify.com/track/abc123"))
        assertEquals("$base/abc123", link("open.spotify.com/track/abc123"))
        assertEquals("$base/abc", link("  https://open.spotify.com/track/abc  "))
        assertEquals("$base/abc", link("https://OPEN.SPOTIFY.COM/track/abc"))
        assertEquals("$base/abc", link("https://open.spotify.com/track/abc?si=1#frag"))
        assertEquals("$base/abc", link("https://open.spotify.com/track/abc/extra"))
        assertEquals("$base/abc", link("https://open.spotify.com//track//abc"))
    }

    @Test
    fun acceptsAnySchemeLikeLegacy() {
        assertEquals("$base/abc123", link("ftp://open.spotify.com/track/abc123"))
    }

    @Test
    fun skipsIntlAndEmbedPrefixesInThatOrderOnly() {
        assertEquals("$base/abc", link("https://open.spotify.com/intl-id/track/abc"))
        assertEquals("$base/abc", link("https://open.spotify.com/intl-pt-br/track/abc"))
        assertEquals("$base/abc", link("https://open.spotify.com/INTL-ID/track/abc"))
        assertEquals("$base/abc", link("https://open.spotify.com/embed/track/abc"))
        assertEquals("$base/abc", link("https://open.spotify.com/intl-id/embed/track/abc"))
        assertNull(link("https://open.spotify.com/embed/intl-id/track/abc"))
        assertNull(link("https://open.spotify.com/intl-i/track/abc"))
    }

    @Test
    fun acceptsSpotifyUriCaseInsensitively() {
        assertEquals("$base/abc", link("spotify:track:abc"))
        assertEquals("$base/ABC", link("SPOTIFY:track:ABC"))
        assertNull(link("spotify:track:abc!"))
        assertNull(link("spotify:playlist:abc"))
    }

    @Test
    fun rejectsOtherHostsAndPaths() {
        assertNull(link("https://www.open.spotify.com/track/abc"))
        assertNull(link("https://open.spotify.com./track/abc"))
        assertNull(link("https://example.com/track/abc"))
        assertNull(link("https://open.spotify.com/album/abc"))
        assertNull(link("https://open.spotify.com/user/x/track/abc"))
        assertNull(link("https://open.spotify.com/track/"))
        assertNull(link("https://open.spotify.com/track"))
        assertNull(link("https://open.spotify.com/track/a-b"))
        assertNull(link("https://open.spotify.com/track/a_b"))
        assertNull(link("https://open.spotify.com/track/é"))
    }

    @Test
    fun rejectsEmptyAndNonUrlInput() {
        assertNull(link(""))
        assertNull(link("   "))
        assertNull(link("abc"))
        assertNull(link("https://"))
        assertNull(link("track/abc"))
    }

    @Test
    fun acceptsUserInfoAndPort() {
        assertEquals("$base/abc", link("https://u:p@open.spotify.com/track/abc"))
        assertEquals("$base/abc", link("https://open.spotify.com:443/track/abc"))
    }

    @Test
    fun differsFromExtractSpotifyTrackId() {
        // extractSpotifyTrackId butuh skema dan tidak mengenali URI; extractSpotifyTrackLink mengenali keduanya.
        assertNull(extractSpotifyTrackId("spotify:track:abc"))
        assertTrue(link("spotify:track:abc") != null)
        assertFalse(link("https://open.spotify.com/user/x/track/abc") != null)
        assertEquals("abc", extractSpotifyTrackId("https://open.spotify.com/user/x/track/abc"))
    }
}
