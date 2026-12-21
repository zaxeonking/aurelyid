package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.network.NetworkStatus
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.data.storage.KvLyricSettings
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Tes `LyricsLoader` (17.5), `InMemoryLyricsCache`, dan `lyricSyncFlow`. Harapan diturunkan dari `useLyrics.ts`,
 * `lyricsCache.ts`, `useLyricTiming.ts`. Kotlin belum dikompilasi/dijalankan.
 */
class LyricsLoaderTest {
    private fun track(
        title: String = "Hello",
        artist: String = "Adele",
        duration: Int? = 200,
    ) = Track(TrackId("id-$title"), title, artist, "25", duration, null, null, null)

    private fun lrc(n: Int): String =
        (0 until n).joinToString("\n") { i -> "[00:${(i * 5).toString().padStart(2, '0')}.00]Baris ${i + 1}" }

    private class Clk(
        var now: Long = 1_000,
    ) : Clock {
        override fun nowMs(): Long = now
    }

    private class Net(
        var online: Boolean = true,
    ) : NetworkStatus {
        override fun isOnline(): Boolean = online
    }

    private class Records(
        var response: AppResult<List<LyricCandidate>> = Outcome.Ok(emptyList()),
    ) : LyricRecordSource {
        var calls = 0

        override suspend fun lrclib(lookup: LyricsLookup): AppResult<List<LyricCandidate>> {
            calls += 1
            return response
        }

        override suspend fun netease(lookup: LyricsLookup): AppResult<List<LyricCandidate>> = Outcome.Ok(emptyList())

        override suspend fun ovh(lookup: LyricsLookup): AppResult<List<LyricCandidate>> = Outcome.Ok(emptyList())
    }

    private class Offline(
        var stored: LyricsResult? = null,
    ) : OfflineLyricsStore {
        var reads = 0
        val saved = mutableListOf<LyricsResult>()

        override suspend fun read(track: Track): LyricsResult? {
            reads += 1
            return stored
        }

        override suspend fun save(
            track: Track,
            result: LyricsResult,
        ) {
            saved += result
        }
    }

    private class Rig(
        val records: Records = Records(),
        val offline: Offline = Offline(),
        val cache: InMemoryLyricsCache = InMemoryLyricsCache(),
        val net: Net = Net(),
        val clock: Clk = Clk(),
        val settings: KvLyricSettings = KvLyricSettings(InMemoryKeyValueStore(), clock),
    ) {
        private val noYt =
            object : YtMusicLyricsSource {
                override suspend fun find(
                    track: Track,
                    searchQuery: String,
                    pick: (List<YtVideoHit>) -> YtVideoHit?,
                ): YtMusicLyricsHit? = null
            }
        private val noIsrc =
            object : IsrcResolver {
                override suspend fun resolve(track: Track): String? = null
            }
        private val noWord =
            object : WordLyricRemote {
                override suspend fun binimumTtml(query: WordQuery): AppResult<String?> = Outcome.Ok(null)

                override suspend fun lyricsPlus(query: WordQuery): AppResult<List<LyricLine>?> = Outcome.Ok(null)

                override suspend fun betterLyricsTtml(query: WordQuery): AppResult<String?> = Outcome.Ok(null)
            }
        private val fetcher = LyricsFetcher(records, noYt, noWord, noIsrc, settings)
        val loader = LyricsLoader(fetcher, settings, net, clock, cache, offline)
    }

    private fun found(n: Int = 20): AppResult<List<LyricCandidate>> =
        Outcome.Ok(listOf(LyricCandidate("Hello", "Adele", 200.0, false, null, lrc(n), LyricOrigin.Lrclib)))

    @Test
    fun cacheKeyHasTitleArtistAlbumRoundedDurationAndPin() =
        runTest {
            val rig = Rig()
            assertEquals("hello|adele|25|200", rig.loader.cacheKey(track()))
            assertEquals("hello|adele|25|0", rig.loader.cacheKey(track(duration = null)))
            rig.settings.setSourcePin(track(), LyricSourceId.Ovh)
            assertEquals("hello|adele|25|200|src:ovh", rig.loader.cacheKey(track()))
        }

    @Test
    fun stateEmitsLoadingThenReadyAndSavesEverywhere() =
        runTest {
            val rig = Rig(records = Records(found()))
            val emitted = rig.loader.state(track()).toList()
            assertEquals(LyricsState.Loading, emitted[0])
            val ready = assertIs<LyricsState.Ready>(emitted[1])
            assertEquals(LyricOrigin.Lrclib, assertIs<LyricsResult.Synced>(ready.result).source)
            assertEquals(1, rig.offline.saved.size)
            assertEquals(1, rig.cache.size)
        }

    @Test
    fun secondLoadComesFromSessionWithoutLoadingOrFetch() =
        runTest {
            val rig = Rig(records = Records(found()))
            rig.loader.state(track()).toList()
            val again = rig.loader.state(track()).toList()
            assertEquals(1, again.size)
            assertIs<LyricsState.Ready>(again[0])
            assertEquals(1, rig.records.calls)
        }

    @Test
    fun notFoundIsCachedForTheSessionButNotPersisted() =
        runTest {
            val rig = Rig()
            rig.loader.state(track()).toList()
            rig.loader.state(track()).toList()
            assertEquals(1, rig.records.calls)
            assertEquals(0, rig.cache.size)
        }

    @Test
    fun offlineCopyWinsAndIsNotWrittenBack() =
        runTest {
            val stored = LyricsResult.Plain(listOf("a"), null, null)
            val rig = Rig(offline = Offline(stored), records = Records(found()))
            val emitted = rig.loader.state(track()).toList()
            assertEquals(LyricsState.Ready(stored), emitted.last())
            assertEquals(0, rig.records.calls)
            assertTrue(rig.offline.saved.isEmpty())
        }

    @Test
    fun sourceChangeSkipsOfflineCopyExactlyOnce() =
        runTest {
            val stored = LyricsResult.Plain(listOf("a"), null, null)
            val rig = Rig(offline = Offline(stored), records = Records(found()))
            rig.loader.markSourceChange(track())
            val first = rig.loader.state(track()).toList().last()
            assertIs<LyricsResult.Synced>((first as LyricsState.Ready).result)
            rig.loader.clearSession()
            val second = rig.loader.state(track()).toList().last()
            assertEquals(LyricsState.Ready(stored), second)
        }

    @Test
    fun persistedCacheHitSkipsFetchAndDoesNotResave() =
        runTest {
            val rig = Rig(records = Records(found()))
            val key = rig.loader.cacheKey(track())
            val result = LyricsResult.Plain(listOf("tersimpan"), null, null)
            rig.cache.save(key, rig.settings.providerPrefs().signature(), result, rig.clock.nowMs())
            val emitted = rig.loader.state(track()).toList()
            assertEquals(LyricsState.Ready(result), emitted.last())
            assertEquals(0, rig.records.calls)
            assertTrue(rig.offline.saved.isEmpty())
        }

    @Test
    fun changedProviderSignatureMakesPersistedEntryStale() =
        runTest {
            val rig = Rig(records = Records(found()))
            val key = rig.loader.cacheKey(track())
            rig.cache.save(key, "off+ytmusic", LyricsResult.Plain(listOf("lama"), null, null), rig.clock.nowMs())
            val emitted = rig.loader.state(track()).toList()
            assertIs<LyricsResult.Synced>((emitted.last() as LyricsState.Ready).result)
            assertEquals(1, rig.records.calls)
        }

    @Test
    fun errorCarriesOfflineFlag() =
        runTest {
            val err = Outcome.Err(MvError.Network(timedOut = false))
            val online = Rig(records = Records(err))
            val e1 = online.loader.state(track()).toList().last()
            assertEquals(LyricsState.Error(err.error, offline = false), e1)
            val offline = Rig(records = Records(err), net = Net(online = false))
            val e2 = offline.loader.state(track()).toList().last()
            assertEquals(LyricsState.Error(err.error, offline = true), e2)
            assertEquals(0, online.cache.size)
        }

    @Test
    fun errorsAreNotCachedSoRetryFetchesAgain() =
        runTest {
            val err = Outcome.Err(MvError.Network(timedOut = false))
            val rig = Rig(records = Records(err))
            rig.loader.state(track()).toList()
            rig.records.response = found()
            val again = rig.loader.state(track()).toList().last()
            assertIs<LyricsState.Ready>(again)
            assertEquals(2, rig.records.calls)
        }

    @Test
    fun idleWhenNoTrackOrDisabled() =
        runTest {
            val rig = Rig()
            assertEquals(listOf<LyricsState>(LyricsState.Idle), rig.loader.state(null).toList())
            assertEquals(listOf<LyricsState>(LyricsState.Idle), rig.loader.state(track(), enabled = false).toList())
        }

    @Test
    fun sessionCacheKeepsAtMostFortyAndEvictsTheOldest() =
        runTest {
            val rig = Rig(records = Records(found()))
            for (i in 0 until 41) rig.loader.state(track(duration = 100 + i)).toList()
            assertEquals(41, rig.records.calls)
            rig.loader.state(track(duration = 100)).toList()
            assertEquals(42, rig.records.calls)
            rig.loader.state(track(duration = 140)).toList()
            assertEquals(42, rig.records.calls)
        }

    @Test
    fun prefetchFillsSessionAndSavesOnce() =
        runTest {
            val rig = Rig(records = Records(found()))
            rig.loader.prefetch(track())
            rig.loader.prefetch(track())
            assertEquals(1, rig.records.calls)
            assertEquals(1, rig.offline.saved.size)
            assertEquals(1, rig.cache.size)
            assertEquals(1, rig.loader.state(track()).toList().size)
        }

    @Test
    fun prefetchFailureIsSilentAndCachesNothing() =
        runTest {
            val rig = Rig(records = Records(Outcome.Err(MvError.Network(timedOut = true))))
            rig.loader.prefetch(track())
            assertEquals(0, rig.cache.size)
            rig.records.response = found()
            val emitted = rig.loader.state(track()).toList()
            assertEquals(2, emitted.size)
        }

    @Test
    fun prefetchWithOfflineCopySkipsOfflineAndPersistedWrites() =
        runTest {
            val rig = Rig(offline = Offline(LyricsResult.Plain(listOf("a"), null, null)), records = Records(found()))
            rig.loader.prefetch(track())
            assertEquals(0, rig.records.calls)
            assertTrue(rig.offline.saved.isEmpty())
            assertEquals(0, rig.cache.size)
        }

    @Test
    fun savingProviderPrefsClearsSessionCache() =
        runTest {
            val rig = Rig(records = Records(found()))
            val watcher = launch { rig.loader.watchSettings() }
            runCurrent()
            rig.loader.state(track()).toList()
            rig.settings.savePrefs(LyricProviderPrefs(wordSync = false))
            runCurrent()
            rig.loader.state(track()).toList()
            assertEquals(2, rig.records.calls)
            watcher.cancel()
        }

    @Test
    fun changingThePinOfThisTrackSearchesAgain() =
        runTest {
            val rig = Rig(records = Records(found()))
            val emitted = mutableListOf<LyricsState>()
            val collector = launch { rig.loader.state(track()).toList(emitted) }
            advanceUntilIdle()
            assertEquals(2, emitted.size)
            rig.loader.markSourceChange(track())
            rig.settings.setSourcePin(track(), LyricSourceId.Ovh)
            advanceUntilIdle()
            assertEquals(LyricsState.Loading, emitted[2])
            assertIs<LyricsState.Ready>(emitted[3])
            collector.cancel()
        }

    @Test
    fun retryFlowSearchesAgain() =
        runTest {
            val err = Outcome.Err(MvError.Network(timedOut = false))
            val rig = Rig(records = Records(err))
            val retry = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
            val emitted = mutableListOf<LyricsState>()
            val collector = launch { rig.loader.state(track(), retry = retry).toList(emitted) }
            advanceUntilIdle()
            assertIs<LyricsState.Error>(emitted.last())
            rig.records.response = found()
            retry.emit(Unit)
            advanceUntilIdle()
            assertIs<LyricsState.Ready>(emitted.last())
            collector.cancel()
        }

    // ---- InMemoryLyricsCache (aturan `native/lyricsCache.ts`) ----

    private val plain = LyricsResult.Plain(listOf("a"), null, null)

    @Test
    fun cacheRoundTripAndNotFoundIsNotStored() =
        runTest {
            val cache = InMemoryLyricsCache()
            cache.save("k", "s", plain, 0)
            cache.save("none", "s", LyricsResult.None, 0)
            assertEquals(plain, cache.read("k", "s", 1))
            assertNull(cache.read("none", "s", 1))
            assertEquals(1, cache.size)
        }

    @Test
    fun cacheSignatureMismatchAndTtlBoundary() =
        runTest {
            val cache = InMemoryLyricsCache()
            cache.save("k", "s", plain, 0)
            assertNull(cache.read("k", "other", 1))
            assertEquals(plain, cache.read("k", "s", LYRICS_CACHE_TTL_MS))
            cache.save("j", "s", plain, 0)
            assertNull(cache.read("j", "s", LYRICS_CACHE_TTL_MS + 1))
        }

    @Test
    fun cacheReadRefreshesAgeAndTrimDropsOldestThenSmallestKey() =
        runTest {
            val cache = InMemoryLyricsCache(limit = 3)
            cache.save("a", "s", plain, 10)
            cache.save("b", "s", plain, 10)
            cache.save("c", "s", plain, 20)
            cache.read("a", "s", 30)
            cache.save("d", "s", plain, 40)
            assertEquals(setOf("a", "c", "d"), cache.keys())
        }

    // ---- lyricSyncFlow ----

    private fun synced(
        duration: Double?,
        alternatives: List<LyricVersion> = emptyList(),
    ) = LyricsResult.Synced(
        lines = listOf(LyricLine(0.0, "a"), LyricLine(5.0, "b"), LyricLine(10.0, "c")),
        duration = duration,
        alternatives = alternatives,
        source = null,
    )

    @Test
    fun syncFlowEmitsOnlyWhenTheActiveLineChanges() =
        runTest {
            val position = MutableStateFlow(0.0)
            val frames = mutableListOf<LyricFrame>()
            val job =
                launch {
                    lyricSyncFlow(
                        synced(15.0),
                        position,
                        MutableStateFlow(15.0),
                        MutableStateFlow(0.0),
                    ).toList(frames)
                }
            for (p in listOf(0.0, 4.0, 4.6, 4.7, 10.0)) {
                position.value = p
                runCurrent()
            }
            assertEquals(listOf(0, 1, 2), frames.map { it.activeLine })
            assertEquals(TimingMode.Exact, frames[0].timing.mode)
            job.cancel()
        }

    @Test
    fun syncFlowLocksTheVersionOnceTheAudioDurationIsKnown() =
        runTest {
            val duration = MutableStateFlow<Double?>(null)
            val alt = LyricVersion(listOf(LyricLine(0.0, "alt")), 15.0)
            val frames = mutableListOf<LyricFrame>()
            val job =
                launch {
                    lyricSyncFlow(
                        synced(100.0, listOf(alt)),
                        MutableStateFlow(1.0),
                        duration,
                        MutableStateFlow(0.0),
                    ).toList(frames)
                }
            runCurrent()
            assertEquals(3, frames[0].version.lines.size)
            duration.value = 15.0
            runCurrent()
            assertEquals("alt", frames.last().version.lines[0].text)
            duration.value = 100.0
            runCurrent()
            assertEquals("alt", frames.last().version.lines[0].text)
            job.cancel()
        }

    @Test
    fun syncFlowUsesEstimatedModeWhenDurationsDiffer() =
        runTest {
            val frames = mutableListOf<LyricFrame>()
            val job =
                launch {
                    lyricSyncFlow(
                        synced(100.0),
                        MutableStateFlow(150.0),
                        MutableStateFlow(300.0),
                        MutableStateFlow(0.0),
                    ).toList(frames)
                }
            runCurrent()
            assertEquals(TimingMode.Estimated, frames[0].timing.mode)
            assertTrue(frames[0].activeLine in 0..2)
            job.cancel()
        }

    @Test
    fun syncFlowAppliesManualOffset() =
        runTest {
            val offset = MutableStateFlow(0.0)
            val frames = mutableListOf<LyricFrame>()
            val job =
                launch {
                    lyricSyncFlow(
                        synced(15.0),
                        MutableStateFlow(4.0),
                        MutableStateFlow(15.0),
                        offset,
                    ).toList(frames)
                }
            runCurrent()
            assertEquals(0, frames.last().activeLine)
            offset.value = 1.0
            runCurrent()
            assertEquals(1, frames.last().activeLine)
            job.cancel()
        }
}
