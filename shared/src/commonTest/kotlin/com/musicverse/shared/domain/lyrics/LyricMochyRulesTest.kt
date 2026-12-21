package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.playerui.LyricSide
import com.musicverse.shared.playerui.lyricSides
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LyricMochyRulesTest {
    private fun synced(origin: LyricOrigin, vararg texts: String) =
        LyricsResult.Synced(texts.mapIndexed { i, t -> LyricLine(i * 5.0, t) }, null, emptyList(), origin)

    private fun offer(origin: LyricOrigin, result: LyricsResult) = LyricOffer(origin, result, MatchGrade.Exact)

    private val prefs = LyricProviderPrefs(bestMatch = true)

    @Test
    fun originalScriptBeatsTranslationEvenWithHigherPriority() {
        val english = offer(LyricOrigin.LyricsPlus, synced(LyricOrigin.LyricsPlus, "I love you", "Do not go"))
        val korean = offer(LyricOrigin.Lrclib, synced(LyricOrigin.Lrclib, "사랑해 너를", "가지 마"))
        val picker = LyricPicker(prefs, "밤편지 아이유")
        assertEquals(LyricOrigin.Lrclib, picker.pick(listOf(english, korean))?.origin)
        assertFalse(picker.canStop(listOf(english), setOf(LyricOrigin.Lrclib)))
    }

    @Test
    fun chineseSourceDoesNotOutrankOthersForNonChineseSong() {
        val chinese = offer(LyricOrigin.Kugou, synced(LyricOrigin.Kugou, "hello there", "my friend"))
        val other = offer(LyricOrigin.Lrclib, synced(LyricOrigin.Lrclib, "hello there", "my friend"))
        assertEquals(LyricOrigin.Lrclib, LyricPicker(prefs, "Hello").pick(listOf(chinese, other))?.origin)
        assertEquals(LyricOrigin.Kugou, LyricPicker(prefs, "Hello").pick(listOf(chinese))?.origin)
    }

    @Test
    fun duetBeatsSingleVoiceAtTheSameTiming() {
        val solo = offer(LyricOrigin.Lrclib, synced(LyricOrigin.Lrclib, "a", "b"))
        val duet = offer(
            LyricOrigin.Netease,
            LyricsResult.Synced(listOf(LyricLine(0.0, "a", agent = "v1"), LyricLine(5.0, "b", agent = "v2")), null, emptyList(), LyricOrigin.Netease),
        )
        assertEquals(LyricOrigin.Netease, LyricPicker(prefs, "漢字").pick(listOf(solo, duet))?.origin)
        assertEquals(listOf(LyricSide.Left, LyricSide.Right), lyricSides(listOf(LyricLine(0.0, "a"), LyricLine(1.0, "b", agent = "v2"))))
    }

    @Test
    fun syllablePiecesMergeAndDroppedSpacesReturn() {
        val merged = repairLines(
            listOf(LyricLine(0.0, "waiting now", words = listOf(LyricWord(0.0, 0.2, "wait"), LyricWord(0.2, 0.4, "ing "), LyricWord(0.4, 0.6, "now")))),
        ).single()
        assertEquals(listOf("waiting ", "now"), merged.words.map { it.text })
        assertEquals(0.4, merged.words.first().end)
        val glued = (0 until 3).map { i ->
            LyricLine(i * 5.0, "iloveyou", words = listOf(LyricWord(0.0, 1.0, "i"), LyricWord(1.0, 2.0, "love"), LyricWord(2.0, 3.0, "you")))
        }
        assertEquals("i love you", repairLines(glued).first().text)
    }

    @Test
    fun sameStampLyricsBecomePlainAndEntitiesDecode() {
        val result = repairLyrics(synced(LyricOrigin.Lrclib, "x").copy(lines = listOf(LyricLine(0.0, "it&apos;s"), LyricLine(0.0, "b &amp; c"))))
        val plain = result as LyricsResult.Plain
        assertEquals(listOf("it's", "b & c"), plain.lines)
    }

    @Test
    fun romanizesHangulCyrillicAndDevanagari() {
        assertEquals("saranghae", LyricRomanizer.romanize("사랑해"))
        assertEquals("privet", LyricRomanizer.romanize("привет"))
        assertTrue(LyricRomanizer.romanize("दिल") != null)
        assertNull(LyricRomanizer.romanize("hello"))
        assertNull(LyricRomanizer.romanize("こんにちは"))
    }

    @Test
    fun latinLanguageIsDetected() {
        assertEquals("id", LyricScript.latinLanguage("aku ingin kau tahu bahwa hati ini selalu untuk kamu dan tidak akan pergi"))
    }
}
