package com.musicverse.shared.downloads

import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.download.QueueState
import com.musicverse.shared.domain.download.downloadKeyOf
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun song(n: Int) = Track(TrackId("s$n"), "Lagu $n", "Artis $n", "", 200, null, "https://open.spotify.com/track/sp$n", null)

private fun episode(n: Int) = Track(TrackId("ytpod:vid$n"), "Episode $n", "Acara", "Acara", 3000, null, null, null)

private fun saved(track: Track) = Download(downloadKeyOf(track), track, "f.mp3", null, 1_000L, 0L, true)

private fun list(
    id: String,
    vararg tracks: Track,
) = UserPlaylist(id, "Nama $id", 0L, 0L, tracks.toList())

class DownloadSectionsTest {
    @Test
    fun podcastMarkedPlaylistsGoToPodcastsAndOthersStayInPlaylists() {
        val groups =
            groupDownloads(
                listOf(saved(song(1)), saved(episode(1)), saved(episode(2))),
                listOf(list("p1", song(1)), list("pod1", episode(1), episode(2))),
            )
        val s = splitDownloadGroups(groups, setOf("pod1"))
        assertEquals(listOf("p1"), s.playlists.groups.map { it.id })
        assertEquals(listOf("pod1"), s.podcasts.groups.map { it.id })
        assertTrue(s.playlists.singles.isEmpty() && s.podcasts.singles.isEmpty())
    }

    @Test
    fun singlesSplitByEpisodePrefix() {
        val groups = groupDownloads(listOf(saved(song(1)), saved(episode(1))), emptyList())
        val s = splitDownloadGroups(groups, emptySet())
        assertEquals(listOf("Lagu 1"), s.playlists.singles.map { it.track.title })
        assertEquals(listOf("Episode 1"), s.podcasts.singles.map { it.track.title })
        assertTrue(saved(episode(1)).isPodcastEpisode())
        assertFalse(saved(song(1)).isPodcastEpisode())
    }

    @Test
    fun downloadedEpisodeWithKeyIdGoesToPodcastsWhenIdentityKnown() {
        val url = "https://music.youtube.com/watch?v=vidX"
        val original = Track(TrackId("ytpod:vidX"), "Apa Kabar", "Acara", "Acara", 3000, null, url, null)
        val key = downloadKeyOf(original)
        // Setelah selesai diunduh, id lagu berganti jadi kunci (awalan `ytpod:` hilang); URL tetap.
        val done = Download(key, original.copy(id = TrackId(key)), "f.mp3", null, 1_000L, 0L, true)
        val groups = groupDownloads(listOf(done, saved(song(1))), emptyList())

        val unknown = splitDownloadGroups(groups, emptySet())
        assertEquals(2, unknown.playlists.singles.size)

        val known = splitDownloadGroups(groups, emptySet(), setOf(url))
        assertEquals(listOf("Apa Kabar"), known.podcasts.singles.map { it.track.title })
        assertEquals(listOf("Lagu 1"), known.playlists.singles.map { it.track.title })
    }

    @Test
    fun noPodcastIdsKeepsEveryPlaylistGroupInPlaylists() {
        val groups = groupDownloads(listOf(saved(song(1))), listOf(list("p1", song(1))))
        val s = splitDownloadGroups(groups, emptySet())
        assertEquals(1, s.playlists.groups.size)
        assertTrue(s.podcasts.groups.isEmpty())
    }

    @Test
    fun screenStateCarriesSectionsAndTotalsStayWhole() {
        val items = listOf(saved(song(1)), saved(episode(1)))
        val state = downloadsScreenOf(items, listOf(list("pod1", episode(1))), QueueState(), setOf("pod1"))
        assertEquals(listOf("pod1"), state.sections.podcasts.groups.map { it.id })
        assertEquals(listOf("Lagu 1"), state.sections.playlists.singles.map { it.track.title })
        assertEquals(2, state.summary.count)
    }

    @Test
    fun removeConfirmTreatsBothSinglesGroupsAsSingles() {
        val rows = listOf(saved(episode(1)))
        val c = removeConfirmFor(PODCAST_SINGLES_GROUP_ID, "Single episodes", rows, emptyList(), podcast = true)
        assertTrue(c.isSingles)
        assertTrue(c.podcast)
        assertFalse(removeConfirmFor("p1", "X", rows, emptyList()).isSingles)
    }
}
