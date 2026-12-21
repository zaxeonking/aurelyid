package com.musicverse.shared.sync

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.sync.remote.CoverFallbackResolver
import com.musicverse.shared.sync.remote.CoverLookup
import com.musicverse.shared.sync.remote.EmbedCovers
import com.musicverse.shared.sync.remote.fillTrackCovers
import com.musicverse.shared.sync.remote.firstTrackCover
import com.musicverse.shared.sync.remote.parseEmbedCovers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CoverEnrichTest {
    private fun rt(
        id: String,
        cover: String?,
    ) = RemoteTrack(id, Track(TrackId("spotify-$id"), "Judul $id", "Artis", "Album", null, cover, null, null))

    @Test
    fun firstTrackCoverSkipsEmpty() {
        assertEquals("https://x/b.jpg", firstTrackCover(listOf(rt("1", null), rt("2", " "), rt("3", "https://x/b.jpg"))))
        assertNull(firstTrackCover(listOf(rt("1", null))))
    }

    @Test
    fun parsesEmbedPayload() {
        val html =
            """<html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":{
            "coverArt":{"sources":[{"url":"https://i.scdn.co/image/small","width":64},{"url":"https://i.scdn.co/image/mid","width":300},{"url":"https://i.scdn.co/image/huge","width":1200}]},
            "trackList":[{"uri":"spotify:track:AAA","visualIdentity":{"image":[{"url":"https://i.scdn.co/image/t1","maxWidth":300}]}},{"uri":"spotify:track:BBB"}]
            }}}}}</script></html>"""
        val c = parseEmbedCovers(html)!!
        assertEquals("https://i.scdn.co/image/mid", c.playlistCover)
        assertEquals(mapOf("AAA" to "https://i.scdn.co/image/t1"), c.trackCovers)
        assertNull(parseEmbedCovers("<html>tidak ada data</html>"))
    }

    @Test
    fun fillsFromEmbedThenResolverAndKeepsExisting() =
        runTest {
            val embed = EmbedCovers(null, mapOf("1" to "https://e/1.jpg"))
            val lookup = CoverLookup { title, _ -> if (title == "Judul 2") "https://r/2.jpg" else null }
            val out =
                fillTrackCovers(
                    listOf(rt("1", null), rt("2", null), rt("3", null), rt("4", "https://own/4.jpg")),
                    embed,
                    CoverFallbackResolver(listOf(lookup)),
                )
            assertEquals(listOf("https://e/1.jpg", "https://r/2.jpg", null, "https://own/4.jpg"), out.map { it.track.coverUrl })
        }
}
