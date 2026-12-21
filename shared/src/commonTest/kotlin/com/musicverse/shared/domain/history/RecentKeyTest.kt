package com.musicverse.shared.domain.history

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals

/** Ekspektasi diambil dari `recentKey` legacy yang dijalankan di Node. */
class RecentKeyTest {
    private fun key(
        url: String?,
        title: String = "",
        artists: String = "",
    ) = recentKey(Track(TrackId("x"), title, artists, "", null, null, url, null))

    @Test
    fun constantsMatchLegacy() {
        assertEquals(20, MAX_RECENT_PLAYS)
        assertEquals(1500, MAX_PLAY_LOG_ENTRIES)
    }

    @Test
    fun spotifyTrackIdWinsOverTitleAndArtist() {
        assertEquals("abc123", key("https://open.spotify.com/track/abc123?si=1", title = "Zed"))
        assertEquals("abc123", key("https://OPEN.spotify.com/track/abc123"))
    }

    @Test
    fun fallbackIsTrimmedLowercaseTitlePipeArtists() {
        assertEquals(
            "éclair  noir|artis, dua",
            key("https://open.spotify.com/album/xyz", title = "  Éclair  Noir ", artists = " ARTIS, Dua "),
        )
        assertEquals("lokal|x", key("local:77", title = "Lokal", artists = "X"))
        assertEquals("|", key("", title = "", artists = ""))
        assertEquals("t|a", key("https://open.spotify.com/track/ab-c", title = "T", artists = "A"))
    }

    @Test
    fun fallbackTrimsWithJavaScriptWhitespaceSet() {
        assertEquals("t|a", key("x", title = "\ufeffT\u00a0", artists = "\u3000A\u3000"))
    }

    @Test
    fun trackWithoutUrlUsesFallback() {
        assertEquals("t|a", key(null, title = "T", artists = "A"))
    }
}
