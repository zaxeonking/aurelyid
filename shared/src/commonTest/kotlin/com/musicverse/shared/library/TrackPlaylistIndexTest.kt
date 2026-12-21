package com.musicverse.shared.library

import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackPlaylistIndexTest {
    private fun named(
        id: String,
        name: String,
        vararg tracks: Track,
        pinned: Boolean = false,
    ) = UserPlaylist(id, name, 0, 0, tracks.toList(), pinned = pinned)

    @Test
    fun trackNotInAnyPlaylistHasNoLabel() {
        val index = buildTrackPlaylistIndex(listOf(named("my-a", "Kisah", libTrack(1))))
        assertNull(index.labelOf(libTrack(2)))
        assertTrue(index.namesOf(libTrack(2)).isEmpty())
    }

    @Test
    fun singlePlaylistGivesNameAndNoMore() {
        val index = buildTrackPlaylistIndex(listOf(named("my-a", "My Kisah", libTrack(1))))
        assertEquals(TrackPlaylistLabel("My Kisah", 0), index.labelOf(libTrack(1)))
    }

    @Test
    fun matchesBySpotifyIdEvenWhenInternalIdDiffers() {
        val stored = Track(TrackId("lain"), "X", "A", "", null, null, "https://open.spotify.com/track/sp1?si=abc", null)
        val index = buildTrackPlaylistIndex(listOf(named("my-a", "Kisah", stored)))
        assertEquals("Kisah", index.labelOf(libTrack(1))?.first)
    }

    @Test
    fun likedPlaylistIsNotALabel() {
        val index = buildTrackPlaylistIndex(listOf(named("my-liked", "Liked Songs", libTrack(1))))
        assertNull(index.labelOf(libTrack(1)))
        assertTrue(index.isEmpty)
    }

    @Test
    fun severalPlaylistsFollowLibraryOrderAndCountTheRest() {
        val index =
            buildTrackPlaylistIndex(
                listOf(
                    named("my-c", "Biasa", libTrack(1)),
                    named("my-b", "Sematan", libTrack(1), pinned = true),
                    named("my-a", "Lain", libTrack(1)),
                ),
            )
        assertEquals(listOf("Sematan", "Biasa", "Lain"), index.namesOf(libTrack(1)))
        assertEquals(TrackPlaylistLabel("Sematan", 2), index.labelOf(libTrack(1)))
    }

    @Test
    fun duplicateInsideOnePlaylistListsItOnce() {
        val index = buildTrackPlaylistIndex(listOf(named("my-a", "Kisah", libTrack(1), libTrack(1))))
        assertEquals(listOf("Kisah"), index.namesOf(libTrack(1)))
    }
}

class RemovalTargetTest {
    private fun pl(
        id: String,
        updatedAt: Long,
        vararg tracks: Track,
    ) = UserPlaylist(id, id, 0, updatedAt, tracks.toList())

    @Test
    fun picksMostRecentlyChangedPlaylistAndItsEntryId() {
        val a = Track(TrackId("entry-a"), "L", "A", "", null, null, "https://open.spotify.com/track/sp1", null)
        val b = Track(TrackId("entry-b"), "L", "A", "", null, null, "https://open.spotify.com/track/sp1", null)
        val target = removalTarget(listOf(pl("my-a", 10, a), pl("my-b", 20, b)), libTrack(1))
        assertEquals(PlaylistRemoval("my-b", "my-b", "entry-b"), target)
    }

    @Test
    fun likedAndMissingGiveNull() {
        assertNull(removalTarget(listOf(pl("my-liked", 99, libTrack(1)), pl("my-a", 1)), libTrack(1)))
    }

    @Test
    fun collectionPlaylistsAlsoLabelTracksAfterMyPlaylists() {
        val index =
            buildTrackPlaylistIndex(
                listOf(named("my-a", "Kisah", libTrack(1))),
                collections = listOf("Dari Tautan" to listOf(libTrack(1), libTrack(2))),
            )
        assertEquals(TrackPlaylistLabel("Kisah", 1), index.labelOf(libTrack(1)))
        assertEquals(TrackPlaylistLabel("Dari Tautan", 0), index.labelOf(libTrack(2)))
        assertNull(index.labelOf(libTrack(3)))
    }

    @Test
    fun likedAndExtrasCountOnlyWhenAsked() {
        val liked = named("my-liked", "Liked Songs", libTrack(1))
        val plain = buildTrackPlaylistIndex(listOf(liked), extras = listOf("Unduhan" to listOf(libTrack(2))))
        assertNull(plain.labelOf(libTrack(1)))
        assertEquals(TrackPlaylistLabel("Unduhan", 0), plain.labelOf(libTrack(2)))
        val everywhere =
            buildTrackPlaylistIndex(
                listOf(liked, named("my-a", "Kisah", libTrack(1))),
                likedName = "Lagu Disukai",
                extras = listOf("Unduhan" to listOf(libTrack(1))),
            )
        // Playlist saya dulu, lalu Lagu Disukai, lalu Unduhan.
        assertEquals(listOf("Kisah", "Lagu Disukai", "Unduhan"), everywhere.namesOf(libTrack(1)))
    }
}
