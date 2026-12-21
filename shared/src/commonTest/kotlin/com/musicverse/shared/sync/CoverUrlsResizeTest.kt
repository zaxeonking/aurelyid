package com.musicverse.shared.sync

import com.musicverse.shared.sync.remote.CoverFallbackResolver
import com.musicverse.shared.sync.remote.CoverLookup
import com.musicverse.shared.sync.remote.coverKeyText
import com.musicverse.shared.sync.remote.resizeCoverUrl
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CoverUrlsResizeTest {
    @Test
    fun googleWxHAndSizeForms() {
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w226-h226-l90-rj",
            resizeCoverUrl("https://lh3.googleusercontent.com/abc=w60-h60-l90-rj", 226),
        )
        assertEquals(
            "https://yt3.ggpht.com/abc=s544-c-k-c0x00ffffff-no-rj",
            resizeCoverUrl("https://yt3.ggpht.com/abc=s88-c-k-c0x00ffffff-no-rj", 544),
        )
    }

    @Test
    fun deezerItunesSpotifyVariants() {
        assertEquals(
            "https://cdn-images.dzcdn.net/images/cover/0a1b2c/544x544-000000-80-0-0.jpg",
            resizeCoverUrl("https://cdn-images.dzcdn.net/images/cover/0a1b2c/250x250-000000-80-0-0.jpg", 544),
        )
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music/x/y/cover.jpg/544x544bb.jpg",
            resizeCoverUrl("https://is1-ssl.mzstatic.com/image/thumb/Music/x/y/cover.jpg/100x100bb.jpg", 544),
        )
        assertEquals(
            "https://i.scdn.co/image/ab67616d00001e02deadbeef",
            resizeCoverUrl("https://i.scdn.co/image/ab67616d0000b273deadbeef", 226),
        )
    }

    @Test
    fun sizeVariantsShareOneKey() {
        val a = coverKeyText("https://lh3.googleusercontent.com/abc=w60-h60-l90-rj")
        val b = coverKeyText("https://lh3.googleusercontent.com/abc=w544-h544-l90-rj")
        assertEquals(a, b)
        assertNull(resizeCoverUrl(null, 544))
    }

    @Test
    fun fallbackResolverMemoizesMissAndSkipsFailures() =
        runTest {
            var calls = 0
            val miss = CoverLookup { _, _ -> calls++; null }
            val resolver = CoverFallbackResolver(listOf(miss))
            assertNull(resolver.resolve("Judul", "Artis"))
            assertNull(resolver.resolve("Judul", "Artis"))
            assertEquals(1, calls)

            var tries = 0
            val flaky = CoverLookup { _, _ -> tries++; if (tries == 1) error("net") else "https://x/y.jpg" }
            val r2 = CoverFallbackResolver(listOf(flaky))
            assertNull(r2.resolve("A", "B"))
            assertEquals("https://x/y.jpg", r2.resolve("A", "B"))
        }
}
