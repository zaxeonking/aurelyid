package com.musicverse.shared.domain.playlist

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ekspektasi diambil dari `cleanPlaylistName`/`ensureLiked`/`trackIdentity` legacy yang dijalankan di Node. */
class UserPlaylistTest {
    private fun track(
        id: String,
        url: String?,
    ) = Track(TrackId(id), "J", "A", "B", null, null, url, null)

    private fun playlist(
        id: String,
        name: String = "N $id",
        createdAt: Long = 10,
        updatedAt: Long = 20,
    ) = UserPlaylist(id, name, createdAt, updatedAt, listOf(track("a", "https://open.spotify.com/track/axx")))

    @Test
    fun constantsMatchLegacy() {
        assertEquals(100, MAX_USER_PLAYLISTS)
        assertEquals(1000, MAX_USER_PLAYLIST_TRACKS)
        assertEquals(60, MAX_USER_PLAYLIST_NAME)
        assertEquals("my-liked", LIKED_ID)
        assertEquals("Liked Songs", LIKED_NAME)
        assertTrue(isLikedId("my-liked"))
        assertFalse(isLikedId("my-a"))
    }

    @Test
    fun cleanNameCollapsesTrimsAndRejectsEmpty() {
        assertEquals("Mix Pagi", cleanPlaylistName("  Mix   Pagi  "))
        assertNull(cleanPlaylistName(""))
        assertNull(cleanPlaylistName("   "))
        assertEquals("a b c d", cleanPlaylistName("\t a\n\nb\u2028c\u3000d "))
    }

    @Test
    fun cleanNameUsesJavaScriptWhitespaceSet() {
        assertEquals("a b", cleanPlaylistName("a\u00a0\u00a0b"))
        assertEquals("a b", cleanPlaylistName("a\ufeffb"))
        assertEquals("x", cleanPlaylistName("\ufeffx\ufeff"))
    }

    @Test
    fun cleanNameCutsAtSixtyThenTrimsAgain() {
        assertEquals("x".repeat(60), cleanPlaylistName("x".repeat(70)))
        assertEquals("x".repeat(59), cleanPlaylistName("x".repeat(59) + "   y"))
    }

    @Test
    fun ensureLikedPutsLikedFirstRenamesItAndDropsDuplicates() {
        val input =
            listOf(
                playlist("my-a"),
                playlist("my-liked", name = "Ganti", createdAt = 1),
                playlist("my-b"),
                playlist("my-liked", name = "Dup"),
            )
        val result = ensureLiked(input, 777)
        assertEquals(listOf("my-liked", "my-a", "my-b"), result.map { it.id })
        assertEquals(LIKED_NAME, result[0].name)
        assertEquals(1L, result[0].createdAt)
        assertEquals(1, result[0].tracks.size)
    }

    @Test
    fun ensureLikedCreatesEmptyLikedWhenMissing() {
        val result = ensureLiked(listOf(playlist("my-a")), 777)
        assertEquals(listOf("my-liked", "my-a"), result.map { it.id })
        assertEquals(UserPlaylist("my-liked", "Liked Songs", 777, 777, emptyList()), result[0])
        assertEquals(UserPlaylist("my-liked", "Liked Songs", 5, 5, emptyList()), ensureLiked(emptyList(), 5).single())
    }

    @Test
    fun trackIdentityUsesSpotifyIdElseUrlElseTrackId() {
        fun identity(url: String) = trackIdentity(track("t", url))
        assertEquals("abc123", identity("https://open.spotify.com/track/abc123?si=1"))
        assertEquals("abc123", identity("https://OPEN.spotify.com/track/abc123"))
        assertEquals("abc123", identity(" https://open.spotify.com/track/abc123 "))
        assertEquals("https://open.spotify.com/album/xyz", identity("https://open.spotify.com/album/xyz"))
        assertEquals("local:77", identity("local:77"))
        assertEquals("https://open.spotify.com/track/ab-c", identity("https://open.spotify.com/track/ab-c"))
        assertEquals("https://example.com/track/abc", identity("https://example.com/track/abc"))
        assertEquals("t", trackIdentity(track("t", null)))
    }

    @Test
    fun likedPodcastsIdsAreBuiltInAndRouteByEpisodePrefix() {
        assertEquals("my-liked-podcasts", LIKED_PODCASTS_ID)
        assertTrue(isBuiltInPlaylistId(LIKED_ID))
        assertTrue(isBuiltInPlaylistId(LIKED_PODCASTS_ID))
        assertFalse(isBuiltInPlaylistId("my-abc"))
        assertEquals(LIKED_PODCASTS_ID, likedIdFor(track("ytpod:xyz", "https://www.youtube.com/watch?v=xyz")))
        assertEquals(LIKED_ID, likedIdFor(track("t1", "https://open.spotify.com/track/axx")))
    }

    @Test
    fun ensureLikedPodcastsGoesRightAfterLikedAndDropsDuplicates() {
        val withLiked = ensureLiked(listOf(playlist("my-a")), 777)
        val made = ensureLikedPodcasts(withLiked, 888)
        assertEquals(listOf("my-liked", "my-liked-podcasts", "my-a"), made.map { it.id })
        assertEquals(UserPlaylist("my-liked-podcasts", "Liked Podcasts", 888, 888, emptyList()), made[1])

        val dup =
            ensureLikedPodcasts(
                listOf(playlist("my-liked"), playlist("my-a"), playlist("my-liked-podcasts", name = "Ganti"), playlist("my-liked-podcasts")),
                1,
            )
        assertEquals(listOf("my-liked", "my-a", "my-liked-podcasts"), dup.map { it.id })
        assertEquals(LIKED_PODCASTS_NAME, dup[2].name)
        assertEquals(1, dup[2].tracks.size)
    }

    @Test
    fun builtInPlaylistsRefuseRenameAndPin() {
        val lp = playlist(LIKED_PODCASTS_ID)
        assertEquals(com.musicverse.shared.core.result.Outcome.Err(com.musicverse.shared.core.error.StorageError.Protected), renameUserPlaylist(lp, "x", 1))
        assertEquals(com.musicverse.shared.core.result.Outcome.Err(com.musicverse.shared.core.error.StorageError.Protected), pinUserPlaylist(lp, true))
    }
}
