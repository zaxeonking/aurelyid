package com.musicverse.shared.home

import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.RecentPlay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TasteProfileTest {
    private val now = 100 * DAY_MS

    private fun play(
        id: String,
        artist: String,
        daysAgo: Int,
    ) = PlayLogEntry(homeTrack(id, artist), now - daysAgo * DAY_MS, false)

    private fun build(
        log: List<PlayLogEntry>,
        search: List<String> = emptyList(),
        recent: List<RecentPlay> = emptyList(),
    ) = buildTasteProfile(log, search, recent, now)

    @Test
    fun fewPlaysIsCold() {
        val profile = build((1..TASTE_MIN_PLAYS - 1).map { play("t$it", "Tulus", 1) })
        assertFalse(profile.isWarm)
        assertFalse(TasteProfile.EMPTY.isWarm)
    }

    @Test
    fun recentTasteBeatsOldTaste() {
        // Lama: 10 putaran 6 bulan lalu; baru: 6 putaran minggu ini.
        val old = (1..10).map { play("o$it", "Lama", 180) }
        val fresh = (1..6).map { play("n$it", "Baru", 2) }
        val profile = build(old + fresh)
        assertEquals("Baru", profile.artists.first().name)
    }

    @Test
    fun oneRepeatedTrackDoesNotBeatManyDifferentTracks() {
        val spam = (1..30).map { play("same", "Satu", 1) }
        val broad = (1..6).map { play("b$it", "Banyak", 1) }
        val profile = build(spam + broad)
        assertEquals("Banyak", profile.artists.first().name)
    }

    @Test
    fun coArtistsCountLessThanTheMainArtist() {
        val log = (1..10).map { play("c$it", "Utama, Tamu", 1) }
        val profile = build(log)
        val byName = profile.artists.associateBy { it.name }
        assertTrue(byName.getValue("Utama").weight > byName.getValue("Tamu").weight)
    }

    @Test
    fun searchedArtistGetsASmallBonus() {
        val log = (1..4).map { play("a$it", "Aaa", 1) } + (1..4).map { play("b$it", "Bbb", 1) }
        val plain = build(log).artists.associateBy { it.name }
        val searched = build(log, search = listOf("bbb")).artists.associateBy { it.name }
        assertTrue(searched.getValue("Bbb").weight > plain.getValue("Bbb").weight)
        assertEquals(plain.getValue("Aaa").weight, searched.getValue("Aaa").weight)
    }

    @Test
    fun playlistTitlesGiveKeywords() {
        val recent =
            listOf(
                RecentPlay(homeTrack("x"), now - DAY_MS, "p1", "Hot Koplo 2026"),
                RecentPlay(homeTrack("y"), now - 2 * DAY_MS, "p2", "Indie Folk Hits"),
                RecentPlay(homeTrack("z"), now - 3 * DAY_MS, "p1", "Hot Koplo 2026"),
            )
        val kw = build(emptyList(), recent = recent).keywords
        assertEquals(1.0, kw.getValue("koplo"), 1e-9)
        assertTrue(kw.getValue("indie") < kw.getValue("koplo"))
        assertFalse(kw.containsKey("jazz"))
    }

    @Test
    fun genresAreSharedByArtistWeightAndNormalised() {
        val log = (1..6).map { play("a$it", "Aaa", 1) } + (1..3).map { play("b$it", "Bbb", 1) }
        val base = build(log)
        val a = base.artists.first { it.name == "Aaa" }.key
        val b = base.artists.first { it.name == "Bbb" }.key
        val profile =
            base.withGenres(
                mapOf(a to listOf(132L), b to listOf(132L, 152L)),
                mapOf(132L to "Pop", 152L to "Rock"),
            )
        assertEquals(1.0, profile.genreWeights.values.sum(), 1e-9)
        assertEquals(132L, profile.topGenres(1).single().first)
        assertEquals(1.0, profile.keywords.getValue("pop"), 1e-9)
        assertTrue(profile.keywords.getValue("rock") in 0.0..1.0)
    }

    @Test
    fun withoutAnyGenreTheProfileIsUnchanged() {
        val base = build((1..9).map { play("t$it", "Tulus", 1) })
        assertEquals(base, base.withGenres(emptyMap(), emptyMap()))
    }

    @Test
    fun genreKeywordsFindWordsAndAliases() {
        assertEquals(listOf("rap", "hip hop"), genreKeywords("Rap/Hip Hop").sortedBy { it != "rap" })
        assertTrue("indie" in genreKeywords("Alternative"))
        assertEquals(emptyList(), genreKeywords("Films/Games"))
    }

    private val shelves =
        listOf(
            ShelfDef("fixed", "Fixed", ShelfSource.Releases),
            ShelfDef("pop", "Pop", ShelfSource.Releases, tags = listOf("pop")),
            ShelfDef("indie", "Indie", ShelfSource.Releases, tags = listOf("indie", "folk")),
            ShelfDef("koplo", "Koplo", ShelfSource.Releases, tags = listOf("koplo")),
        )

    private fun warm(keywords: Map<String, Double>) =
        TasteProfile(TASTE_MIN_PLAYS, listOf(TasteArtist("a", "A", 1.0)), emptyMap(), keywords)

    @Test
    fun coldProfileKeepsTheDefaultOrder() {
        assertEquals(shelves, rankShelves(shelves, TasteProfile.EMPTY))
    }

    @Test
    fun taggedShelvesSwapSlotsUntaggedStayPut() {
        val ranked = rankShelves(shelves, warm(mapOf("koplo" to 1.0, "indie" to 0.5)))
        assertEquals(listOf("fixed", "koplo", "indie", "pop"), ranked.map { it.id })
    }

    @Test
    fun noMatchingTagKeepsTheDefaultOrder() {
        assertEquals(shelves, rankShelves(shelves, warm(mapOf("jazz" to 1.0))))
    }

    @Test
    fun homeBlocksFollowTheRankedOrder() {
        val empty = HomeFeed(emptyList(), emptyList(), emptyList(), emptyList())
        val feed = empty.copy(taste = warm(mapOf("koplo" to 1.0)))
        val keys = homeBlocks(feed, hasRecent = false, shelves = shelves).map { it.key }
        assertEquals(listOf("shelf-fixed", "moods", "shelf-koplo", "shelf-pop", "shelf-indie"), keys)
    }

    @Test
    fun topArtistsKeepRealPlayCounts() {
        val log = (1..7).map { play("n$it", "Baru", 1) } + (1..2).map { play("o$it", "Lama", 200) }
        val profile = build(log)
        val top = profile.topArtists(log)
        assertEquals(TopArtist("Baru", 7), top.first())
        assertEquals(TopArtist("Lama", 2), top.last())
    }

    @Test
    fun sampleTitleIsTheMostRecentOneOfTheArtist() {
        val log = listOf(play("baru", "Tulus", 1), play("lama", "Tulus", 9)) // log terbaru-dulu
        assertEquals("Judul baru", sampleTitlesByArtist(log).getValue("tulus"))
    }
}
