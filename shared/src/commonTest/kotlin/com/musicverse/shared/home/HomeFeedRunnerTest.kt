package com.musicverse.shared.home

import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.log.NoOpLogSink
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.recentKey
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import com.musicverse.shared.domain.player.SimilarTrackSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeFeedRunnerTest {
    private val source = FakeHomeSource()
    private val clock = HomeFakeClock()

    private fun TestScope.newRunner() =
        HomeFeedRunner(
            scope = backgroundScope,
            service = HomeFeedService(source, HomeCache(InMemoryKeyValueStore(), clock)),
            clock = clock,
            logger = Logger("t", NoOpLogSink),
        )

    private fun inputs(
        log: List<PlayLogEntry> = emptyList(),
        history: List<String> = emptyList(),
    ) = HomeInputs(emptyList(), emptyList(), emptyList(), log, history)

    private fun played(vararg artists: String) =
        artists.mapIndexed { i, a -> PlayLogEntry(homeTrack("p$i", a), i.toLong(), false) }

    @Test
    fun newUserGetsChartSection() =
        runTest {
            source.chartTracks = Outcome.Ok(listOf(homeTrack("t1"), homeTrack("t2"), homeTrack("t3"), homeTrack("t4")))
            val runner = newRunner()
            runner.start(inputs())
            advanceUntilIdle()
            val feed = runner.current
            assertEquals(listOf(CHART_SECTION_ID), feed.sections.map { it.id })
            assertEquals("Top songs for you", feed.sections[0].title)
            assertEquals("Trending now", feed.sections[0].subtitle)
            assertTrue(feed.favArtists.isEmpty())
        }

    @Test
    fun listenedArtistBecomesSeedAndFavorite() =
        runTest {
            source.artistSearch = { Outcome.Ok(listOf(homeArtist("A1", "Tulus"))) }
            source.radio = { Outcome.Ok(listOf(homeTrack("r1"), homeTrack("r2"))) }
            val runner = newRunner()
            runner.start(inputs(log = played("Tulus", "Tulus")))
            advanceUntilIdle()
            val feed = runner.current
            assertEquals("A1", feed.favArtists.single().hit?.id)
            assertEquals(2, feed.favArtists.single().plays)
            val section = feed.sections.single()
            assertEquals("radio-A1", section.id)
            assertEquals("Because you often listen to Tulus", section.title)
            assertNull(section.subtitle)
            assertEquals(0, source.count("chartTracks"))
        }

    @Test
    fun searchHistoryAddsSeedsUpToThree() =
        runTest {
            source.artistSearch = { Outcome.Ok(listOf(homeArtist("A1", "Tulus"))) }
            source.trackArtist = { q -> Outcome.Ok(homeArtist("S-$q", "Artis $q")) }
            source.radio = { Outcome.Ok(listOf(homeTrack("r-$it"))) }
            val runner = newRunner()
            runner.start(inputs(log = played("Tulus"), history = listOf("satu", "dua", "tiga")))
            advanceUntilIdle()
            val sections = runner.current.sections
            assertEquals(listOf("radio-A1", "radio-S-satu", "radio-S-dua"), sections.map { it.id })
            assertEquals("Karena kamu mencari “satu”", sections[1].title)
            assertEquals(0, source.count("trackArtist:tiga"))
        }

    @Test
    fun artistWithNonMatchingNameIsNotAFavoriteNorASeed() =
        runTest {
            source.artistSearch = { Outcome.Ok(listOf(homeArtist("A7", "Orang Lain"))) }
            source.chartTracks = Outcome.Ok(listOf(homeTrack("t1")))
            val runner = newRunner()
            runner.start(inputs(log = played("Tulus")))
            advanceUntilIdle()
            val feed = runner.current
            assertNull(feed.favArtists.single().hit)
            assertEquals(listOf(CHART_SECTION_ID), feed.sections.map { it.id })
        }

    @Test
    fun totalFailureLeavesNoSections() =
        runTest {
            val runner = newRunner()
            runner.start(inputs())
            advanceUntilIdle()
            val feed = runner.current
            assertTrue(feed.sections.isEmpty())
        }

    @Test
    fun stopCancelsWork() =
        runTest {
            val runner = newRunner()
            runner.start(inputs())
            runner.stop()
            advanceUntilIdle()
            assertEquals(0, source.calls.size)
        }

    @Test
    fun replayAndFavoritePlaylistsComeFromLocalHistory() =
        runTest {
            val old = clock.now - 3 * DAY_MS
            val log = listOf(0L, 1L).map { PlayLogEntry(homeTrack("same"), old + it, false) }
            val runner = newRunner()
            runner.start(inputs(log = log))
            assertEquals(listOf("same"), runner.current.replay.map { it.id.value })
            assertTrue(runner.current.favPlaylists.isEmpty())
        }

    @Test
    fun warmProfileAddsGenreSectionOfUnheardTracks() =
        runTest {
            source.genres = Outcome.Ok(listOf(Genre("132", "Pop", null)))
            source.artistGenres = { Outcome.Ok(listOf(132L)) }
            // p0 sudah pernah diputar (ada di log) jadi tidak boleh muncul lagi di bagian genre.
            source.genreTracks = { Outcome.Ok((listOf("p0") + (1..5).map { "g$it" }).map { homeTrack(it) }) }
            val runner = newRunner()
            runner.start(inputs(log = played(*Array(TASTE_MIN_PLAYS + 1) { "Tulus" })))
            advanceUntilIdle()
            val feed = runner.current
            assertTrue(feed.taste.isWarm)
            assertEquals(132L, feed.taste.topGenres(1).single().first)
            val section = feed.sections.single { it.id == "genre-132" }
            assertEquals("More Pop for you", section.title)
            assertEquals(listOf("g1", "g2", "g3", "g4", "g5"), section.tracks.map { it.id.value })
        }

    @Test
    fun coldProfileDoesNotAskForGenres() =
        runTest {
            val runner = newRunner()
            runner.start(inputs(log = played("Tulus", "Tulus")))
            advanceUntilIdle()
            assertFalse(runner.current.taste.isWarm)
            assertEquals(0, source.count("artistGenres"))
            assertEquals(0, source.count("genres"))
            assertTrue(runner.current.sections.none { it.id.startsWith("genre-") })
        }

    private fun TestScope.quickRunner(similar: SimilarTrackSource?) =
        HomeFeedRunner(
            scope = backgroundScope,
            service = HomeFeedService(source, HomeCache(InMemoryKeyValueStore(), clock)),
            clock = clock,
            logger = Logger("t", NoOpLogSink),
            similar = similar,
        )

    private val related = (1..8).map { homeTrack("rel$it", "Mirip $it") }

    @Test
    fun quickPicksComeFirstAndSkipHeardAndDislikedTracks() =
        runTest {
            source.artistSearch = { Outcome.Ok(listOf(homeArtist("A1", "Tulus"))) }
            source.radio = { Outcome.Ok(listOf(homeTrack("r1"), homeTrack("r2"))) }
            val runner = quickRunner { related + it } // lagu benih ikut dikembalikan: harus disaring
            val blocked = setOf(com.musicverse.shared.domain.player.radioTrackKey(related[0]))
            runner.start(inputs(log = played("Tulus", "Tulus", "Tulus")).copy(blockedKeys = blocked))
            advanceUntilIdle()
            val sections = runner.current.sections
            assertEquals(QUICK_PICKS_SECTION_ID, sections.first().id)
            assertEquals("radio-A1", sections[1].id) // bagian lama tetap ada, setelah Quick picks
            val picks = sections.first().tracks.map { it.id.value }
            assertEquals(related.drop(1).map { it.id.value }.toSet(), picks.toSet())
            assertTrue(picks.none { it.startsWith("p") }) // benih (p0..p2) tidak jadi rekomendasi
        }

    @Test
    fun quickPicksHiddenWithoutSourceOrWithTooFewResults() =
        runTest {
            val none = newRunner()
            none.start(inputs(log = played("Tulus", "Tulus")))
            advanceUntilIdle()
            assertTrue(none.current.sections.none { it.id == QUICK_PICKS_SECTION_ID })

            val few = quickRunner { related.take(2) }
            few.start(inputs(log = played("Tulus", "Tulus")))
            advanceUntilIdle()
            assertTrue(few.current.sections.none { it.id == QUICK_PICKS_SECTION_ID })
        }

    @Test
    fun forgottenFavoritesAreComputedFromTheLogImmediately() =
        runTest {
            clock.now = 200L * DAY_MS
            val old = (1..6).map { PlayLogEntry(homeTrack("lama"), 100L * DAY_MS + it, false) }
            val runner = newRunner()
            runner.start(inputs(log = old).copy(playTimes = old.map { PlayTimeEntry(it.at, recentKey(it.track), 120_000L) }))
            assertEquals(listOf("lama"), runner.current.forgotten.map { it.id.value })
        }

    @Test
    fun quickPicksAreCachedWithinTheTtlAndRecomputedWhenSeedsChange() =
        runTest {
            source.artistSearch = { Outcome.Ok(listOf(homeArtist("A1", "Tulus"))) }
            source.radio = { Outcome.Ok(listOf(homeTrack("r1"), homeTrack("r2"))) }
            var calls = 0
            val similar = SimilarTrackSource { calls++; related + it }
            val cache = QuickPicksCache(InMemoryKeyValueStore())

            fun TestScope.runner() =
                HomeFeedRunner(
                    scope = backgroundScope,
                    service = HomeFeedService(source, HomeCache(InMemoryKeyValueStore(), clock)),
                    clock = clock,
                    logger = Logger("t", NoOpLogSink),
                    similar = similar,
                    quickCache = cache,
                )

            val first = runner()
            first.start(inputs(log = played("Tulus", "Tulus", "Tulus")))
            advanceUntilIdle()
            val callsAfterFirst = calls
            assertTrue(callsAfterFirst > 0)
            val firstPicks = first.current.sections.first().tracks

            // Beranda dimuat lagi dengan benih sama: dari cache, tanpa permintaan baru.
            val second = runner()
            second.start(inputs(log = played("Tulus", "Tulus", "Tulus")))
            advanceUntilIdle()
            assertEquals(callsAfterFirst, calls)
            assertEquals(firstPicks, second.current.sections.first().tracks)

            // Benih berubah (lagu baru diputar): dihitung ulang.
            val third = runner()
            third.start(inputs(log = played("Tulus", "Tulus", "Tulus", "Tulus")))
            advanceUntilIdle()
            assertTrue(calls > callsAfterFirst)
        }
}
