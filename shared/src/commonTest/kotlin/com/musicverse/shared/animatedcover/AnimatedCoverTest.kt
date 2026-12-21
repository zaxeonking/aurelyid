package com.musicverse.shared.animatedcover

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.remote.Reply
import com.musicverse.shared.data.remote.fakeApiHttp
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private class FakeClock(var now: Long = 1_000_000_000_000L) : Clock {
    override fun nowMs() = now
}

// JWT dengan payload {"iss":"AMPWebPlay","exp":4102444800} (header/tanda tangan dummy).
private const val TEST_JWT = "eyJhbGciOiJFUzI1NiJ9.eyJpc3MiOiJBTVBXZWJQbGF5IiwiZXhwIjo0MTAyNDQ0ODAwfQ.c2ln"

class AnimatedCoverTest {
    private fun apple(requests: MutableList<String>) =
        fakeApiHttp(requests) { url ->
            when {
                url.endsWith("/us/browse") -> Reply("<script src=\"/assets/index-abc123.js\"></script>")
                url.endsWith("/assets/index-abc123.js") -> Reply("var t=\"$TEST_JWT\";")
                "/search?" in url ->
                    Reply(
                        """{"results":{"albums":{"data":[
                          {"id":"1","attributes":{"name":"Lain","artistName":"Orang Lain"}},
                          {"id":"42","attributes":{"name":"Album Bagus (Deluxe)","artistName":"Penyanyi"}}]}}}""",
                    )
                "/albums/42" in url ->
                    Reply(
                        """{"data":[{"attributes":{"editorialVideo":{
                          "motionDetailTall":{"video":"https://v/tall.m3u8"},
                          "motionSquareVideo1x1":{"video":"https://v/square.m3u8"}}}}]}""",
                    )
                else -> Reply("{}", io.ktor.http.HttpStatusCode.NotFound)
            }
        }

    @Test
    fun appleFindsSquareVideoOfMatchingAlbum() =
        runTest {
            val requests = mutableListOf<String>()
            val http = apple(requests)
            val source = AppleAnimatedCoverSource(http, AppleTokenProvider(http, FakeClock()))
            val cover = source.find("Lagu", "Penyanyi", "Album Bagus")
            assertNotNull(cover)
            assertEquals("https://v/square.m3u8", cover.videoUrl)
        }

    @Test
    fun appleFallsBackToTallVideoWhenNoSquare() =
        runTest {
            val http =
                fakeApiHttp { url ->
                    when {
                        url.endsWith("/us/browse") -> Reply("<script src=\"/assets/index-abc123.js\"></script>")
                        url.endsWith("/assets/index-abc123.js") -> Reply("var t=\"$TEST_JWT\";")
                        "/search?" in url -> Reply("""{"results":{"albums":{"data":[{"id":"42","attributes":{"name":"Album Bagus","artistName":"Penyanyi"}}]}}}""")
                        "/albums/42" in url -> Reply("""{"data":[{"attributes":{"editorialVideo":{"motionTallVideo3x4":{"video":"https://v/tall.m3u8"}}}}]}""")
                        else -> Reply("{}", io.ktor.http.HttpStatusCode.NotFound)
                    }
                }
            val source = AppleAnimatedCoverSource(http, AppleTokenProvider(http, FakeClock()))
            assertEquals("https://v/tall.m3u8", source.find("Lagu", "Penyanyi", "Album Bagus")?.videoUrl)
        }

    @Test
    fun appleReturnsNullWhenNoAlbumMatches() =
        runTest {
            val http = apple(mutableListOf())
            val source = AppleAnimatedCoverSource(http, AppleTokenProvider(http, FakeClock()))
            assertNull(source.find("Lagu", "Penyanyi", "Album Lain Sekali"))
        }

    @Test
    fun repositoryMemoizesMissUntilTtlButRetriesFailures() =
        runTest {
            val clock = FakeClock()
            var calls = 0
            val repo = AnimatedCoverRepository(listOf(AnimatedCoverSource { _, _, _ -> calls++; null }), clock, missTtlMs = 1000)
            assertNull(repo.find("a", "b", "c"))
            assertNull(repo.find("a2", "b", "c")) // album sama = kunci sama
            assertEquals(1, calls)
            clock.now += 2000
            repo.find("a", "b", "c")
            assertEquals(2, calls)

            var n = 0
            val flaky = AnimatedCoverSource { _, _, _ -> if (n++ == 0) error("net") else AnimatedCover("https://v/x.m3u8", "t") }
            val r2 = AnimatedCoverRepository(listOf(flaky), clock)
            assertNull(r2.find("a", "b", "c"))
            assertNotNull(r2.find("a", "b", "c"))
        }
}
