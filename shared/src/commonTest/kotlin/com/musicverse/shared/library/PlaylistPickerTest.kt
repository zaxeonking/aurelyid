package com.musicverse.shared.library

import com.musicverse.shared.domain.playlist.MAX_USER_PLAYLIST_TRACKS
import com.musicverse.shared.domain.playlist.TransferResult
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaylistPickerTest {
    private fun many(count: Int): List<Track> =
        (1..count).map { Track(TrackId("m$it"), "M$it", "A", "", null, null, "https://open.spotify.com/track/many$it", null) }

    @Test
    fun addRowsFollowLibraryOrder() {
        val rows =
            addPickerRows(
                listOf(mine("b"), mine("my-liked"), mine("c", pinned = true), mine("a")),
                listOf(libTrack(1)),
            )
        assertEquals(listOf("my-liked", "c", "b", "a"), rows.map { it.playlist.id })
        assertTrue(rows.all { it.enabled })
    }

    @Test
    fun addRowBlockedWhenEverythingAlreadyThere() {
        val rows = addPickerRows(listOf(mine("a", tracks = listOf(libTrack(1)))), listOf(libTrack(1)))
        assertEquals(PickerBlock.AlreadyHas, rows.single().block)
        assertFalse(rows.single().enabled)
    }

    @Test
    fun partialOverlapStaysSelectable() {
        val row = addPickerRows(listOf(mine("a", tracks = listOf(libTrack(1)))), listOf(libTrack(1), libTrack(2))).single()
        assertEquals(PickerBlock.None, row.block)
        assertEquals(1, row.present)
        assertEquals(2, row.wanted)
    }

    @Test
    fun sameIdentityTwiceCountsOnce() {
        val row = addPickerRows(listOf(mine("a", tracks = listOf(libTrack(1)))), listOf(libTrack(1), libTrack(1))).single()
        assertEquals(PickerBlock.AlreadyHas, row.block)
        assertEquals(1, row.wanted)
    }

    @Test
    fun fullPlaylistBlocksNewTracksButNotDuplicatesOnly() {
        val full = mine("a", tracks = many(MAX_USER_PLAYLIST_TRACKS))
        assertEquals(PickerBlock.Full, addPickerRows(listOf(full), listOf(libTrack(1))).single().block)
        val existing = many(1)
        assertEquals(PickerBlock.AlreadyHas, addPickerRows(listOf(full), existing).single().block)
    }

    @Test
    fun transferRowsDropTheSource() {
        val rows = transferPickerRows(listOf(mine("my-liked"), mine("a"), mine("b")), "a", listOf(libTrack(1)))
        assertEquals(listOf("my-liked", "b"), rows.map { it.playlist.id })
    }

    @Test
    fun transferFullBlockedOnlyWhenNothingCanHappen() {
        val full = mine("a", tracks = many(MAX_USER_PLAYLIST_TRACKS))
        assertEquals(PickerBlock.Full, transferPickerRows(listOf(full), "x", listOf(libTrack(1))).single().block)
        assertEquals(PickerBlock.None, transferPickerRows(listOf(full), "x", many(1)).single().block)
    }

    @Test
    fun wantedFollowsSelectionOrAll() {
        val p = mine("a", tracks = listOf(libTrack(1), libTrack(2), libTrack(3)))
        assertEquals(3, transferWanted(p, null).size)
        assertEquals(listOf("t2"), transferWanted(p, setOf("t2", "zzz")).map { it.id.value })
        assertTrue(transferWanted(p, emptySet()).isEmpty())
    }

    @Test
    fun toneFollowsResult() {
        assertEquals(TransferTone.Done, transferTone(TransferResult(2, 1, 1)))
        assertEquals(TransferTone.NoRoom, transferTone(TransferResult(0, 1, 2)))
        assertEquals(TransferTone.AllDuplicates, transferTone(TransferResult(0, 3, 0)))
    }

    @Test
    fun likedPodcastsIsOfferedOnlyForEpisodes() {
        val lists = listOf(mine("my-liked"), mine("my-liked-podcasts"), mine("a"))
        val episode = Track(TrackId("ytpod:v1"), "Eps", "Acara", "", null, null, "https://www.youtube.com/watch?v=v1", null)
        assertEquals(listOf("my-liked", "a"), addPickerRows(lists, listOf(libTrack(1))).map { it.playlist.id })
        assertEquals(listOf("my-liked", "my-liked-podcasts", "a"), addPickerRows(lists, listOf(episode)).map { it.playlist.id })
        assertEquals(listOf("my-liked", "a"), addPickerRows(lists, listOf(episode, libTrack(1))).map { it.playlist.id })
    }
}
