@file:Suppress("ktlint:standard:max-line-length")

package com.musicverse.shared.sync

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.remote.Reply
import com.musicverse.shared.data.remote.fakeApiHttp
import com.musicverse.shared.sync.remote.SpotifyRestLibraryProvider
import com.musicverse.shared.sync.remote.isSpotifyArtistId
import com.musicverse.shared.sync.remote.isSpotifyPlaylistId
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpotifyLibraryKindsTest {
    private val tokens =
        object : SpotifyTokenSource {
            override suspend fun accessToken() = Outcome.Ok("tok")
        }

    private fun provider(handler: (String) -> String): SpotifyRestLibraryProvider =
        SpotifyRestLibraryProvider(fakeApiHttp { Reply(handler(it)) }, tokens)

    @Test
    fun awalanJenisDikenali() {
        assertTrue(isSpotifyPlaylistId("37i9dQZF1DX"))
        assertTrue(isSpotifyPlaylistId("liked"))
        assertFalse(isSpotifyPlaylistId("album:abc"))
        assertFalse(isSpotifyPlaylistId("show:abc"))
        assertTrue(isSpotifyArtistId("artist:abc"))
        assertFalse(isSpotifyArtistId("album:abc"))
    }

    @Test
    fun daftarAlbumMemberiAwalanDanJumlahLagu() =
        runTest {
            val p =
                provider {
                    """{"items":[{"album":{"id":"A1","name":"Album Satu","total_tracks":9,"images":[{"url":"https://i.scdn.co/image/x"}]}}],"next":null}"""
                }
            val ref = (p.listAlbums() as Outcome.Ok).value.single()
            assertEquals("album:A1", ref.id)
            assertEquals("Album Satu", ref.name)
            assertEquals(9, ref.trackCount)
        }

    @Test
    fun daftarArtisMengikutiKursorSampaiHabis() =
        runTest {
            val p =
                provider { url ->
                    if (url.contains("after=")) {
                        """{"artists":{"items":[{"id":"R2","name":"Artis Dua","images":[]}],"next":null}}"""
                    } else {
                        """{"artists":{"items":[{"id":"R1","name":"Artis Satu","images":[]}],"next":"https://api.spotify.com/v1/me/following?type=artist&limit=50&after=R1"}}"""
                    }
                }
            val refs = (p.listArtists() as Outcome.Ok).value
            assertEquals(listOf("artist:R1", "artist:R2"), refs.map { it.id })
        }

    @Test
    fun daftarPodcastMemberiAwalanShow() =
        runTest {
            val p = provider { """{"items":[{"show":{"id":"S1","name":"Acara","total_episodes":42,"images":[]}}],"next":null}""" }
            val ref = (p.listPodcasts() as Outcome.Ok).value.single()
            assertEquals("show:S1", ref.id)
            assertEquals(42, ref.trackCount)
        }

    @Test
    fun laguAlbumMewarisiNamaDanSampulAlbum() =
        runTest {
            val p =
                provider {
                    """{"name":"Album Satu","images":[{"url":"https://i.scdn.co/image/cover"}],"tracks":{"items":[
                        {"id":"T1","name":"Lagu 1","duration_ms":180000,"artists":[{"name":"Artis"}]}],"next":null}}"""
                }
            val t = (p.playlistTracks("album:A1") as Outcome.Ok).value.single()
            assertEquals("T1", t.providerId)
            assertEquals("Album Satu", t.track.album)
            assertEquals(180, t.track.durationSeconds)
            assertTrue(t.track.coverUrl?.contains("cover") == true)
        }

    @Test
    fun episodePodcastJadiLaguBernamaAcara() =
        runTest {
            val p =
                provider { url ->
                    if (url.contains("/me")) {
                        """{"country":"ID"}"""
                    } else {
                        """{"name":"Acara","images":[{"url":"https://i.scdn.co/image/show"}],"episodes":{"items":[
                            {"id":"E1","name":"Episode 1","duration_ms":600000,"images":[]}],"next":null}}"""
                    }
                }
            val t = (p.playlistTracks("show:S1") as Outcome.Ok).value.single()
            assertEquals("Episode 1", t.track.title)
            assertEquals("Acara", t.track.artistText)
            assertEquals("https://open.spotify.com/episode/E1", t.track.externalUrl)
        }
}
