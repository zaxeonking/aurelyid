package com.musicverse.shared.data.remote

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.parseJsonText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Fixture buatan tangan menurut format `json3` yang umum dikenal, BUKAN rekaman respons asli. */
class YoutubeCaptionsTest {
    @Test
    fun json3BecomesTimedLinesWithoutSoundTagsOrOverlap() {
        val json =
            """{"events":[
            {"tStartMs":1000,"dDurationMs":4000,"segs":[{"utf8":"halo "},{"utf8":"dunia"}]},
            {"tStartMs":2000,"aAppend":1,"segs":[{"utf8":"\n"}]},
            {"tStartMs":3000,"dDurationMs":1000,"segs":[{"utf8":"[Music]"}]},
            {"tStartMs":4000,"dDurationMs":1000,"segs":[{"utf8":"lagi"}]}]}"""
        val lines = parseJson3Captions((parseJsonText(json) as Outcome.Ok).value)
        assertEquals(listOf("halo dunia", "lagi"), lines.map { it.text })
        assertEquals(4.0, lines.first().end)
    }

    @Test
    fun uploadedTrackInAnotherLanguageIsNotTreatedAsLyrics() {
        val tracks = listOf(CaptionTrack("a", "ja", auto = true), CaptionTrack("e", "en", auto = false))
        assertNull(pickCaptionTrack(tracks, auto = false))
        assertEquals("a", pickCaptionTrack(tracks, auto = true)?.url)
    }
}
