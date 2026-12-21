package com.musicverse.shared.data.mapper

import com.musicverse.shared.data.dto.PlaybackDataDto
import com.musicverse.shared.data.dto.PlaybackResponseDto
import com.musicverse.shared.domain.audio.PlaybackMetadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class PlaybackMapperTest {
    private fun dto(
        duration: String = "3:05",
        cover: String = "c",
        spotifyUrl: String = "https://open.spotify.com/track/abc",
        year: Int? = 2020,
    ) = PlaybackResponseDto(
        author = "me",
        data =
            PlaybackDataDto(
                title = "T",
                artist = "A",
                album = "Al",
                duration = duration,
                year = year,
                cover = cover,
                spotifyUrl = spotifyUrl,
                mp3Url = "https://secret.test/a.mp3",
            ),
    )

    @Test
    fun mapsMetadata() {
        assertEquals(
            PlaybackMetadata(
                title = "T",
                artistText = "A",
                album = "Al",
                durationSeconds = 185,
                year = 2020,
                coverUrl = "c",
                spotifyUrl = "https://open.spotify.com/track/abc",
            ),
            dto().toPlaybackMetadata(),
        )
    }

    @Test
    fun emptyDurationCoverAndUrlBecomeNull() {
        val m = dto(duration = "", cover = "  ", spotifyUrl = "", year = null).toPlaybackMetadata()
        assertNull(m.durationSeconds)
        assertNull(m.coverUrl)
        assertNull(m.spotifyUrl)
        assertNull(m.year)
    }

    @Test
    fun invalidDurationTextIsNull() {
        assertNull(dto(duration = "abc").toPlaybackMetadata().durationSeconds)
        assertNull(dto(duration = "0:00").toPlaybackMetadata().durationSeconds)
    }

    @Test
    fun thirdPartyAudioUrlNeverReachesMetadata() {
        assertFalse(dto().toPlaybackMetadata().toString().contains("secret.test"))
    }
}
