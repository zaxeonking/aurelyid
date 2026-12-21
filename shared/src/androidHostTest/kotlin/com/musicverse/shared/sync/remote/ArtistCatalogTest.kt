package com.musicverse.shared.sync.remote

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId
import com.musicverse.shared.sync.RemoteTrack
import kotlin.test.Test
import kotlin.test.assertEquals

class ArtistCatalogTest {
    private fun t(
        id: String,
        title: String,
        artist: String = "Ho-kago Tea Time",
    ) = RemoteTrack(
        providerId = id,
        track =
            Track(
                id = TrackId("spotify-$id"),
                title = title,
                artistText = artist,
                album = "",
                durationSeconds = 200,
                coverUrl = null,
                externalUrl = "https://open.spotify.com/track/$id",
                isrc = null,
            ),
    )

    @Test
    fun topTracksComeFirstThenReleases() {
        val top = listOf(t("1", "Song A"))
        val releases = listOf(listOf(t("2", "Song B"), t("3", "Song C")))
        val out = mergeArtistSongs(top, releases, "Ho-kago Tea Time")
        assertEquals(listOf("1", "2", "3"), out.map { it.providerId })
    }

    @Test
    fun sameTrackIdOrSameTitleIsKeptOnce() {
        val top = listOf(t("1", "Song A"))
        // id 1 muncul lagi di album; id 9 = lagu yang sama (judul + artis) di single.
        val releases = listOf(listOf(t("1", "Song A"), t("2", "Song B")), listOf(t("9", "song a!"), t("3", "Song C")))
        val out = mergeArtistSongs(top, releases, "Ho-kago Tea Time")
        assertEquals(listOf("1", "2", "3"), out.map { it.providerId })
    }

    @Test
    fun otherArtistsOnCompilationsAreDropped() {
        val releases = listOf(listOf(t("1", "Mine"), t("2", "Theirs", artist = "Someone Else"), t("3", "Feat", artist = "Someone Else, Ho-kago Tea Time")))
        val out = mergeArtistSongs(emptyList(), releases, "Ho-kago Tea Time")
        assertEquals(listOf("1", "3"), out.map { it.providerId })
    }

    @Test
    fun filterThatWouldRemoveEverythingIsSkipped() {
        val releases = listOf(listOf(t("1", "A", artist = "HTT"), t("2", "B", artist = "HTT")))
        val out = mergeArtistSongs(emptyList(), releases, "Ho-kago Tea Time")
        assertEquals(listOf("1", "2"), out.map { it.providerId })
    }

    @Test
    fun blankArtistNameMeansNoFiltering() {
        val releases = listOf(listOf(t("1", "A", artist = "X"), t("2", "B", artist = "Y")))
        assertEquals(2, mergeArtistSongs(emptyList(), releases, "").size)
    }

    @Test
    fun manyReleasesAreAllKept() {
        val releases = (0 until 30).map { r -> (0 until 12).map { n -> t("$r-$n", "Song $r-$n") } }
        assertEquals(360, mergeArtistSongs(emptyList(), releases, "Ho-kago Tea Time").size)
    }
}
