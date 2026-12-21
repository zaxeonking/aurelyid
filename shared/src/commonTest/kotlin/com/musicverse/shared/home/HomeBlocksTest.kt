package com.musicverse.shared.home

import com.musicverse.shared.domain.history.RecentPlay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeBlocksTest {
    private val empty = HomeFeed(emptyList(), emptyList(), emptyList(), emptyList())
    private val shelves = HOME_SHELVES

    private fun kinds(blocks: List<HomeBlock>) = blocks.map { it.key }

    @Test
    fun newUserSeesMoodsAndCuratedShelvesOnly() {
        val keys = kinds(homeBlocks(empty, hasRecent = false))
        val ids = shelves.map { "shelf-${it.id}" }
        assertEquals(ids.take(1) + "moods" + ids.drop(1), keys)
    }

    @Test
    fun fullFeedFollowsTheMochyStyleOrder() {
        val feed =
            empty.copy(
                favPlaylists = (1..8).map { FavPlaylist("p$it", "P$it", null, 1, 1L, mineId = "m$it") },
                favArtists = listOf(FavArtist("Tulus", 3, null)),
                sections =
                    listOf(
                        RecSection("radio-1", "A", null, listOf(homeTrack("a"))),
                        RecSection("radio-2", "B", null, listOf(homeTrack("b"))),
                    ),
                replay = (1..4).map { homeTrack("r$it") },
            )
        val blocks = homeBlocks(feed, hasRecent = true)
        val keys = kinds(blocks)
        val ids = shelves.map { "shelf-${it.id}" }
        val expected =
            listOf("recently", "rec-radio-1", ids[0], "moods", "fav-playlists", ids[1], "fav-artists", "rec-radio-2") +
                ids.drop(2) + "replay"
        assertEquals(expected, keys)
        assertEquals(6, (blocks.first { it.key == "fav-playlists" } as HomeBlock.FavPlaylists).items.size)
        assertEquals(true, (blocks.first { it.key == "rec-radio-1" } as HomeBlock.Recommendation).compact)
        assertEquals(false, (blocks.first { it.key == "rec-radio-2" } as HomeBlock.Recommendation).compact)
    }

    @Test
    fun replayNeedsFourTracks() {
        val three = empty.copy(replay = (1..3).map { homeTrack("r$it") })
        assertEquals(false, homeBlocks(three, hasRecent = false).any { it is HomeBlock.Replay })
    }

    @Test
    fun recentlyPlayedDedupesByKeyKeepingFirstAndCapsAtFifteen() {
        val plays =
            (1..20).map { RecentPlay(homeTrack("t$it", artist = "A$it"), it.toLong(), null, null) } +
                RecentPlay(homeTrack("t1", artist = "A1"), 99L, null, null)
        val out = recentlyPlayed(plays)
        assertEquals(15, out.size)
        assertEquals("t1", out.first().id.value)
        assertEquals(15, out.map { it.id.value }.toSet().size)
    }

    @Test
    fun recentlyPlayedMergesSameTrackWithDifferentIds() {
        val a = homeTrack("x1", artist = "Tulus")
        val b = a.copy(id = com.musicverse.shared.domain.track.TrackId("x2"))
        assertEquals(1, recentlyPlayed(listOf(RecentPlay(a, 2, null, null), RecentPlay(b, 1, null, null))).size)
    }

    @Test
    fun activeRowKeyNeedsATrackAndANonIdlePlayer() {
        val t = homeTrack("a")
        assertNull(activeRowKey(null, playerIdle = false))
        assertNull(activeRowKey(t, playerIdle = true))
        assertEquals("judul a|tulus", activeRowKey(t, playerIdle = false))
    }

    @Test
    fun splitFavArtistsSeparatesTheTopOne() {
        assertNull(splitFavArtists(emptyList()))
        val list = listOf(FavArtist("A", 3, null), FavArtist("B", 2, null))
        val (top, rest) = splitFavArtists(list)!!
        assertEquals("A", top.name)
        assertEquals(listOf("B"), rest.map { it.name })
    }

    @Test
    fun forgottenFavoritesNeedFourTracksComeAfterReplayAndCapAtTwenty() {
        val three = empty.copy(forgotten = (1..3).map { homeTrack("f$it") })
        assertEquals(false, homeBlocks(three, hasRecent = false).any { it is HomeBlock.Forgotten })

        val feed =
            empty.copy(
                replay = (1..4).map { homeTrack("r$it") },
                forgotten = (1..30).map { homeTrack("f$it") },
            )
        val keys = kinds(homeBlocks(feed, hasRecent = false))
        assertEquals(listOf("replay", "forgotten"), keys.takeLast(2))
        val block = homeBlocks(feed, hasRecent = false).last() as HomeBlock.Forgotten
        assertEquals(FORGOTTEN_SHOWN, block.tracks.size)
    }
}
