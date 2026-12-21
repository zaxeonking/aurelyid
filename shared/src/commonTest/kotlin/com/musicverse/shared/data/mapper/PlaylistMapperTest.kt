package com.musicverse.shared.data.mapper

import com.musicverse.shared.data.dto.SpotifyPlaylistDto
import com.musicverse.shared.data.dto.SpotifyTrackDto
import com.musicverse.shared.domain.playlist.PlaylistKind
import com.musicverse.shared.domain.track.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaylistMapperTest {
    private val trackUrl = "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"

    private fun dtoTrack(
        title: String = "Judul",
        url: String = trackUrl,
        duration: String = "3:05",
        cover: String = "https://img/x.jpg",
    ) = SpotifyTrackDto(cover = cover, title = title, artists = "A, B", album = "Alb", duration = duration, url = url)

    @Test
    fun idIsIndexPlusSpotifyIdOrTrack() {
        assertEquals(TrackId("0-4uLU6hMCjMI75M1A2tKUQC"), playlistTrackId(0, trackUrl))
        assertEquals(TrackId("7-track"), playlistTrackId(7, "https://example.com/x"))
    }

    @Test
    fun sameSongTwiceGetsDistinctIds() {
        val dto = SpotifyPlaylistDto(null, "Mix", "", listOf(dtoTrack(), dtoTrack()))
        val ids = dto.toRemotePlaylist("pid", "https://open.spotify.com/playlist/pid").tracks.map { it.id.value }
        assertEquals(listOf("0-4uLU6hMCjMI75M1A2tKUQC", "1-4uLU6hMCjMI75M1A2tKUQC"), ids)
    }

    @Test
    fun mapsTrackFields() {
        val track = dtoTrack().toTrack(TrackId("0-x"))
        assertEquals("Judul", track.title)
        assertEquals("A, B", track.artistText)
        assertEquals("Alb", track.album)
        assertEquals(185, track.durationSeconds)
        assertEquals("https://img/x.jpg", track.coverUrl)
        assertEquals(trackUrl, track.externalUrl)
        assertNull(track.isrc)
    }

    @Test
    fun blankCoverAndUnknownDurationBecomeNull() {
        val track = dtoTrack(cover = "", duration = "").toTrack(TrackId("0-x"))
        assertNull(track.coverUrl)
        assertNull(track.durationSeconds)
    }

    @Test
    fun playlistComesFromCallerValidatedIdAndUrl() {
        val dto = SpotifyPlaylistDto("Ani", "Mix", "", listOf(dtoTrack()))
        val playlist = dto.toRemotePlaylist("pid", "https://open.spotify.com/playlist/pid")
        assertEquals("pid", playlist.id)
        assertEquals("https://open.spotify.com/playlist/pid", playlist.url)
        assertEquals("Ani", playlist.author)
        assertNull(playlist.coverUrl)
        assertEquals(PlaylistKind.Remote, playlist.kind)
        assertEquals(emptyList(), playlist.related)
    }
}
