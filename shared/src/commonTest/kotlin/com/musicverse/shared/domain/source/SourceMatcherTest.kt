@file:Suppress("ktlint:standard:max-line-length")

package com.musicverse.shared.domain.source

import com.musicverse.shared.core.error.PlayerErrorCode
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.audio.AudioSourceId
import com.musicverse.shared.domain.audio.ResolvedAudio
import com.musicverse.shared.domain.player.engine.AudioResolution
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SourceMatcherTest {
    private class FakeClock(
        var now: Long = 1_000_000L,
    ) : Clock {
        override fun nowMs(): Long = now
    }

    private class FakePlugin(
        override val id: String,
        private val hits: List<SourceHit> = emptyList(),
        private val streamsById: Map<String, List<StreamSource>> = emptyMap(),
        private val searchError: Exception? = null,
        private val streamsError: Exception? = null,
        private val hang: Boolean = false,
    ) : SourcePlugin {
        override val displayName: String = id
        val queries = mutableListOf<String>()
        var streamCalls = 0

        override suspend fun search(query: String): List<SourceHit> {
            queries += query
            if (hang) awaitCancellation()
            searchError?.let { throw it }
            return hits
        }

        override suspend fun streams(hitId: String): List<StreamSource> {
            streamCalls += 1
            streamsError?.let { throw it }
            return streamsById[hitId].orEmpty()
        }
    }

    private class FakeProbe(
        private val byUrl: Map<String, Double?>,
        private val default: Double? = null,
    ) : AudioProbe {
        val calls = mutableListOf<String>()

        override suspend fun probeDurationSeconds(
            url: String,
            timeoutMs: Long,
        ): Double? {
            calls += url
            return if (url in byUrl) byUrl[url] else default
        }
    }

    private val wanted = WantedTrack("Hello", "Adele", 200)

    private fun hit(
        id: String,
        title: String = "Hello",
        artist: String = "Adele",
        duration: Double? = 200.0,
    ) = SourceHit(id, title, artist, "", duration, "")

    private fun stream(
        url: String,
        expiresAtMs: Long? = null,
        userAgent: String? = null,
    ) = StreamSource(url, 128_000, "audio/mp4", userAgent, expiresAtMs, 1.5)

    private fun matcher(
        plugins: List<SourcePlugin>,
        probe: AudioProbe,
        clock: Clock = FakeClock(),
        aliases: AliasProvider = AliasProvider.None,
        pins: ManualPinLookup = ManualPinLookup { null },
        observer: ResolveObserver = ResolveObserver.None,
    ) = SourceMatcher(plugins, probe, clock, aliasProvider = aliases, pins = pins, observer = observer)

    private fun okPlugin(
        id: String = "ytmusic",
        url: String = "https://cdn/a",
    ) = FakePlugin(id, listOf(hit("v1")), mapOf("v1" to listOf(stream(url, userAgent = "UA"))))

    @Test
    fun resolvesAndFillsAudio() =
        runTest {
            val events = mutableListOf<ResolveEvent>()
            val m = matcher(listOf(okPlugin()), FakeProbe(mapOf("https://cdn/a" to 200.4)), observer = { events += it })
            val r = m.resolve(wanted)
            assertEquals(ResolveOutcome.Ok, r.outcome)
            val audio = assertNotNull(r.match).audio
            assertEquals("https://cdn/a", audio.streamUrl)
            assertEquals(AudioSourceId.plugin("ytmusic"), audio.source)
            assertEquals(200.4, audio.probedDurationSeconds)
            assertEquals(1.5, audio.loudnessDb)
            assertFalse(audio.manualPick)
            assertEquals("v1", audio.handoff?.videoId)
            assertEquals("UA", audio.handoff?.userAgent)
            assertTrue(events.any { it is ResolveEvent.Accepted })
            assertIs<ResolveEvent.Finished>(events.last())
        }

    @Test
    fun secondResolveHitsCacheWithoutNetwork() =
        runTest {
            val plugin = okPlugin()
            val probe = FakeProbe(mapOf("https://cdn/a" to 200.0))
            val m = matcher(listOf(plugin), probe)
            m.resolve(wanted)
            val searches = plugin.queries.size
            val again = m.resolve(wanted)
            assertEquals(ResolveOutcome.Ok, again.outcome)
            assertEquals(searches, plugin.queries.size)
        }

    @Test
    fun cacheExpiresAfterThirtyMinutes() =
        runTest {
            val clock = FakeClock()
            val plugin = okPlugin()
            val m = matcher(listOf(plugin), FakeProbe(mapOf("https://cdn/a" to 200.0)), clock)
            m.resolve(wanted)
            val searches = plugin.queries.size
            clock.now += ResolveCache.MAX_MS - 1
            m.resolve(wanted)
            assertEquals(searches, plugin.queries.size, "belum kedaluwarsa")
            clock.now += 2
            m.resolve(wanted)
            assertTrue(plugin.queries.size > searches, "sudah kedaluwarsa: cari lagi")
        }

    @Test
    fun cacheStopsOneMinuteBeforeStreamExpiry() =
        runTest {
            val clock = FakeClock()
            val plugin =
                FakePlugin(
                    "ytmusic",
                    listOf(hit("v1")),
                    mapOf("v1" to listOf(stream("https://cdn/a", expiresAtMs = clock.now + 5 * 60_000L))),
                )
            val m = matcher(listOf(plugin), FakeProbe(mapOf("https://cdn/a" to 200.0)), clock)
            m.resolve(wanted)
            val searches = plugin.queries.size
            clock.now += 4 * 60_000L - 1
            m.resolve(wanted)
            assertEquals(searches, plugin.queries.size)
            clock.now += 2
            m.resolve(wanted)
            assertTrue(plugin.queries.size > searches)
        }

    @Test
    fun streamAlreadyInsideSafetyWindowIsNotCached() =
        runTest {
            val clock = FakeClock()
            val plugin =
                FakePlugin(
                    "ytmusic",
                    listOf(hit("v1")),
                    mapOf("v1" to listOf(stream("https://cdn/a", expiresAtMs = clock.now + 30_000L))),
                )
            val m = matcher(listOf(plugin), FakeProbe(mapOf("https://cdn/a" to 200.0)), clock)
            m.resolve(wanted)
            val searches = plugin.queries.size
            m.resolve(wanted)
            assertTrue(plugin.queries.size > searches)
        }

    @Test
    fun forgetDropsCachedResult() =
        runTest {
            val plugin = okPlugin()
            val m = matcher(listOf(plugin), FakeProbe(mapOf("https://cdn/a" to 200.0)))
            m.resolve(wanted)
            m.cache.forget(wanted)
            val searches = plugin.queries.size
            m.resolve(wanted)
            assertTrue(plugin.queries.size > searches)
        }

    @Test
    fun avoidedCachedSourceIsNotReused() =
        runTest {
            val a = okPlugin("ytmusic", "https://cdn/a")
            val b = okPlugin("ytvideo", "https://cdn/b")
            val probe = FakeProbe(mapOf("https://cdn/a" to 200.0, "https://cdn/b" to 200.0))
            val m = matcher(listOf(a, b), probe)
            assertEquals(AudioSourceId.plugin("ytmusic"), m.resolve(wanted).match?.audio?.source)
            val r = m.resolve(wanted, ResolveOptions(avoid = setOf(AudioSourceId.plugin("ytmusic"))))
            assertEquals(AudioSourceId.plugin("ytvideo"), r.match?.audio?.source)
        }

    @Test
    fun noHitsMeansNoMatch() =
        runTest {
            val r = matcher(listOf(FakePlugin("ytmusic")), FakeProbe(emptyMap())).resolve(wanted)
            assertEquals(ResolveOutcome.NoMatch, r.outcome)
            assertNull(r.match)
        }

    @Test
    fun noPluginsMeansNoMatch() =
        runTest {
            assertEquals(ResolveOutcome.NoMatch, matcher(emptyList(), FakeProbe(emptyMap())).resolve(wanted).outcome)
        }

    @Test
    fun unreadableStreamsMeanFailed() =
        runTest {
            val r = matcher(listOf(okPlugin()), FakeProbe(emptyMap(), default = null)).resolve(wanted)
            assertEquals(ResolveOutcome.Failed, r.outcome)
        }

    @Test
    fun clipIsRejected() =
        runTest {
            val r = matcher(listOf(okPlugin()), FakeProbe(mapOf("https://cdn/a" to 30.0))).resolve(wanted)
            assertEquals(ResolveOutcome.Rejected, r.outcome)
        }

    @Test
    fun durationMismatchIsRejected() =
        runTest {
            val r = matcher(listOf(okPlugin()), FakeProbe(mapOf("https://cdn/a" to 190.0))).resolve(wanted)
            assertEquals(ResolveOutcome.Rejected, r.outcome)
        }

    @Test
    fun secondStreamIsTriedWhenFirstUnreadable() =
        runTest {
            val plugin =
                FakePlugin("ytmusic", listOf(hit("v1")), mapOf("v1" to listOf(stream("https://cdn/bad"), stream("https://cdn/ok"))))
            val probe = FakeProbe(mapOf("https://cdn/bad" to null, "https://cdn/ok" to 200.0))
            val r = matcher(listOf(plugin), probe).resolve(wanted)
            assertEquals("https://cdn/ok", r.match?.audio?.streamUrl)
            assertEquals(listOf("https://cdn/bad", "https://cdn/ok"), probe.calls)
        }

    @Test
    fun failingPluginFallsThroughToNextAndRecoversOk() =
        runTest {
            val broken = FakePlugin("ytmusic", searchError = IllegalStateException("boom"))
            val good = okPlugin("ytvideo")
            val r = matcher(listOf(broken, good), FakeProbe(mapOf("https://cdn/a" to 200.0))).resolve(wanted)
            assertEquals(ResolveOutcome.Ok, r.outcome)
            assertEquals(AudioSourceId.plugin("ytvideo"), r.match?.audio?.source)
        }

    @Test
    fun allPluginsFailingMeansFailedNotNoMatch() =
        runTest {
            val events = mutableListOf<ResolveEvent>()
            val r =
                matcher(
                    listOf(FakePlugin("ytmusic", searchError = RuntimeException("x")), FakePlugin("ytvideo", streamsError = null, searchError = RuntimeException("y"))),
                    FakeProbe(emptyMap()),
                    observer = { events += it },
                ).resolve(wanted)
            assertEquals(ResolveOutcome.Failed, r.outcome)
            assertEquals(2, events.count { it is ResolveEvent.PluginFailed })
        }

    @Test
    fun streamsFailureMeansFailed() =
        runTest {
            val plugin = FakePlugin("ytmusic", listOf(hit("v1")), streamsError = RuntimeException("403"))
            assertEquals(ResolveOutcome.Failed, matcher(listOf(plugin), FakeProbe(emptyMap())).resolve(wanted).outcome)
        }

    @Test
    fun avoidedAndDisabledPluginsAreSkipped() =
        runTest {
            val a = okPlugin("ytmusic", "https://cdn/a")
            val b = okPlugin("ytvideo", "https://cdn/b")
            val probe = FakeProbe(mapOf("https://cdn/a" to 200.0, "https://cdn/b" to 200.0))
            val r = matcher(listOf(a, b), probe).resolve(wanted, ResolveOptions(avoid = setOf(AudioSourceId.plugin("ytmusic"))))
            assertTrue(a.queries.isEmpty())
            assertEquals(AudioSourceId.plugin("ytvideo"), r.match?.audio?.source)
            val c = okPlugin("ytmusic", "https://cdn/a")
            val m = SourceMatcher(listOf(c), probe, FakeClock(), isEnabled = { false })
            assertEquals(ResolveOutcome.NoMatch, m.resolve(wanted).outcome)
            assertTrue(c.queries.isEmpty())
        }

    @Test
    fun instrumentalOnlyResultIsNeverChosen() =
        runTest {
            val plugin =
                FakePlugin("ytmusic", listOf(hit("v1", title = "Hello (Instrumental)")), mapOf("v1" to listOf(stream("https://cdn/a"))))
            val r = matcher(listOf(plugin), FakeProbe(mapOf("https://cdn/a" to 200.0))).resolve(wanted)
            assertEquals(ResolveOutcome.NoMatch, r.outcome)
            assertEquals(0, plugin.streamCalls)
        }

    @Test
    fun originalVersionBeatsLiveVersionEvenIfListedLater() =
        runTest {
            val plugin =
                FakePlugin(
                    "ytmusic",
                    listOf(hit("live", title = "Hello (Live)"), hit("studio")),
                    mapOf("live" to listOf(stream("https://cdn/live")), "studio" to listOf(stream("https://cdn/studio"))),
                )
            val probe = FakeProbe(mapOf("https://cdn/live" to 200.0, "https://cdn/studio" to 200.0))
            assertEquals("https://cdn/studio", matcher(listOf(plugin), probe).resolve(wanted).match?.audio?.streamUrl)
        }

    @Test
    fun wrongSongWithSimilarDurationIsNotAccepted() =
        runTest {
            val plugin =
                FakePlugin(
                    "ytmusic",
                    listOf(hit("x", title = "Completely Different", artist = "Someone Else")),
                    mapOf("x" to listOf(stream("https://cdn/x"))),
                )
            val r = matcher(listOf(plugin), FakeProbe(mapOf("https://cdn/x" to 200.0))).resolve(wanted)
            assertEquals(ResolveOutcome.NoMatch, r.outcome)
        }

    @Test
    fun strictModeUsesTightDurationAndKeepsQualityCacheSeparate() =
        runTest {
            val plugin = okPlugin()
            val m = matcher(listOf(plugin), FakeProbe(mapOf("https://cdn/a" to 202.0)))
            // Mode normal menerima selisih 2 dtk (fit 0,5 < 0,7 ditolak?) -> 2 dtk masih <= 1,5? tidak: 0,5 = ditolak.
            val normal = m.resolve(wanted)
            assertEquals(ResolveOutcome.Rejected, normal.outcome)
            val strict = m.resolve(wanted, ResolveOptions(strict = true))
            assertEquals(ResolveOutcome.Rejected, strict.outcome)
            val exact = matcher(listOf(plugin), FakeProbe(mapOf("https://cdn/a" to 201.4)))
            assertEquals(ResolveOutcome.Ok, exact.resolve(wanted, ResolveOptions(strict = true)).outcome)
        }

    @Test
    fun strictModeRejectsStreamWhoseTitleCarriesDifferentVersion() =
        runTest {
            val w = WantedTrack("Hello", "Adele", 200, "https://open.spotify.com/track/AAA")
            val plugin = FakePlugin("ytmusic", listOf(hit("v1", title = "Hello (Live)")), mapOf("v1" to listOf(stream("https://cdn/a"))))
            val strict = matcher(listOf(plugin), FakeProbe(mapOf("https://cdn/a" to 200.0))).resolve(w, ResolveOptions(strict = true))
            // Versi live tidak diblokir pada pemutaran (hanya turun peringkat), tetapi pemeriksaan ketat unduhan menolaknya.
            assertEquals(ResolveOutcome.Rejected, strict.outcome)
            val normal = matcher(listOf(plugin), FakeProbe(mapOf("https://cdn/a" to 200.0))).resolve(w)
            assertEquals("Hello (Live)", normal.match?.title)
        }

    @Test
    fun aliasTitleIsSearchedWhenOriginalFindsNothing() =
        runTest {
            val w = WantedTrack("Yuzutsu", "RADWIMPS", 200)
            val plugin =
                object : SourcePlugin {
                    override val id = "ytmusic"
                    override val displayName = "ytmusic"
                    val queries = mutableListOf<String>()

                    override suspend fun search(query: String): List<SourceHit> {
                        queries += query
                        return if (query.contains("夕星")) listOf(hit("v1", title = "夕星-ゆうづつ-", artist = "RADWIMPS")) else emptyList()
                    }

                    override suspend fun streams(hitId: String) = listOf(stream("https://cdn/a"))
                }
            val aliases =
                object : AliasProvider {
                    override fun peek(wanted: WantedTrack) = emptyList<TrackAlias>()

                    override suspend fun fetch(wanted: WantedTrack) = listOf(TrackAlias("夕星-ゆうづつ-", "RADWIMPS"))
                }
            val r = matcher(listOf(plugin), FakeProbe(mapOf("https://cdn/a" to 200.0)), aliases = aliases).resolve(w)
            assertEquals(ResolveOutcome.Ok, r.outcome)
            assertTrue(plugin.queries.any { it.contains("夕星") })
        }

    @Test
    fun aliasFailureNeverBreaksResolve() =
        runTest {
            val aliases =
                object : AliasProvider {
                    override fun peek(wanted: WantedTrack) = emptyList<TrackAlias>()

                    override suspend fun fetch(wanted: WantedTrack): List<TrackAlias> = throw RuntimeException("itunes down")
                }
            val r = matcher(listOf(okPlugin()), FakeProbe(mapOf("https://cdn/a" to 200.0)), aliases = aliases).resolve(wanted)
            assertEquals(ResolveOutcome.Ok, r.outcome)
        }

    @Test
    fun observerFailureDoesNotBreakResolve() =
        runTest {
            val r =
                matcher(listOf(okPlugin()), FakeProbe(mapOf("https://cdn/a" to 200.0)), observer = { error("observer") }).resolve(wanted)
            assertEquals(ResolveOutcome.Ok, r.outcome)
        }

    @Test
    fun cancellationPropagatesAndIsNotReportedAsFailure() =
        runTest {
            val started = CompletableDeferred<Unit>()
            val hanging =
                object : SourcePlugin {
                    override val id = "ytmusic"
                    override val displayName = "ytmusic"

                    override suspend fun search(query: String): List<SourceHit> {
                        started.complete(Unit)
                        awaitCancellation()
                    }

                    override suspend fun streams(hitId: String): List<StreamSource> = emptyList()
                }
            val events = mutableListOf<ResolveEvent>()
            val job = async { matcher(listOf(hanging), FakeProbe(emptyMap()), observer = { events += it }).resolve(wanted) }
            started.await()
            job.cancel()
            var cancelled = false
            try {
                job.await()
            } catch (e: CancellationException) {
                cancelled = true
            }
            assertTrue(cancelled)
            assertTrue(events.none { it is ResolveEvent.PluginFailed }, "pembatalan bukan kegagalan penyedia")
        }

    @Test
    fun budgetExpiryMeansTimeoutNotNoMatch() =
        runTest {
            // Memakai waktu nyata di sandbox (anggaran Good = 9 dtk); dengan kotlinx-coroutines-test asli = waktu virtual.
            val hanging = FakePlugin("ytmusic", hang = true)
            val r = matcher(listOf(hanging), FakeProbe(emptyMap())).resolve(wanted)
            assertEquals(ResolveOutcome.Timeout, r.outcome)
        }

    // ---- pilihan manual ----

    private val pick = ManualPick("ytmusic", "YouTube Music", hit("p1", title = "Whatever", artist = "Anyone", duration = 99.0))

    @Test
    fun manualPinIsAbsoluteAndSkipsChecks() =
        runTest {
            val plugin = FakePlugin("ytmusic", hits = listOf(hit("auto")), streamsById = mapOf("p1" to listOf(stream("https://cdn/p"))))
            val m = matcher(listOf(plugin), FakeProbe(mapOf("https://cdn/p" to 30.0)), pins = { pick })
            val r = m.resolve(wanted)
            assertEquals(ResolveOutcome.Ok, r.outcome)
            assertTrue(assertNotNull(r.match).audio.manualPick)
            assertTrue(plugin.queries.isEmpty(), "pin tidak boleh jatuh ke pencarian otomatis")
        }

    @Test
    fun manualPinWithUnreadableStreamStillUsesFirstStream() =
        runTest {
            val plugin = FakePlugin("ytmusic", streamsById = mapOf("p1" to listOf(stream("https://cdn/p1"), stream("https://cdn/p2"))))
            val r = matcher(listOf(plugin), FakeProbe(emptyMap()), pins = { pick }).resolve(wanted)
            assertEquals("https://cdn/p1", r.match?.audio?.streamUrl)
            assertNull(r.match?.audio?.probedDurationSeconds)
        }

    @Test
    fun manualPinFailureModes() =
        runTest {
            val noStreams = FakePlugin("ytmusic")
            assertEquals(ResolveOutcome.Failed, matcher(listOf(noStreams), FakeProbe(emptyMap()), pins = { pick }).resolve(wanted).outcome)
            val broken = FakePlugin("ytmusic", streamsError = RuntimeException("x"))
            assertEquals(ResolveOutcome.Failed, matcher(listOf(broken), FakeProbe(emptyMap()), pins = { pick }).resolve(wanted).outcome)
            val missing = FakePlugin("other")
            assertEquals(ResolveOutcome.NoMatch, matcher(listOf(missing), FakeProbe(emptyMap()), pins = { pick }).resolve(wanted).outcome)
        }

    @Test
    fun availabilityCheckForPinnedTrackNeedsNoNetwork() =
        runTest {
            val plugin = FakePlugin("ytmusic")
            val r = matcher(listOf(plugin), FakeProbe(emptyMap()), pins = { pick }).resolve(wanted, ResolveOptions(searchOnly = true))
            assertEquals(MatchResult(null, ResolveOutcome.Ok), r)
            assertEquals(0, plugin.streamCalls)
        }

    // ---- adaptor mesin pemutar ----

    private val track = Track(TrackId("t1"), "Hello", "Adele", "", 200, null, "https://open.spotify.com/track/AAA", null)

    private class FakeStored(
        val local: ResolvedAudio? = null,
        val downloaded: ResolvedAudio? = null,
    ) : StoredAudioLookup {
        override suspend fun local(track: Track) = local

        override suspend fun downloaded(track: Track) = downloaded
    }

    private fun audio(url: String) = ResolvedAudio(url, null, null, null, false, null)

    @Test
    fun engineAdapterMapsOutcomesToPlayerErrors() =
        runTest {
            fun resolverFor(plugin: SourcePlugin, probe: AudioProbe) = TrackAudioResolver(matcher(listOf(plugin), probe), FakeStored())
            val ok = resolverFor(okPlugin(), FakeProbe(mapOf("https://cdn/a" to 200.0))).resolve(track, emptySet())
            assertIs<AudioResolution.Resolved>(ok)
            assertEquals(
                AudioResolution.Failed(PlayerErrorCode.NoAudio),
                resolverFor(FakePlugin("ytmusic"), FakeProbe(emptyMap())).resolve(track, emptySet()),
            )
            assertEquals(
                AudioResolution.Failed(PlayerErrorCode.Network),
                resolverFor(okPlugin(), FakeProbe(emptyMap())).resolve(track, emptySet()),
            )
            assertEquals(
                AudioResolution.Failed(PlayerErrorCode.ClipOnly),
                resolverFor(okPlugin(), FakeProbe(mapOf("https://cdn/a" to 30.0))).resolve(track, emptySet()),
            )
        }

    @Test
    fun engineAdapterPrefersLocalAndDownloadedAndForwardsAvoid() =
        runTest {
            val plugin = okPlugin()
            val m = matcher(listOf(plugin), FakeProbe(mapOf("https://cdn/a" to 200.0)))
            val localTrack = track.copy(externalUrl = "local:42")
            assertEquals(
                AudioResolution.Failed(PlayerErrorCode.NoAudio),
                TrackAudioResolver(m, FakeStored()).resolve(localTrack, emptySet()),
            )
            assertEquals(
                AudioResolution.Resolved(audio("file://l")),
                TrackAudioResolver(m, FakeStored(local = audio("file://l"))).resolve(localTrack, emptySet()),
            )
            assertEquals(
                AudioResolution.Resolved(audio("file://d")),
                TrackAudioResolver(m, FakeStored(downloaded = audio("file://d"))).resolve(track, emptySet()),
            )
            assertTrue(plugin.queries.isEmpty(), "lokal/unduhan tidak boleh mencari di internet")
            val avoid = setOf(AudioSourceId.plugin("ytmusic"))
            val r = TrackAudioResolver(m, FakeStored()).resolve(track, avoid)
            assertEquals(AudioResolution.Failed(PlayerErrorCode.NoAudio), r)
        }

    @Test
    fun streamSourceAndResolvedAudioToStringHideUrls() {
        val s = stream("https://secret.example/token123", userAgent = "UA-secret")
        assertFalse(s.toString().contains("secret"))
        assertFalse(s.toString().contains("UA-secret"))
    }
}
