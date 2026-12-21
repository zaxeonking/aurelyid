package com.musicverse.shared.data.remote

import com.musicverse.shared.domain.track.AppleKind
import com.musicverse.shared.domain.track.ImportLink
import com.musicverse.shared.sync.remote.parseJsonOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AppleMusicLinkParseTest {
    @Test
    fun parsesSongRow() {
        val row =
            parseJsonOrNull(
                """{"id":"123","type":"songs","attributes":{"name":" Lagu ","artistName":"Penyanyi","albumName":"Album",
                "durationInMillis":215000,"isrc":"USX1","url":"https://music.apple.com/us/album/x/1?i=123",
                "artwork":{"url":"https://img/{w}x{h}{c}.{f}"}}}""",
            )!!
        val t = AppleMusicLinkApi.parseTrack(row)!!
        assertEquals("apple-123", t.id.value)
        assertEquals("Lagu", t.title)
        assertEquals(215, t.durationSeconds)
        assertEquals("https://img/600x600bb.jpg", t.coverUrl)
        assertEquals("USX1", t.isrc)
    }

    @Test
    fun skipsRowsWithoutNameOrId() {
        assertNull(AppleMusicLinkApi.parseTrack(parseJsonOrNull("""{"id":"1","attributes":{"artistName":"A"}}""")!!))
        assertNull(AppleMusicLinkApi.parseTrack(parseJsonOrNull("""{"attributes":{"name":"N"}}""")!!))
    }

    @Test
    fun playlistKeepsLinkKeyAndFallsBackToTrackCover() {
        val link = ImportLink.Apple("us", AppleKind.Playlist, "pl.abc", "https://music.apple.com/us/playlist/pl.abc")
        val track = AppleMusicLinkApi.parseTrack(parseJsonOrNull("""{"id":"9","attributes":{"name":"N","artwork":{"url":"https://c/{w}x{h}bb.jpg"}}}""")!!)!!
        val item = parseJsonOrNull("""{"attributes":{"name":"Hits","curatorName":"Apple Music"}}""")!!
        val p = AppleMusicLinkApi.playlistOf(link, item, listOf(track))
        assertEquals("apple:playlist:pl.abc", p.id)
        assertEquals("Hits", p.title)
        assertEquals("Apple Music", p.author)
        assertNotNull(p.coverUrl)
    }
}
