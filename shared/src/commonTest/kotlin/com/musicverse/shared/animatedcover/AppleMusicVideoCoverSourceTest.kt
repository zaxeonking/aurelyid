@file:Suppress("ktlint:standard:max-line-length")

package com.musicverse.shared.animatedcover

import com.musicverse.shared.data.dto.ItunesRowDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppleMusicVideoCoverSourceTest {
    private fun row(
        name: String = "Judul",
        artist: String = "Artis",
        millis: Double? = 200_000.0,
        preview: String? = "https://video-ssl.itunes.apple.com/clip.m4v",
        kind: String? = "music-video",
    ) = ItunesRowDto(
        wrapperType = "track",
        artistId = null,
        artistName = artist,
        trackId = "1",
        trackName = name,
        collectionName = null,
        trackTimeMillis = millis,
        artworkUrl100 = null,
        trackViewUrl = null,
        kind = kind,
        previewUrl = preview,
    )

    @Test
    fun trustsOnlyAppleHttpsHosts() {
        assertTrue(isTrustedAppleMediaUrl("https://video-ssl.itunes.apple.com/a.m4v"))
        assertTrue(isTrustedAppleMediaUrl("https://is1-ssl.mzstatic.com/a.mp4"))
        assertFalse(isTrustedAppleMediaUrl("http://video-ssl.itunes.apple.com/a.m4v"))
        assertFalse(isTrustedAppleMediaUrl("https://apple.com.evil.test/a.m4v"))
    }

    @Test
    fun picksStrictMatchOnly() {
        assertEquals("https://video-ssl.itunes.apple.com/clip.m4v", pickAppleMusicVideo(listOf(row()), "Judul", "Artis", 203))
        assertNull(pickAppleMusicVideo(listOf(row(artist = "Orang Lain")), "Judul", "Artis", 200))
        assertNull(pickAppleMusicVideo(listOf(row(name = "Lagu Berbeda")), "Judul", "Artis", 200))
        assertNull(pickAppleMusicVideo(listOf(row(millis = 400_000.0)), "Judul", "Artis", 200))
        assertNull(pickAppleMusicVideo(listOf(row(kind = "song")), "Judul", "Artis", 200))
        assertNull(pickAppleMusicVideo(listOf(row(preview = "https://evil.test/a.m4v")), "Judul", "Artis", 200))
    }
}
