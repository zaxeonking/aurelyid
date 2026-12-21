package com.musicverse.shared.home

import com.musicverse.shared.domain.history.PlayLogEntry
import kotlin.test.Test
import kotlin.test.assertEquals

/** Ekspektasi dari salinan harfiah `splitArtists` + `topArtists` legacy yang dijalankan di Node (21.3). */
class TopArtistsTest {
    private val log =
        listOf("Tulus", "Tulus, Raisa", "Raisa", " Tulus ,, Hindia", "Hindia", "", "Raisa, Tulus", "Noah", "Tulus")
            .mapIndexed { i, artists -> PlayLogEntry(homeTrack("t$i", artists), i.toLong(), false) }

    @Test
    fun countsEveryNameAndSortsStably() {
        assertEquals(
            listOf(TopArtist("Tulus", 5), TopArtist("Raisa", 3), TopArtist("Hindia", 2), TopArtist("Noah", 1)),
            topArtistsOf(log, 10),
        )
    }

    @Test
    fun limitAndEmptyLog() {
        assertEquals(listOf(TopArtist("Tulus", 5), TopArtist("Raisa", 3)), topArtistsOf(log, 2))
        assertEquals(emptyList(), topArtistsOf(emptyList(), 5))
    }

    @Test
    fun splitArtistsTrimsAndDropsEmpty() {
        assertEquals(listOf("a", "b", "c"), splitArtists(" a ,, b,c , "))
        assertEquals(emptyList(), splitArtists(""))
        assertEquals(emptyList(), splitArtists(","))
    }

    @Test
    fun podcastArtistsComeFromEpisodeIdsOrKnownIdentities() {
        val ep = homeTrack("ytpod:abc", "Easy Pace Podcast")
        val downloaded = homeTrack("k1", "Raisa")
        val song = homeTrack("s1", "Tulus")
        val entries =
            listOf(ep, downloaded, song).mapIndexed { i, t -> PlayLogEntry(t, i.toLong(), false) }
        val known = setOf(com.musicverse.shared.domain.playlist.trackIdentity(downloaded))
        assertEquals(setOf("Easy Pace Podcast", "Raisa"), podcastArtistsOf(entries, known).keys)
        assertEquals(setOf("Easy Pace Podcast"), podcastArtistsOf(entries, emptySet()).keys)
    }
}
