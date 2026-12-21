package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.core.network.NetworkStatus
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.data.storage.KvLyricSettings
import com.musicverse.shared.domain.lyrics.embedded.EmbeddedLyricsSource
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Tes `LyricsLoader` untuk lirik tag berkas lagu lokal. Kotlin belum dikompilasi/dijalankan.
 */
class EmbeddedLyricsLoaderTest {
    private fun local(url: String? = "local:42") = Track(TrackId("lc-42"), "Hello", "Adele", "25", 200, null, url, null)

    private class Clk : Clock {
        override fun nowMs(): Long = 1_000
    }

    private class Net : NetworkStatus {
        override fun isOnline(): Boolean = true
    }

    private class Records : LyricRecordSource {
        var calls = 0

        override suspend fun lrclib(lookup: LyricsLookup): AppResult<List<LyricCandidate>> {
            calls += 1
            return Outcome.Ok(
                listOf(LyricCandidate("Hello", "Adele", 200.0, false, null, "[00:01.00]daring", LyricOrigin.Lrclib)),
            )
        }

        override suspend fun netease(lookup: LyricsLookup): AppResult<List<LyricCandidate>> = Outcome.Ok(emptyList())

        override suspend fun ovh(lookup: LyricsLookup): AppResult<List<LyricCandidate>> = Outcome.Ok(emptyList())
    }

    private class Offline : OfflineLyricsStore {
        val saved = mutableListOf<LyricsResult>()

        override suspend fun read(track: Track): LyricsResult? = null

        override suspend fun save(
            track: Track,
            result: LyricsResult,
        ) {
            saved += result
        }
    }

    private class Embedded(
        private val answer: () -> String?,
    ) : EmbeddedLyricsSource {
        var reads = 0

        override suspend fun read(track: Track): String? {
            reads += 1
            return answer()
        }
    }

    private class Rig(
        val embedded: Embedded,
    ) {
        val records = Records()
        val offline = Offline()
        val cache = InMemoryLyricsCache()
        val clock = Clk()
        val settings = KvLyricSettings(InMemoryKeyValueStore(), clock)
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
        val loader =
            LyricsLoader(
                LyricsFetcher(records, noYt, noWord, noIsrc, settings),
                settings,
                Net(),
                clock,
                cache,
                offline,
                embedded = embedded,
            )
    }

    @Test
    fun localSongUsesItsFileTagsWithoutAskingAnySource() =
        runTest {
            val rig = Rig(Embedded { "[00:01.00]dari berkas\n[00:04.00]baris dua" })
            val emitted = rig.loader.state(local()).toList()
            assertEquals(LyricsState.Loading, emitted.first())
            val result = assertIs<LyricsResult.Synced>(assertIs<LyricsState.Ready>(emitted.last()).result)
            assertEquals(LyricOrigin.Embedded, result.source)
            assertEquals(0, rig.records.calls)
        }

    @Test
    fun fileTagLyricsAreNotPersistedSoEditedTagsAreReadAgain() =
        runTest {
            val rig = Rig(Embedded { "[00:01.00]dari berkas" })
            rig.loader.state(local()).toList()
            assertEquals(0, rig.cache.size)
            assertTrue(rig.offline.saved.isEmpty())
        }

    @Test
    fun songWithoutTagLyricsFallsThroughToTheOnlineSources() =
        runTest {
            val rig = Rig(Embedded { null })
            val ready = assertIs<LyricsState.Ready>(rig.loader.state(local()).toList().last())
            assertEquals(LyricOrigin.Lrclib, assertIs<LyricsResult.Synced>(ready.result).source)
            assertEquals(1, rig.records.calls)
        }

    @Test
    fun aFailingReaderNeverBreaksLyrics() =
        runTest {
            val rig = Rig(Embedded { error("berkas rusak") })
            val ready = assertIs<LyricsState.Ready>(rig.loader.state(local()).toList().last())
            assertEquals(LyricOrigin.Lrclib, assertIs<LyricsResult.Synced>(ready.result).source)
        }

    @Test
    fun onlyLocalSongsTouchTheTagReader() =
        runTest {
            val rig = Rig(Embedded { "[00:01.00]seharusnya tak dipakai" })
            rig.loader.state(local(url = "https://open.spotify.com/track/abc")).toList()
            rig.loader.state(local(url = null)).toList()
            assertEquals(0, rig.embedded.reads)
        }

    @Test
    fun aSourcePinForTheSongOutranksItsFileTags() =
        runTest {
            val rig = Rig(Embedded { "[00:01.00]dari berkas" })
            rig.settings.setSourcePin(local(), LyricSourceId.Lrclib)
            val ready = assertIs<LyricsState.Ready>(rig.loader.state(local()).toList().last())
            assertEquals(LyricOrigin.Lrclib, assertIs<LyricsResult.Synced>(ready.result).source)
            assertEquals(0, rig.embedded.reads)
        }

    @Test
    fun prefetchWarmsTheSessionFromTheFileSoOpeningThePanelDoesNotReadAgain() =
        runTest {
            val rig = Rig(Embedded { "[00:01.00]dari berkas" })
            rig.loader.prefetch(local())
            assertEquals(1, rig.embedded.reads)
            val again = rig.loader.state(local()).toList()
            assertEquals(1, again.size) // langsung Ready dari cache sesi, tanpa Loading
            assertEquals(1, rig.embedded.reads)
            assertEquals(0, rig.records.calls)
        }
}
