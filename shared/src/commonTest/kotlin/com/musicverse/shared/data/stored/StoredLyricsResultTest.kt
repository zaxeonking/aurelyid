package com.musicverse.shared.data.stored

import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.LyricOrigin
import com.musicverse.shared.domain.lyrics.LyricVersion
import com.musicverse.shared.domain.lyrics.LyricWord
import com.musicverse.shared.domain.lyrics.LyricsResult
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tulis lalu baca ulang (`encodeLyricsResult` -> `parseStoredLyricsResult`); data legacy: `Lyrics175GoldenTest`. */
class StoredLyricsResultTest {
    private fun roundTrip(result: LyricsResult): LyricsResult? =
        encodeLyricsResult(result)?.let { parseStoredLyricsResult(Json.parseToJsonElement(it)) }

    private val full =
        LyricsResult.Synced(
            lines =
                listOf(
                    LyricLine(
                        time = 1.5,
                        text = "baris",
                        end = 3.0,
                        words = listOf(LyricWord(1.5, 2.0, "ba"), LyricWord(2.0, 3.0, "ris")),
                        agent = "v1",
                        background = true,
                        translation = "line",
                        transliteration = "baris",
                        transliterationWords = listOf(LyricWord(1.5, 3.0, "baris")),
                    ),
                    LyricLine(time = 4.0, text = ""),
                ),
            duration = 200.0,
            alternatives =
                listOf(
                    LyricVersion(listOf(LyricLine(2.0, "alt")), 199.0),
                    LyricVersion(listOf(LyricLine(3.0, "x")), null),
                ),
            source = LyricOrigin.LyricsPlus,
            wordSynced = true,
        )

    @Test
    fun syncedWithEveryOptionalFieldRoundTrips() {
        assertEquals(full, roundTrip(full))
    }

    @Test
    fun plainAndInstrumentalRoundTrip() {
        val plain = LyricsResult.Plain(listOf("a", "", "c"), 120.5, LyricOrigin.Ovh)
        assertEquals(plain, roundTrip(plain))
        val bare = LyricsResult.Plain(listOf("a"), null, null)
        assertEquals(bare, roundTrip(bare))
        assertEquals(LyricsResult.Instrumental, roundTrip(LyricsResult.Instrumental))
    }

    @Test
    fun everyOriginSurvivesTheRoundTrip() {
        for (origin in LyricOrigin.entries) {
            val r = LyricsResult.Plain(listOf("a"), null, origin)
            assertEquals(r, roundTrip(r))
        }
    }

    @Test
    fun notFoundIsNeverWritten() {
        assertNull(encodeLyricsResult(LyricsResult.None))
    }

    @Test
    fun jsonShapeMatchesTheLegacyFormat() {
        val result = LyricsResult.Synced(listOf(LyricLine(1.0, "a")), null, emptyList(), LyricOrigin.YtMusic)
        val json = encodeLyricsResult(result)!!
        val obj = Json.parseToJsonElement(json).toString()
        assertTrue(obj.contains("\"kind\":\"synced\""))
        assertTrue(obj.contains("\"source\":\"ytmusic\""))
        assertTrue(obj.contains("\"duration\":null"))
        assertTrue(obj.contains("\"alternatives\":[]"))
        assertTrue(!obj.contains("wordSynced"))
    }
}
