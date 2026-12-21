package com.musicverse.shared.search

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.log.NoOpLogSink
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.dto.YoutubePodcastEpisodeHitDto
import com.musicverse.shared.data.dto.parseYoutubePodcastEpisodeHits
import com.musicverse.shared.data.dto.parseYoutubePodcastEpisodes
import com.musicverse.shared.data.dto.parseYoutubePodcastShows
import com.musicverse.shared.domain.source.ManualPick
import com.musicverse.shared.domain.source.WantedTrack
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.library.ManualPinStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PodcastSearchTest {
    private val searchJson =
        """
        {"contents":{"tabbedSearchResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
          {"musicShelfRenderer":{"contents":[
            {"musicResponsiveListItemRenderer":{
              "navigationEndpoint":{"browseEndpoint":{"browseId":"MPSPPLabc"}},
              "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"s"},{"url":"https://img/big"}]}}},
              "flexColumns":[
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Dunia Podcast"}]}}},
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Podcast"},{"text":" • "},{"text":"Raditya"}]}}}]}},
            {"musicResponsiveListItemRenderer":{
              "navigationEndpoint":{"browseEndpoint":{"browseId":"UCartist"}},
              "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Bukan podcast"}]}}}]}}
          ]}}]}}}}]}}}
        """.trimIndent()

    @Test
    fun parsesShowsAndSkipsNonPodcast() {
        val shows = parseYoutubePodcastShows(Json.parseToJsonElement(searchJson))
        assertEquals(1, shows.size)
        assertEquals("MPSPPLabc", shows[0].browseId)
        assertEquals("Dunia Podcast", shows[0].title)
        assertEquals("Raditya", shows[0].author)
        assertEquals("https://img/big", shows[0].cover)
    }

    @Test
    fun parsesEpisodesWithVideoIdAndHumanDuration() {
        val json =
            """
            {"contents":{"x":[{"musicMultiRowListItemRenderer":{
              "title":{"runs":[{"text":"Eps 1"}]},
              "subtitle":{"runs":[{"text":"3 days ago"},{"text":" • "},{"text":"1 hr 5 min"}]},
              "onTap":{"watchEndpoint":{"videoId":"vid00000001"}}}},
              {"musicMultiRowListItemRenderer":{"title":{"runs":[{"text":"Tanpa video"}]}}}]}}
            """.trimIndent()
        val eps = parseYoutubePodcastEpisodes(Json.parseToJsonElement(json))
        assertEquals(1, eps.size)
        assertEquals("vid00000001", eps[0].videoId)
        assertEquals("Eps 1", eps[0].title)
        assertEquals(3900L, eps[0].durationSec)
    }

    @Test
    fun parsesEpisodeSearchHitsWithShowLinkDurationAndCover() {
        val json =
            """
            {"contents":{"x":[{"musicShelfRenderer":{"contents":[
              {"musicResponsiveListItemRenderer":{
                "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"s"},{"url":"https://img/ep1"}]}}},
                "overlay":{"musicItemThumbnailOverlayRenderer":{"content":{"musicPlayButtonRenderer":{"playNavigationEndpoint":{"watchEndpoint":{"videoId":"vidEp000001"}}}}}},
                "flexColumns":[
                  {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Eps 12: Kopi dan Cerita"}]}}},
                  {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Episode"},{"text":" • "},{"text":"3 days ago"},{"text":" • "},{"text":"Dunia Podcast","navigationEndpoint":{"browseEndpoint":{"browseId":"MPSPPLabc"}}}]}}}],
                "fixedColumns":[{"musicResponsiveListItemFixedColumnRenderer":{"text":{"runs":[{"text":"45:10"}]}}}]}},
              {"musicResponsiveListItemRenderer":{
                "navigationEndpoint":{"browseEndpoint":{"browseId":"MPSPPLshow"}},
                "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Ini acara, bukan episode"}]}}}]}},
              {"musicResponsiveListItemRenderer":{
                "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Tanpa video"}]}}}]}},
              {"musicResponsiveListItemRenderer":{
                "overlay":{"x":{"watchEndpoint":{"videoId":"vidEp000001"}}},
                "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Kembar videoId"}]}}}]}}
            ]}}]}}
            """.trimIndent()
        val hits = parseYoutubePodcastEpisodeHits(Json.parseToJsonElement(json))
        assertEquals(1, hits.size)
        assertEquals("vidEp000001", hits[0].videoId)
        assertEquals("Eps 12: Kopi dan Cerita", hits[0].title)
        assertEquals("Dunia Podcast", hits[0].showName)
        assertEquals(2710L, hits[0].durationSec)
        assertEquals("https://img/ep1", hits[0].cover)
    }

    @Test
    fun episodeSearchHitFallsBackToFirstNonNoiseSubtitleTextAsShowName() {
        val json =
            """
            {"contents":{"x":[
              {"musicMultiRowListItemRenderer":{
                "title":{"runs":[{"text":"Eps 3"}]},
                "subtitle":{"runs":[{"text":"2 days ago"},{"text":" • "},{"text":"Acara Tanpa Tautan"},{"text":" • "},{"text":"1 hr 5 min"}]},
                "playlistItemData":{"videoId":"vidEp000002"}}},
              {"musicMultiRowListItemRenderer":{
                "title":{"runs":[{"text":"Eps tanpa subtitle"}]},
                "onTap":{"watchEndpoint":{"videoId":"vidEp000003"}}}}
            ]}}
            """.trimIndent()
        val hits = parseYoutubePodcastEpisodeHits(Json.parseToJsonElement(json))
        assertEquals(2, hits.size)
        assertEquals("Acara Tanpa Tautan", hits[0].showName)
        assertEquals(3900L, hits[0].durationSec)
        assertEquals("", hits[1].showName)
        assertNull(hits[1].durationSec)
        assertTrue(parseYoutubePodcastEpisodeHits(null).isEmpty())
    }

    @Test
    fun episodeHitBecomesPodcastTrack() {
        val track = YoutubePodcastEpisodeHitDto("vid1", "Eps 1", 120L, "", "Dunia Podcast").toTrack()
        assertEquals("ytpod:vid1", track.id.value)
        assertEquals("vid1", track.podcastVideoId())
        assertEquals("Eps 1", track.title)
        assertEquals("Dunia Podcast", track.artistText)
        assertEquals(120, track.durationSeconds)
        assertNull(track.coverUrl)
        assertEquals("https://music.youtube.com/watch?v=vid1", track.externalUrl)
    }

    @Test
    fun podcastPlansAndLabels() {
        assertEquals(SubmitPlan.SearchPodcast("dunia"), planSubmit("dunia", SearchMode.Podcast))
        assertEquals(SubmitPlan.Empty(SearchMode.Podcast), planSubmit("  ", SearchMode.Podcast))
        assertEquals(SubmitLabel.SearchPodcast, submitLabel("dunia", SearchMode.Podcast))
        assertEquals(SearchBody.PodcastResults, searchBody(SearchMode.Podcast, false, com.musicverse.shared.navigation.AppRoute.Search()))
    }

    private class FakeSource : PodcastSearchSource {
        var searchCalls = 0
        var hitsCalls = 0
        var shows: AppResult<List<PodcastShow>> = Outcome.Ok(emptyList())
        var episodeHits: AppResult<List<Track>> = Outcome.Ok(emptyList())
        var episodeHitsThrows = false
        var episodes: AppResult<List<Track>> = Outcome.Ok(emptyList())

        override suspend fun searchShows(query: String): AppResult<List<PodcastShow>> {
            searchCalls++
            return shows
        }

        override suspend fun searchEpisodes(query: String): AppResult<List<Track>> {
            hitsCalls++
            if (episodeHitsThrows) error("boom")
            return episodeHits
        }

        override suspend fun episodes(show: PodcastShow) = episodes
    }

    private class FakePins : ManualPinStore {
        val pinned = mutableListOf<Pair<WantedTrack, ManualPick>>()

        override suspend fun pinFor(wanted: WantedTrack): ManualPick? = null

        override suspend fun pin(
            wanted: WantedTrack,
            pick: ManualPick,
        ): Boolean {
            pinned += wanted to pick
            return true
        }

        override suspend fun forget(wanted: WantedTrack) = Unit
    }

    private val clock =
        object : Clock {
            override fun nowMs() = 0L
        }
    private val show = PodcastShow("MPSPPLabc", "Dunia Podcast", "Raditya", null)

    private fun runner(
        scope: CoroutineScope,
        source: FakeSource,
        pins: FakePins = FakePins(),
    ) = PodcastSearchRunner(scope, source, pins, clock, Logger("t", NoOpLogSink))

    @Test
    fun searchThenOpenShowLoadsEpisodes() =
        runTest {
            val source = FakeSource()
            source.shows = Outcome.Ok(listOf(show))
            source.episodes = Outcome.Ok(listOf(searchTrack("ytpod:vid1", "Eps 1", "Dunia Podcast")))
            val r = runner(backgroundScope, source)
            r.search("dunia")
            assertEquals(PodcastPhase.Searching, r.state.value.phase)
            advanceUntilIdle()
            assertEquals(PodcastPhase.List, r.state.value.phase)
            r.open(show)
            advanceUntilIdle()
            assertEquals(PodcastPhase.Episodes, r.state.value.phase)
            assertEquals(1, r.state.value.episodes.size)
            r.back()
            assertEquals(PodcastPhase.List, r.state.value.phase)
            assertNull(r.state.value.selected)
        }

    @Test
    fun failedSearchIsErrorAndSecondSearchUsesCache() =
        runTest {
            val source = FakeSource()
            source.shows = Outcome.Err(MvError.Network(false))
            val r = runner(backgroundScope, source)
            r.search("x")
            advanceUntilIdle()
            assertEquals(PodcastPhase.Error, r.state.value.phase)
            source.shows = Outcome.Ok(listOf(show))
            r.retry()
            advanceUntilIdle()
            r.search("x")
            assertEquals(PodcastPhase.List, r.state.value.phase)
            assertEquals(2, source.searchCalls)
        }

    @Test
    fun pinEpisodesPinsOnlyPodcastTracksToTheirVideo() =
        runTest {
            val pins = FakePins()
            val r = runner(backgroundScope, FakeSource(), pins)
            r.pinEpisodes(listOf(searchTrack("ytpod:vid1", "Eps 1", "Dunia Podcast"), searchTrack("spotify:1", "Lagu", "Artis")))
            assertEquals(1, pins.pinned.size)
            assertEquals("vid1", pins.pinned[0].second.hit.id)
            assertTrue(pins.pinned[0].second.pluginId == "ytmusic")
        }

    private fun showOf(
        id: String,
        title: String,
        author: String,
    ) = PodcastShow(id, title, author, null)

    @Test
    fun rankPodcastShowsPutsTitleThenAuthorThenRestKeepingOrderInsideGroups() {
        val a = showOf("A", "Obrolan Santai", "Raditya Dika")
        val b = showOf("B", "Dunia Raditya", "X")
        val c = showOf("C", "Kisah", "RADITYA channel")
        val d = showOf("D", "Lain", "Lainnya")
        val e = showOf("E", "Raditya Live", "Raditya")
        val f = showOf("F", "Cerita", "Rádítya Fan")
        val input = listOf(a, b, c, d, e, f)
        // Judul cocok (B, E) -> author cocok (A, C, F; aksen diabaikan) -> sisanya (D); urutan asli tetap per kelompok.
        assertEquals(listOf(b, e, a, c, f, d), rankPodcastShows("raditya", input))
        assertEquals(listOf(b, e, a, c, f, d), rankPodcastShows("  RÁDITYA ", input))
    }

    @Test
    fun rankPodcastShowsKeepsOrderWhenNothingMatchesOrQueryIsBlank() {
        val input = listOf(showOf("A", "Satu", "P"), showOf("B", "Dua", "Q"), showOf("C", "Tiga", "R"))
        assertEquals(input, rankPodcastShows("zzz", input))
        assertEquals(input, rankPodcastShows("   ", input))
        assertEquals(emptyList(), rankPodcastShows("x", emptyList()))
    }

    @Test
    fun rankPodcastShowsCountsShowOnceWhenTitleAndAuthorBothMatch() {
        val both = showOf("A", "Raditya Live", "Raditya")
        val ranked = rankPodcastShows("raditya", listOf(showOf("B", "Lain", "Raditya"), both))
        assertEquals(listOf("A", "B"), ranked.map { it.id })
    }

    @Test
    fun searchRanksShowsBeforeStoringAndCacheKeepsThatOrder() =
        runTest {
            val source = FakeSource()
            val byAuthor = showOf("A", "Obrolan Santai", "Raditya Dika")
            val byTitle = showOf("B", "Dunia Raditya", "X")
            source.shows = Outcome.Ok(listOf(byAuthor, byTitle))
            val r = runner(backgroundScope, source)
            r.search("raditya")
            advanceUntilIdle()
            assertEquals(listOf(byTitle, byAuthor), r.state.value.shows)
            r.search("Raditya ")
            assertEquals(PodcastPhase.List, r.state.value.phase)
            assertEquals(listOf(byTitle, byAuthor), r.state.value.shows)
            assertEquals(1, source.searchCalls)
            assertEquals(1, source.hitsCalls)
        }

    @Test
    fun episodeHitsAreShownCappedAndPlayableThroughPins() =
        runTest {
            val source = FakeSource()
            source.shows = Outcome.Ok(listOf(show))
            source.episodeHits = Outcome.Ok((1..15).map { searchTrack("ytpod:v$it", "Eps $it", "Dunia Podcast") })
            val pins = FakePins()
            val r = runner(backgroundScope, source, pins)
            r.search("dunia")
            advanceUntilIdle()
            assertEquals(PodcastPhase.List, r.state.value.phase)
            assertEquals(PODCAST_EPISODE_HIT_LIMIT, r.state.value.episodeHits.size)
            assertEquals("ytpod:v1", r.state.value.episodeHits[0].id.value)
            r.pinEpisodes(r.state.value.episodeHits.take(3))
            assertEquals(listOf("v1", "v2", "v3"), pins.pinned.map { it.second.hit.id })
        }

    @Test
    fun episodeHitsAreClearedOnNewSearchAndKeptWhenOpeningShow() =
        runTest {
            val source = FakeSource()
            source.shows = Outcome.Ok(listOf(show))
            source.episodeHits = Outcome.Ok(listOf(searchTrack("ytpod:v1", "Eps 1", "Dunia Podcast")))
            source.episodes = Outcome.Ok(listOf(searchTrack("ytpod:v9", "Eps 9", "Dunia Podcast")))
            val r = runner(backgroundScope, source)
            r.search("dunia")
            advanceUntilIdle()
            assertEquals(1, r.state.value.episodeHits.size)
            r.open(show)
            advanceUntilIdle()
            r.back()
            assertEquals(1, r.state.value.episodeHits.size)
            r.search("lain")
            assertTrue(r.state.value.episodeHits.isEmpty())
        }

    @Test
    fun failedEpisodeSearchDoesNotFailShowList() =
        runTest {
            val source = FakeSource()
            source.shows = Outcome.Ok(listOf(show))
            source.episodeHits = Outcome.Err(MvError.Network(false))
            val r = runner(backgroundScope, source)
            r.search("dunia")
            advanceUntilIdle()
            assertEquals(PodcastPhase.List, r.state.value.phase)
            assertEquals(listOf(show), r.state.value.shows)
            assertTrue(r.state.value.episodeHits.isEmpty())
        }

    @Test
    fun throwingEpisodeSearchDoesNotFailShowList() =
        runTest {
            val source = FakeSource()
            source.shows = Outcome.Ok(listOf(show))
            source.episodeHitsThrows = true
            val r = runner(backgroundScope, source)
            r.search("dunia")
            advanceUntilIdle()
            assertEquals(PodcastPhase.List, r.state.value.phase)
            assertEquals(listOf(show), r.state.value.shows)
            assertTrue(r.state.value.episodeHits.isEmpty())
        }

    @Test
    fun failedEpisodeSearchIsNotCachedButShowsAre() =
        runTest {
            val source = FakeSource()
            source.shows = Outcome.Ok(listOf(show))
            source.episodeHits = Outcome.Err(MvError.Network(false))
            val r = runner(backgroundScope, source)
            r.search("dunia")
            advanceUntilIdle()
            source.episodeHits = Outcome.Ok(listOf(searchTrack("ytpod:v1", "Eps 1", "Dunia Podcast")))
            r.search("dunia")
            assertEquals(PodcastPhase.List, r.state.value.phase)
            advanceUntilIdle()
            assertEquals(1, source.searchCalls)
            assertEquals(2, source.hitsCalls)
            assertEquals(1, r.state.value.episodeHits.size)
        }

    @Test
    fun emptyShowsWithEpisodeHitsStillListsPhase() =
        runTest {
            val source = FakeSource()
            source.episodeHits = Outcome.Ok(listOf(searchTrack("ytpod:v1", "Eps 1", "Dunia Podcast")))
            val r = runner(backgroundScope, source)
            r.search("kopi")
            advanceUntilIdle()
            assertEquals(PodcastPhase.List, r.state.value.phase)
            assertTrue(r.state.value.shows.isEmpty())
            assertEquals(1, r.state.value.episodeHits.size)
        }

    @Test
    fun openedShowsGoToRecentAndSurviveClear() =
        runTest {
            val source = FakeSource()
            val other = PodcastShow("MPSPPLxyz", "Podcast Lain", "", null)
            val r = runner(backgroundScope, source)
            r.open(show)
            r.open(other)
            r.open(show)
            // Terbaru di depan, tanpa kembar.
            assertEquals(listOf(show, other), r.state.value.recent)
            // Mengosongkan kolom (clear) tidak menghapus "Terakhir dibuka".
            r.clear()
            assertEquals(listOf(show, other), r.state.value.recent)
            assertEquals(PodcastPhase.Idle, r.state.value.phase)
            r.clearRecent()
            assertEquals(emptyList(), r.state.value.recent)
        }

    @Test
    fun recentListIsCappedAndParsedLeniently() {
        var list = emptyList<PodcastShow>()
        for (i in 1..12) list = recentPodcastsWith(PodcastShow("id$i", "T$i", "", null), list)
        assertEquals(MAX_RECENT_PODCASTS, list.size)
        assertEquals("id12", list.first().id)
        assertEquals(emptyList(), PodcastRecentStore.parse(null))
        assertEquals(emptyList(), PodcastRecentStore.parse("bukan json"))
        val parsed = PodcastRecentStore.parse("""[{"id":"a","title":"A","author":"X","cover":""},{"title":"tanpa id"},{"id":"b","title":"B"}]""")
        assertEquals(listOf(PodcastShow("a", "A", "X", null), PodcastShow("b", "B", "", null)), parsed)
    }
}
