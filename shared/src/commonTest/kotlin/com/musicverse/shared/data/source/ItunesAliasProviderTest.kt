@file:Suppress("ktlint:standard:max-line-length")

package com.musicverse.shared.data.source

import com.musicverse.shared.data.remote.ItunesApi
import com.musicverse.shared.data.remote.Reply
import com.musicverse.shared.data.remote.fakeApiHttp
import com.musicverse.shared.domain.source.TrackAlias
import com.musicverse.shared.domain.source.WantedTrack
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ItunesAliasProviderTest {
    private fun song(
        name: String,
        artist: String,
        millis: Int,
    ) = """{"wrapperType":"track","trackName":"$name","artistName":"$artist","trackTimeMillis":$millis}"""

    private fun body(vararg rows: String) = """{"results":[${rows.joinToString(",")}]}"""

    private val wanted = WantedTrack("Yuzutsu", "RADWIMPS", 200)

    @Test
    fun keepsOnlySameDurationAndMatchingOrScriptGapArtist() =
        runTest {
            val requests = mutableListOf<String>()
            val reply =
                body(
                    song("夕星", "ラッドウィンプス", 200_000),
                    song("Yuzutsu (Other)", "RADWIMPS", 210_000),
                    song("Something", "Someone Else", 200_000),
                    song("Yuzutsu Alt", "Radwimps", 201_900),
                )
            val provider = ItunesAliasProvider(ItunesApi(fakeApiHttp(requests) { Reply(reply) }))

            val aliases = provider.fetch(wanted)

            assertEquals(listOf(TrackAlias("夕星", "ラッドウィンプス"), TrackAlias("Yuzutsu Alt", "Radwimps")), aliases)
            assertEquals(3, requests.size)
            assertEquals(listOf("us", "jp", "kr"), requests.map { it.substringAfter("country=").substringBefore('&') })
        }

    @Test
    fun skipsTheOriginalTitleAndDuplicatesAcrossStorefronts() =
        runTest {
            val reply = body(song("yuzutsu", "radwimps", 200_000), song("夕星", "ラッドウィンプス", 200_000))
            val provider = ItunesAliasProvider(ItunesApi(fakeApiHttp { Reply(reply) }))
            assertEquals(listOf(TrackAlias("夕星", "ラッドウィンプス")), provider.fetch(wanted))
        }

    @Test
    fun withoutExpectedDurationNothingIsRequested() =
        runTest {
            val requests = mutableListOf<String>()
            val provider = ItunesAliasProvider(ItunesApi(fakeApiHttp(requests) { Reply(body()) }))
            assertEquals(emptyList(), provider.fetch(WantedTrack("Yuzutsu", "RADWIMPS", null)))
            assertTrue(requests.isEmpty())
        }

    @Test
    fun capsAtSixAliases() =
        runTest {
            val rows = (1..8).map { song("Nama$it", "RADWIMPS", 200_000) }.toTypedArray()
            val provider = ItunesAliasProvider(ItunesApi(fakeApiHttp { Reply(body(*rows)) }))
            assertEquals(6, provider.fetch(wanted).size)
        }

    @Test
    fun resultsAreCachedAndPeekableButFailuresAreNot() =
        runTest {
            val requests = mutableListOf<String>()
            var failing = true
            val reply = body(song("夕星", "ラッドウィンプス", 200_000))
            val provider =
                ItunesAliasProvider(
                    ItunesApi(
                        fakeApiHttp(requests) { if (failing) Reply("", HttpStatusCode.InternalServerError) else Reply(reply) },
                    ),
                )

            assertEquals(emptyList(), provider.fetch(wanted))
            assertEquals(emptyList(), provider.peek(wanted))
            assertEquals(3, requests.size)

            failing = false
            val ok = provider.fetch(wanted)
            assertEquals(1, ok.size)
            assertEquals(6, requests.size)
            assertEquals(ok, provider.peek(wanted))

            // Dari cache: tanpa permintaan baru.
            assertEquals(ok, provider.fetch(wanted))
            assertEquals(6, requests.size)
        }

    @Test
    fun anEmptyButSuccessfulAnswerIsCachedToo() =
        runTest {
            val requests = mutableListOf<String>()
            val provider = ItunesAliasProvider(ItunesApi(fakeApiHttp(requests) { Reply(body()) }))
            assertEquals(emptyList(), provider.fetch(wanted))
            assertEquals(emptyList(), provider.fetch(wanted))
            assertEquals(3, requests.size)
        }
}
