package com.musicverse.shared.domain.source

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.download.DownloadQuality
import com.musicverse.shared.domain.download.run.DownloadSourceRequest
import com.musicverse.shared.domain.download.run.DownloadSourceResult
import com.musicverse.shared.domain.download.run.SourceFailureKind
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class DownloadAudioResolverTest {
    private val clock =
        object : Clock {
            override fun nowMs(): Long = 1_000_000L
        }
    private val track = Track(TrackId("t"), "Lagu Bagus", "Artis Hebat", "", 200, null, null, null)
    private val request = DownloadSourceRequest(track, emptySet(), DownloadQuality.High, false)

    private class Plugin(
        private val hits: List<SourceHit>,
    ) : SourcePlugin {
        override val id = "ytmusic"
        override val displayName = "YT"

        override suspend fun search(query: String) = hits

        override suspend fun streams(hitId: String) =
            listOf(StreamSource("https://direct.test/a", 128_000, "audio/mp4", "UA/1", null, null))
    }

    private fun resolver(
        hits: List<SourceHit>,
        probe: Double? = 200.0,
    ) = DownloadAudioResolver(
        SourceMatcher(
            plugins = listOf(Plugin(hits)),
            probe = AudioProbe { _, _ -> probe },
            clock = clock,
            preparer = PlayableUrlPreparer { "http://127.0.0.1:1/proxy" },
        ),
    )

    private val goodHit = SourceHit("v1", "Lagu Bagus", "Artis Hebat", "", 200.0, "https://c.test/x.jpg")

    @Test
    fun foundCarriesDirectUrlNotProxyUrl() =
        runTest {
            val found = assertIs<DownloadSourceResult.Found>(resolver(listOf(goodHit)).resolve(request))
            assertEquals("https://direct.test/a", found.source.url)
            assertEquals("UA/1", found.source.userAgent)
            assertEquals(200.0, found.source.remoteSeconds)
            assertEquals("https://c.test/x.jpg", found.source.coverUrl)
        }

    @Test
    fun noCandidatesIsNoAudio() =
        runTest {
            val failed = assertIs<DownloadSourceResult.Failed>(resolver(emptyList()).resolve(request))
            assertEquals(SourceFailureKind.NoAudio, failed.kind)
        }

    @Test
    fun unreadableStreamIsTransient() =
        runTest {
            val failed = assertIs<DownloadSourceResult.Failed>(resolver(listOf(goodHit), probe = null).resolve(request))
            assertEquals(SourceFailureKind.Transient, failed.kind)
        }

    @Test
    fun clipIsClipOnly() =
        runTest {
            val failed = assertIs<DownloadSourceResult.Failed>(resolver(listOf(goodHit), probe = 30.0).resolve(request))
            assertEquals(SourceFailureKind.ClipOnly, failed.kind)
        }
}
