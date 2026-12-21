package com.musicverse.shared.home

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.storage.InMemoryKeyValueStore
import com.musicverse.shared.domain.catalog.PlaylistHitWithTracks
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeFeedServiceTest {
    private val source = FakeHomeSource()
    private val clock = HomeFakeClock()
    private val service = HomeFeedService(source, HomeCache(InMemoryKeyValueStore(), clock))

    @Test
    fun freshCopyIsServedWithoutNetwork() =
        runTest {
            source.chartTracks = Outcome.Ok(listOf(homeTrack("a")))
            assertEquals(listOf("a"), service.chartTracks()?.map { it.id.value })
            assertEquals(listOf("a"), service.chartTracks()?.map { it.id.value })
            assertEquals(1, source.count("chartTracks"))
        }

    @Test
    fun failureAfterExpiryFallsBackToStaleCopy() =
        runTest {
            source.chartTracks = Outcome.Ok(listOf(homeTrack("a")))
            service.chartTracks()
            clock.now += HomeTtl.CHART
            source.chartTracks = Outcome.Err(MvError.Network(false))
            assertEquals(listOf("a"), service.chartTracks()?.map { it.id.value })
            assertEquals(2, source.count("chartTracks"))
        }

    @Test
    fun failureWithoutCopyIsNull() =
        runTest {
            assertNull(service.chartTracks())
        }

    @Test
    fun emptyChartIsAValidAnswerAndIsCached() =
        runTest {
            source.chartTracks = Outcome.Ok(emptyList())
            assertEquals(emptyList(), service.chartTracks())
            service.chartTracks()
            assertEquals(1, source.count("chartTracks"))
        }

    @Test
    fun emptyMoodIsAFailureAndIsNotCached() =
        runTest {
            source.mood = { Outcome.Ok(emptyList()) }
            assertNull(service.moodTracks("Deep Focus"))
            assertNull(service.moodTracks("Deep Focus"))
            assertEquals(2, source.count("mood:"))
        }

    @Test
    fun moodCacheKeyIsNormalized() =
        runTest {
            source.mood = { Outcome.Ok(listOf(homeTrack("m"))) }
            service.moodTracks("Deep  Focus")
            service.moodTracks("deep focus")
            assertEquals(1, source.count("mood:"))
        }

    @Test
    fun blankArtistNameMakesNoRequest() =
        runTest {
            assertNull(service.resolveArtistByName("   "))
            assertNull(service.resolveArtistByQuery(""))
            assertEquals(0, source.calls.size)
        }

    @Test
    fun artistByNameTakesFirstHitAndCachesByNormalizedName() =
        runTest {
            source.artistSearch = { Outcome.Ok(listOf(homeArtist("A1", "Tulus"), homeArtist("A2", "Tulus Lain"))) }
            assertEquals("A1", service.resolveArtistByName("Tulus")?.id)
            assertEquals("A1", service.resolveArtistByName("  TULUS ")?.id)
            assertEquals(1, source.count("searchArtists:"))
        }

    @Test
    fun artistByNamePicksBestMatchNotJustFirst() =
        runTest {
            source.artistSearch = { Outcome.Ok(listOf(homeArtist("A9", "Penyanyi Lain"), homeArtist("A1", "Hindia"))) }
            assertEquals("A1", service.resolveArtistByName("Hindia")?.id)
        }

    @Test
    fun artistWithNoMatchingNameIsNull() =
        runTest {
            source.artistSearch = { Outcome.Ok(listOf(homeArtist("A9", "Penyanyi Lain"))) }
            assertNull(service.resolveArtistByName("Hindia"))
        }

    @Test
    fun artistNotFoundIsNotCached() =
        runTest {
            source.artistSearch = { Outcome.Ok(emptyList()) }
            assertNull(service.resolveArtistByName("Tidak Ada"))
            assertNull(service.resolveArtistByName("Tidak Ada"))
            assertEquals(2, source.count("searchArtists:"))
        }

    @Test
    fun artistByQueryUsesTopTrackArtist() =
        runTest {
            source.trackArtist = { Outcome.Ok(homeArtist("A9", "Raisa")) }
            assertEquals("A9", service.resolveArtistByQuery("Apa Salahku")?.id)
            assertEquals("A9", service.resolveArtistByQuery("apa salahku")?.id)
            assertEquals(1, source.count("trackArtist:"))
        }

    @Test
    fun shelfMergesQueriesDropsCoverlessAndDuplicatesAndSkipsFailures() =
        runTest {
            source.playlistSearch = { q ->
                when (q) {
                    "q1" -> Outcome.Ok(listOf(homePlaylist("P1"), homePlaylist("P2", cover = null)))
                    "q2" -> Outcome.Err(MvError.Network(false))
                    else -> Outcome.Ok(listOf(homePlaylist("P1"), homePlaylist("P3")))
                }
            }
            val out = service.shelfPlaylists("s", listOf("q1", "q2", "q3"), 1)
            assertEquals(listOf("P1", "P3"), out?.map { it.id })
        }

    @Test
    fun shelfWithNothingLeftFailsAndIsNotCached() =
        runTest {
            source.playlistSearch = { Outcome.Ok(listOf(homePlaylist("P2", cover = null))) }
            assertNull(service.shelfPlaylists("s", listOf("q1"), 1))
            assertNull(service.shelfPlaylists("s", listOf("q1"), 1))
            assertEquals(2, source.count("playlistSearch:"))
        }

    @Test
    fun playlistDetailWithoutTracksIsAFailure() =
        runTest {
            source.detail = { Outcome.Ok(PlaylistHitWithTracks(homePlaylist(it), emptyList())) }
            assertNull(service.playlistDetail("P1"))
        }

    @Test
    fun genreListsAreCachedPerGenre() =
        runTest {
            source.genreTracks = { Outcome.Ok(listOf(homeTrack("g$it"))) }
            assertEquals("gG1", service.genreTracks("G1")?.first()?.id?.value)
            assertEquals("gG2", service.genreTracks("G2")?.first()?.id?.value)
            service.genreTracks("G1")
            assertEquals(2, source.count("genreTracks:"))
        }
}
