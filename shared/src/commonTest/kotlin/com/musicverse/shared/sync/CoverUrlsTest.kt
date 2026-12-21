package com.musicverse.shared.sync

import com.musicverse.shared.sync.remote.tidyCoverUrl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CoverUrlsTest {
    @Test
    fun googleThumbnailIsEnlarged() {
        assertEquals(
            "https://lh3.googleusercontent.com/abc123=w544-h544-l90-rj",
            tidyCoverUrl("https://lh3.googleusercontent.com/abc123=w60-h60-l90-rj"),
        )
    }

    @Test
    fun maxresFallsBackToHq() {
        assertEquals(
            "https://i.ytimg.com/vi/xyz/hqdefault.jpg",
            tidyCoverUrl("https://i.ytimg.com/vi/xyz/maxresdefault.jpg?sqp=1"),
        )
    }

    @Test
    fun otherUrlsAreKeptAndBlankIsNull() {
        assertEquals("https://i.scdn.co/image/ab67", tidyCoverUrl("https://i.scdn.co/image/ab67"))
        assertNull(tidyCoverUrl("  "))
        assertNull(tidyCoverUrl(null))
    }
}
