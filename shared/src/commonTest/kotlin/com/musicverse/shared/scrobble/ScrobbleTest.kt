package com.musicverse.shared.scrobble

import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun track(
    id: String = "t1",
    duration: Int? = 200,
    artist: String = "Daft Punk, Pharrell",
) = Track(TrackId(id), "Get Lucky", artist, "RAM", duration, null, null, null)

class Md5Test {
    @Test
    fun knownVectors() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", md5Hex(""))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", md5Hex("abc"))
        assertEquals("f96b697d7cb7938d525a2f31aaf161d0", md5Hex("message digest"))
        assertEquals(
            "57edf4a22be3c955ac49da2e2107b67a",
            md5Hex("12345678901234567890123456789012345678901234567890123456789012345678901234567890"),
        )
    }

    @Test
    fun paddingBoundaries() {
        // 55 dan 56 byte = batas padding satu/dua blok.
        assertEquals("ef1772b6dff9a122358552954ad0df65", md5Hex("a".repeat(55)))
        assertEquals("3b0c8ac703f828b04c6c197006d17218", md5Hex("a".repeat(56)))
    }

    @Test
    fun lastFmSignatureSortsAndIgnoresFormat() {
        val sig = lastFmSignature(mapOf("method" to "m", "api_key" to "k", "format" to "json", "artist" to "A"), "S")
        assertEquals(md5Hex("api_keykartistAmethodmS"), sig)
    }
}

class ScrobbleRulesTest {
    @Test
    fun thresholdIsHalfCappedAtFourMinutes() {
        val r = ScrobbleRules()
        assertEquals(100_000L, r.thresholdMs(200))
        assertEquals(240_000L, r.thresholdMs(900))
        assertNull(r.thresholdMs(29))
        assertNull(r.thresholdMs(null))
        assertNull(r.thresholdMs(0))
    }
}

class ScrobbleTrackerTest {
    private fun tracker() = ScrobbleTracker()

    @Test
    fun announcesThenSubmitsOnceAfterThreshold() {
        val t = tracker()
        val a = track()
        assertEquals(listOf<ScrobbleAction>(ScrobbleAction.NowPlaying(a)), t.update(a, true, 0, 1_000_000))
        assertEquals(emptyList(), t.update(a, true, 99_000, 1_099_000))
        val hit = t.update(a, true, 100_000, 1_100_000)
        assertEquals(listOf<ScrobbleAction>(ScrobbleAction.Submit(ScrobbleCandidate(a, 1_000))), hit)
        assertEquals(emptyList(), t.update(a, true, 150_000, 1_150_000))
    }

    @Test
    fun pausedTimeDoesNotCount() {
        val t = tracker()
        val a = track()
        t.update(a, true, 0, 0)
        t.update(a, true, 60_000, 60_000)
        t.update(a, false, 60_000, 60_000)
        // 10 menit jeda
        assertEquals(emptyList(), t.update(a, false, 660_000, 660_000))
        assertEquals(emptyList(), t.update(a, true, 660_000, 660_000))
        // 39 dtk lagi = 99 dtk total: belum
        assertEquals(emptyList(), t.update(a, true, 699_000, 699_000))
        assertTrue(t.update(a, true, 700_000, 700_000).any { it is ScrobbleAction.Submit })
    }

    @Test
    fun skippingEarlyDoesNotSubmit() {
        val t = tracker()
        val a = track("a")
        val b = track("b")
        t.update(a, true, 0, 0)
        t.update(a, true, 20_000, 20_000)
        val next = t.update(b, true, 20_000, 20_000)
        assertEquals(listOf<ScrobbleAction>(ScrobbleAction.NowPlaying(b)), next)
    }

    @Test
    fun shortOrUnknownDurationNeverSubmits() {
        val t = tracker()
        val short = track(duration = 25)
        t.update(short, true, 0, 0)
        assertTrue(t.update(short, true, 500_000, 500_000).none { it is ScrobbleAction.Submit })
        val unknown = track("u", duration = null)
        t.update(unknown, true, 500_000, 500_000)
        assertTrue(t.update(unknown, true, 900_000, 900_000).none { it is ScrobbleAction.Submit })
        // durasi dari mesin dipakai bila lagu tak punya
        val t2 = tracker()
        t2.update(unknown, true, 0, 0, durationSecondsOverride = 100)
        assertTrue(t2.update(unknown, true, 50_000, 50_000, durationSecondsOverride = 100).any { it is ScrobbleAction.Submit })
    }

    @Test
    fun repeatOneStartsNewRoundAfterFullLength() {
        val t = tracker()
        val a = track(duration = 60)
        t.update(a, true, 0, 0)
        assertEquals(1, t.update(a, true, 30_000, 30_000).count { it is ScrobbleAction.Submit })
        // Total terdengar >= durasi = putaran baru dengan waktu mulai baru.
        val restart = t.update(a, true, 60_000, 60_000)
        assertTrue(restart.any { it is ScrobbleAction.NowPlaying })
        val second = t.update(a, true, 90_000, 90_000).filterIsInstance<ScrobbleAction.Submit>()
        assertEquals(1, second.size)
        assertEquals(60L, second.single().candidate.startedAtSeconds)
    }

    @Test
    fun nullTrackResets() {
        val t = tracker()
        val a = track()
        t.update(a, true, 0, 0)
        t.update(null, false, 50_000, 50_000)
        // lagu yang sama mulai lagi: putaran baru, waktu lama tidak terbawa
        t.update(a, true, 60_000, 60_000)
        assertTrue(t.update(a, true, 110_000, 110_000).none { it is ScrobbleAction.Submit })
    }
}

class ScrobbleQueueTest {
    @Test
    fun roundTripAndDedupeById() =
        runTest {
            val q = PendingScrobbleQueue(InMemoryKeyValueStore())
            val e = PendingScrobble("x", ScrobbleProvider.LastFm, "A", "T", "Al", 100, 5L)
            q.add(listOf(e, e.copy(id = "y", provider = ScrobbleProvider.ListenBrainz, album = null, durationSeconds = null)))
            q.add(listOf(e.copy(attempts = 2)))
            val all = q.all()
            assertEquals(listOf("y", "x"), all.map { it.id })
            assertEquals(2, all.last().attempts)
            assertNull(all.first().album)
            q.remove("x")
            assertEquals(listOf("y"), q.all().map { it.id })
            q.removeProvider(ScrobbleProvider.ListenBrainz)
            assertTrue(q.all().isEmpty())
        }

    @Test
    fun corruptDataReadsAsEmptyAndCapDropsOldest() =
        runTest {
            val store = InMemoryKeyValueStore()
            store.set(SCROBBLE_PENDING_KEY, "{not json")
            val q = PendingScrobbleQueue(store)
            assertTrue(q.all().isEmpty())
            q.add((0 until MAX_PENDING_SCROBBLES + 5).map { PendingScrobble("id$it", ScrobbleProvider.LastFm, "A", "T", null, null, it.toLong()) })
            val all = q.all()
            assertEquals(MAX_PENDING_SCROBBLES, all.size)
            assertEquals("id5", all.first().id)
        }

    @Test
    fun backoffDoublesAndCaps() {
        assertEquals(30_000L, nextAttemptDelayMs(1))
        assertEquals(60_000L, nextAttemptDelayMs(2))
        assertEquals(MAX_RETRY_MS, nextAttemptDelayMs(40))
        assertEquals(90_000L, nextAttemptDelayMs(1, retryAfterMs = 90_000L))
    }
}

class ListenBodyTest {
    @Test
    fun playingNowHasNoTimestamp() {
        val body = listenBody("playing_now", "A", "T", null, 100, listenedAt = 123)
        assertFalse(body.contains("listened_at"))
        assertTrue(body.contains("\"listen_type\":\"playing_now\""))
        assertTrue(body.contains("\"duration_ms\":100000"))
        assertFalse(body.contains("release_name"))
    }

    @Test
    fun singleCarriesTimestampAndAlbum() {
        val body = listenBody("single", "A", "T", "Al", null, 123)
        assertTrue(body.contains("\"listened_at\":123"))
        assertTrue(body.contains("\"release_name\":\"Al\""))
        assertFalse(body.contains("duration_ms"))
    }
}

class ScrobbleServiceTest {
    private class Fake(
        override val provider: ScrobbleProvider,
        var next: FailureKind? = null,
    ) : ScrobbleClient {
        val scrobbled = mutableListOf<PendingScrobble>()
        val nowPlayed = mutableListOf<String>()

        override suspend fun nowPlaying(artist: String, title: String, album: String?, durationSeconds: Int?): SubmitResult {
            nowPlayed += "$artist-$title"
            return SubmitResult()
        }

        override suspend fun scrobble(entry: PendingScrobble): SubmitResult {
            if (next == null) scrobbled += entry
            return SubmitResult(next)
        }
    }

    private class FakeClock(
        var now: Long = 1_000_000_000L,
    ) : Clock {
        override fun nowMs() = now
    }

    private fun TestScope2.service(fake: Fake, clock: FakeClock, mono: () -> Long) =
        ScrobbleService(scope, queue, { ScrobbleConfig() }, { listOf(fake) }, clock, mono)

    private class TestScope2(
        val scope: CoroutineScope,
        val queue: PendingScrobbleQueue,
    )

    @Test
    fun scrobblesSendNowPlayingThenSubmitWithPrimaryArtist() =
        runTest {
            val fake = Fake(ScrobbleProvider.LastFm)
            val clock = FakeClock()
            var mono = 0L
            val q = PendingScrobbleQueue(InMemoryKeyValueStore())
            val svc = TestScope2(CoroutineScope(UnconfinedTestDispatcher(testScheduler)), q).service(fake, clock) { mono }
            val a = track()
            svc.onPlayer(a, true)
            mono = 100_000
            clock.now += 100_000
            svc.onPlayer(a, true)
            assertEquals(listOf("Daft Punk-Get Lucky"), fake.nowPlayed)
            assertEquals(1, fake.scrobbled.size)
            assertEquals("Daft Punk", fake.scrobbled.single().artist)
            assertEquals(1_000_000L, fake.scrobbled.single().timestampSeconds)
            assertTrue(q.all().isEmpty())
        }

    @Test
    fun retryKeepsEntryWithBackoffThenDeliversLater() =
        runTest {
            val fake = Fake(ScrobbleProvider.ListenBrainz, next = FailureKind.Retry)
            val clock = FakeClock()
            var mono = 0L
            val q = PendingScrobbleQueue(InMemoryKeyValueStore())
            val svc = TestScope2(CoroutineScope(UnconfinedTestDispatcher(testScheduler)), q).service(fake, clock) { mono }
            val a = track()
            svc.onPlayer(a, true)
            mono = 100_000
            svc.onPlayer(a, true)
            val pending = q.all().single()
            assertEquals(1, pending.attempts)
            assertTrue(pending.nextAttemptAtMs > clock.now)

            fake.next = null
            svc.flush() // belum jatuh tempo
            assertTrue(fake.scrobbled.isEmpty())
            clock.now += 31_000
            svc.flush()
            assertEquals(1, fake.scrobbled.size)
            assertTrue(q.all().isEmpty())
        }

    @Test
    fun authFailureDropsEntryAndFlagsProvider() =
        runTest {
            val fake = Fake(ScrobbleProvider.LastFm, next = FailureKind.Auth)
            val clock = FakeClock()
            var mono = 0L
            val q = PendingScrobbleQueue(InMemoryKeyValueStore())
            val svc = TestScope2(CoroutineScope(UnconfinedTestDispatcher(testScheduler)), q).service(fake, clock) { mono }
            val a = track()
            svc.onPlayer(a, true)
            mono = 100_000
            svc.onPlayer(a, true)
            assertTrue(q.all().isEmpty())
            assertEquals(setOf(ScrobbleProvider.LastFm), svc.needsLogin.value)
        }
}
