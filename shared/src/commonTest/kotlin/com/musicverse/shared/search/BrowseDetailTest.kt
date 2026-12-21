package com.musicverse.shared.search

import com.musicverse.shared.domain.catalog.Album
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.navigation.SearchView
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeDetailSource : BrowseDetailSource {
    var mood: List<Track>? = null
    var genre: List<Track>? = null
    var genreTop: List<Artist>? = null
    var genreTitle: String? = null
    var playlist: Pair<String, List<Track>>? = null
    var album: List<Track>? = null
    val calls = mutableListOf<String>()
    var lastAlbum: Album? = null
    var lastArtist: String? = null

    override suspend fun moodTracks(query: String): List<Track>? = mood.also { calls += "mood:$query" }

    override suspend fun genreTracks(genreId: String): List<Track>? = genre.also { calls += "genreTracks:$genreId" }

    override suspend fun genreArtists(genreId: String): List<Artist>? = genreTop.also { calls += "genreArtists:$genreId" }

    override suspend fun genreName(genreId: String): String? = genreTitle

    override suspend fun playlist(playlistId: String): Pair<String, List<Track>>? = playlist.also { calls += "playlist:$playlistId" }

    override suspend fun albumSongs(
        album: Album,
        artistName: String,
    ): List<Track>? {
        lastAlbum = album
        lastArtist = artistName
        return this.album
    }
}

/** Ekspektasi dari membaca `BrowseDetail.tsx` (BELUM dibandingkan lewat eksekusi). */
class BrowseDetailTest {
    private val source = FakeDetailSource()
    private val hints = BrowseHints()
    private val loader = BrowseDetailLoader(source, hints)
    private val songs = listOf(searchTrack("1", "a", "Tulus", "Manusia"), searchTrack("2", "b", "Tulus", "Manusia"))

    @Test
    fun unknownMoodIsErrorWithoutNetwork() =
        runTest {
            assertEquals(BrowseDetailState.Error, loader.load(SearchView.Mood, "ngawur"))
            assertTrue(source.calls.isEmpty())
        }

    @Test
    fun moodUsesCatalogTitleAndQuery() =
        runTest {
            source.mood = songs
            val state = loader.load(SearchView.Mood, "pagi")
            assertEquals(BrowseDetailState.Ready("Bright morning", null, songs, emptyList()), state)
            assertEquals(listOf("mood:morning acoustic"), source.calls)
        }

    @Test
    fun emptyOrNullTracksAreError() =
        runTest {
            source.mood = emptyList()
            assertEquals(BrowseDetailState.Error, loader.load(SearchView.Mood, "pagi"))
            source.mood = null
            assertEquals(BrowseDetailState.Error, loader.load(SearchView.Mood, "pagi"))
        }

    @Test
    fun genreLoadsTracksThenTopArtistsAndFailedArtistsAreEmpty() =
        runTest {
            source.genre = songs
            source.genreTitle = "Pop"
            val a = loader.load(SearchView.Genre, "132")
            assertEquals(BrowseDetailState.Ready("Pop", null, songs, emptyList()), a)
            assertEquals(listOf("genreTracks:132", "genreArtists:132"), source.calls)
            source.genreTop = listOf(Artist("1", "Tulus", null, 5))
            val b = loader.load(SearchView.Genre, "132")
            assertEquals(1, (b as BrowseDetailState.Ready).artists.size)
        }

    @Test
    fun genreStillFetchesArtistsWhenTracksFail() =
        runTest {
            source.genre = null
            assertEquals(BrowseDetailState.Error, loader.load(SearchView.Genre, "9"))
            assertTrue("genreArtists:9" in source.calls)
        }

    @Test
    fun hintNameWinsOverLoadedTitle() =
        runTest {
            source.playlist = "Dari Deezer" to songs
            assertEquals("Dari Deezer", (loader.load(SearchView.Playlist, "p1") as BrowseDetailState.Ready).title)
            hints.put(SearchView.Playlist, "p1", BrowseHints.Hint(name = "Dari kartu"))
            assertEquals("Dari kartu", (loader.load(SearchView.Playlist, "p1") as BrowseDetailState.Ready).title)
        }

    @Test
    fun albumPassesHintsAndFallsBackToFirstTrack() =
        runTest {
            source.album = songs
            val bare = loader.load(SearchView.Album, "77") as BrowseDetailState.Ready
            assertEquals("Manusia", bare.title)
            assertEquals("Tulus", bare.artistName)
            assertEquals("", source.lastAlbum?.title)
            assertEquals("", source.lastArtist)
            assertNull(source.lastAlbum?.coverUrl)

            hints.put(SearchView.Album, "77", BrowseHints.Hint("Gajah", "Tulus", "https://c/1.jpg"))
            val hinted = loader.load(SearchView.Album, "77") as BrowseDetailState.Ready
            assertEquals("Gajah", hinted.title)
            assertEquals("Gajah", source.lastAlbum?.title)
            assertEquals("Tulus", source.lastArtist)
            assertEquals("https://c/1.jpg", source.lastAlbum?.coverUrl)
        }

    @Test
    fun noTitleAnywhereUsesDefault() =
        runTest {
            source.playlist = "" to songs
            source.genre = songs
            val genre = loader.load(SearchView.Genre, "1") as BrowseDetailState.Ready
            assertEquals(BROWSE_DEFAULT_TITLE, genre.title)
        }

    @Test
    fun allViewIsNotADetail() =
        runTest {
            assertIs<BrowseDetailState.Error>(loader.load(SearchView.All, "x"))
        }

    @Test
    fun hintsKeepOnlyRecentEntries() {
        val h = BrowseHints()
        repeat(45) { h.put(SearchView.Playlist, "$it", BrowseHints.Hint(name = "n$it")) }
        assertNull(h.get(SearchView.Playlist, "0"))
        assertEquals("n44", h.get(SearchView.Playlist, "44")?.name)
    }
}
