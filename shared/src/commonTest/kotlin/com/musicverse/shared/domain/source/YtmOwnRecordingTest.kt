package com.musicverse.shared.domain.source

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YtmOwnRecordingTest {
    private fun wanted(
        id: String?,
        podcast: Boolean = false,
    ) = WantedTrack("Yellow", "Coldplay", 266, trackId = id, podcast = podcast)

    @Test
    fun ytmTrackIdGivesItsOwnRecording() {
        val pick = wanted("ytm-abc123").ytmSongPickFromId()
        assertEquals("ytmusic", pick?.pluginId)
        assertEquals("abc123", pick?.hit?.id)
    }

    @Test
    fun otherIdsAndPodcastsGiveNoPick() {
        assertNull(wanted("0-track-xyz").ytmSongPickFromId())
        assertNull(wanted("ytm-").ytmSongPickFromId())
        assertNull(wanted(null).ytmSongPickFromId())
        assertNull(wanted("ytm-abc", podcast = true).ytmSongPickFromId())
    }

    @Test
    fun versionFlagsFollowVideoType() {
        fun hit(type: String?) = SourceHit("i", "t", "a", "", 1.0, "", type)
        assertTrue(hit("MUSIC_VIDEO_TYPE_ATV").isSongRecording)
        assertTrue(hit("MUSIC_VIDEO_TYPE_OMV").isOtherVersion)
        assertTrue(hit("MUSIC_VIDEO_TYPE_UGC").isOtherVersion)
        assertFalse(hit(null).isOtherVersion)
        assertFalse(hit(null).isSongRecording)
    }
}
