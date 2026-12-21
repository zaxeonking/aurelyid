package com.musicverse.shared.data.stored

import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.LyricOffset
import com.musicverse.shared.domain.lyrics.LyricOrigin
import com.musicverse.shared.domain.lyrics.LyricPriority
import com.musicverse.shared.domain.lyrics.LyricSourceId
import com.musicverse.shared.domain.lyrics.LyricVersion
import com.musicverse.shared.domain.lyrics.LyricWord
import com.musicverse.shared.domain.lyrics.LyricsResult
import com.musicverse.shared.domain.lyrics.WordProviderId
import com.musicverse.shared.domain.lyrics.lyricPinKey
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

// DIHASILKAN oleh docs/migration/17-5-gen-kotlin-tests.py dari keluaran kode LEGACY (lyricProviderPrefs.ts,
// lyricSourcePins.ts, lyricOffset.ts, offlineLyrics.ts). Jangan disunting tangan. Kotlin belum dikompilasi/dijalankan.
@Suppress("ktlint:standard:max-line-length")
class Lyrics175GoldenTest {
    private class Prefs(
        val raw: String?,
        val priority: LyricPriority,
        val wordSync: Boolean,
        val order: List<WordProviderId>,
        val disabled: List<WordProviderId>,
        val signature: String,
    )

    @Test
    fun providerPrefsMatchLegacy() {
        val cases =
            listOf(
                Prefs(null, LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("not json", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("[]", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("null", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("5", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("\"x\"", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("{}", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("{\"priority\":\"word\"}", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("{\"priority\":\"bogus\",\"wordSync\":false}", LyricPriority.Word, false, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "off+word"),
                Prefs("{\"wordSync\":\"yes\"}", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("{\"wordSync\":0}", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("{\"order\":[\"betterlyrics\"]}", LyricPriority.Word, true, listOf(WordProviderId.BetterLyrics, WordProviderId.LyricsPlus, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "betterlyrics,lyricsplus,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("{\"order\":[\"betterlyrics\",\"betterlyrics\",\"lyricsplus\",\"zzz\",5]}", LyricPriority.Word, true, listOf(WordProviderId.BetterLyrics, WordProviderId.LyricsPlus, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "betterlyrics,lyricsplus,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("{\"disabled\":[\"lyricsplus\",\"lyricsplus\",\"x\"]}", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(WordProviderId.LyricsPlus), "betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("{\"order\":\"lyricsplus\"}", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("{\"priority\":\"lrclib\",\"wordSync\":true,\"order\":[\"betterlyrics\",\"lyricsplus\"],\"disabled\":[\"betterlyrics\"]}", LyricPriority.Lrclib, true, listOf(WordProviderId.BetterLyrics, WordProviderId.LyricsPlus, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(WordProviderId.BetterLyrics), "lyricsplus,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+lrclib"),
                Prefs("{\"wordSync\":false,\"disabled\":[\"lyricsplus\",\"betterlyrics\"]}", LyricPriority.Word, false, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics), "off+word"),
                Prefs("{\"priority\":5}", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("{\"order\":[null,{\"a\":1},\"lyricsplus\"]}", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(), "lyricsplus,betterlyrics,simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
                Prefs("{\"wordSync\":true,\"disabled\":[\"lyricsplus\",\"betterlyrics\"]}", LyricPriority.Word, true, listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou, WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption), listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics), "simpmusic,kugou,unison,qqmusic,lrcred,ytsubtitle,ytauto+word"),
            )
        for (c in cases) {
            val p = parseLyricProviderPrefs(c.raw)
            assertEquals(c.priority, p.priority, "priority ${c.raw}")
            assertEquals(c.wordSync, p.wordSync, "wordSync ${c.raw}")
            assertEquals(c.order, p.order, "order ${c.raw}")
            assertEquals(c.disabled, p.disabled, "disabled ${c.raw}")
            assertEquals(c.signature, p.signature(), "signature ${c.raw}")
        }
    }

    @Test
    fun pinReadMatchesLegacy() {
        val cases =
            listOf(
                "{\"hello|adele\":{\"source\":\"ovh\",\"at\":5}}" to "ovh",
                "{\"hello|adele\":{\"source\":\"nope\",\"at\":5}}" to null,
                "{\"hello|adele\":null}" to null,
                "{\"hello|adele\":5}" to null,
                "[]" to null,
                "null" to null,
                "garbage" to null,
                "{\"hello|adele\":{\"source\":\"word\"}}" to "word",
                "{\"HELLO|ADELE\":{\"source\":\"ovh\",\"at\":1}}" to null,
                "{\"hello|adele\":{\"source\":\"ytmusic\",\"at\":\"x\"}}" to "ytmusic",
                "{\"other|x\":{\"source\":\"lrclib\",\"at\":1}}" to null,
                null to null,
            )
        for ((raw, expected) in cases) {
            assertEquals(expected, parseLyricPins(raw)[lyricPinKey("Hello", "Adele")]?.source?.id, "pin $raw")
        }
    }

    private class PinOp(
        val title: String,
        val artists: String?,
        val source: LyricSourceId?,
        val at: Long,
    )

    private class PinCase(
        val name: String,
        val init: String?,
        val ops: List<PinOp>,
        val keys: List<String>,
        val triples: List<Triple<String, String, Double>>?,
    )

    private fun ks(
        from: Int,
        to: Int,
    ): List<String> = (from..to).map { "k$it|" }

    private fun entries(
        n: Int,
        at: (Int) -> Int,
    ) = (0 until n).joinToString(",") { i -> "\"k$i|\":{\"source\":\"ovh\",\"at\":${at(i)}}" }

    private fun bigInit(name: String): String? =
        when (name) {
            "trimOldestByAt" -> "{${entries(500) { 1000 - it }}}"
            "trimTiesByInsertion" -> "{${entries(500) { 5 }}}"
            "trimWithMissingAt" -> "{${entries(499) { it + 10 }},\"noat|\":{\"source\":\"ovh\"}}"
            "trimMissingAtIsLowest" -> "{${entries(499) { it + 1 }},\"noat|\":{\"source\":\"ovh\"}}"
            "noTrimAtExactLimit" -> "{${entries(499) { it }}}"
            "replaceAtLimitNoTrim" -> "{${entries(500) { it }}}"
            else -> null
        }

    @Test
    fun pinWriteMatchesLegacy() {
        val cases =
            listOf(
                PinCase("addToEmpty", null, listOf(PinOp("Hello", "Adele", LyricSourceId.Ovh, 100L)), listOf("hello|adele"), listOf(Triple("hello|adele", "ovh", 100.0))),
                PinCase("replaceKeepsPosition", "{\"hello|adele\":{\"source\":\"ovh\",\"at\":1},\"b|c\":{\"source\":\"word\",\"at\":2}}", listOf(PinOp("Hello", "Adele", LyricSourceId.Lrclib, 50L)), listOf("hello|adele") + listOf("b|c"), listOf(Triple("hello|adele", "lrclib", 50.0), Triple("b|c", "word", 2.0))),
                PinCase("removeMissing", "{\"b|c\":{\"source\":\"word\",\"at\":2}}", listOf(PinOp("Hello", "Adele", null, 9L)), listOf("b|c"), listOf(Triple("b|c", "word", 2.0))),
                PinCase("removeExisting", "{\"hello|adele\":{\"source\":\"ovh\",\"at\":1},\"b|c\":{\"source\":\"word\",\"at\":2}}", listOf(PinOp("Hello", "Adele", null, 9L)), listOf("b|c"), listOf(Triple("b|c", "word", 2.0))),
                PinCase("removeLastLeavesEmptyObject", "{\"hello|adele\":{\"source\":\"ovh\",\"at\":1}}", listOf(PinOp("Hello", "Adele", null, 9L)), emptyList(), listOf()),
                PinCase("noArtists", null, listOf(PinOp("Solo", null, LyricSourceId.Netease, 7L)), listOf("solo|"), listOf(Triple("solo|", "netease", 7.0))),
                PinCase("upperCaseKey", null, listOf(PinOp("\u00DCBER", "\u0130", LyricSourceId.Word, 7L)), listOf("\u00FCber|i\u0307"), listOf(Triple("\u00FCber|i\u0307", "word", 7.0))),
                PinCase("twoOps", null, listOf(PinOp("A", "B", LyricSourceId.Ovh, 1L), PinOp("C", "D", LyricSourceId.Word, 2L), PinOp("A", "B", null, 3L)), listOf("c|d"), listOf(Triple("c|d", "word", 2.0))),
                PinCase("trimOldestByAt", null, listOf(PinOp("new", "x", LyricSourceId.Ovh, 2000L)), ks(0, 498) + listOf("new|x"), null),
                PinCase("trimTiesByInsertion", null, listOf(PinOp("new", "x", LyricSourceId.Ovh, 2000L)), ks(1, 499) + listOf("new|x"), null),
                PinCase("trimWithMissingAt", null, listOf(PinOp("new", "x", LyricSourceId.Ovh, 2000L)), ks(0, 498) + listOf("new|x"), null),
                PinCase("trimMissingAtIsLowest", null, listOf(PinOp("new", "x", LyricSourceId.Ovh, 2000L)), ks(0, 498) + listOf("new|x"), null),
                PinCase("noTrimAtExactLimit", null, listOf(PinOp("new", "x", LyricSourceId.Ovh, 2000L)), ks(0, 498) + listOf("new|x"), null),
                PinCase("replaceAtLimitNoTrim", null, listOf(PinOp("k3", "", LyricSourceId.Word, 2000L)), ks(0, 499), null),
                PinCase("dropsInvalidOnWrite", "{\"x|y\":{\"source\":\"bad\",\"at\":1},\"hello|adele\":{\"source\":\"ovh\",\"at\":1}}", listOf(PinOp("q", "r", LyricSourceId.Ovh, 3L)), listOf("hello|adele") + listOf("q|r"), listOf(Triple("hello|adele", "ovh", 1.0), Triple("q|r", "ovh", 3.0))),
            )
        for (c in cases) {
            var pins = parseLyricPins(c.init ?: bigInit(c.name))
            for (op in c.ops) pins = withLyricPin(pins, lyricPinKey(op.title, op.artists), op.source, op.at)
            val roundTrip = parseLyricPins(encodeLyricPins(pins))
            assertEquals(c.keys, roundTrip.keys.toList(), "keys ${c.name}")
            if (c.triples != null) {
                assertEquals(c.triples, roundTrip.map { (key, pin) -> Triple(key, pin.source.id, pin.at) }, c.name)
            }
        }
    }

    @Test
    fun offsetReadMatchesLegacy() {
        val cases =
            listOf(
                "1.25" to 1.3,
                "-31" to -30.0,
                "31" to 30.0,
                "\"1\"" to 0.0,
                "null" to 0.0,
                "true" to 0.0,
                "abc" to 0.0,
                "0.04" to 0.0,
                "-0.05" to 0.0,
                "0.15" to 0.2,
                "2.5e0" to 2.5,
                "0" to 0.0,
                "-0" to 0.0,
                "30" to 30.0,
                "-30" to -30.0,
                "29.96" to 30.0,
                "0.25" to 0.3,
                "0.35" to 0.4,
                "1e999" to 0.0,
                "[]" to 0.0,
                "{}" to 0.0,
                null to 0.0,
            )
        for ((raw, expected) in cases) assertEquals(expected + 0.0, parseLyricOffset(raw) + 0.0, "offset $raw")
    }

    @Test
    fun offsetWriteMatchesLegacy() {
        val cases =
            listOf(
                Triple(0.04, null, 0.0),
                Triple(0.05, 0.1, 0.1),
                Triple(-0.05, null, 0.0),
                Triple(0.15, 0.2, 0.2),
                Triple(1.04, 1.0, 1.0),
                Triple(30.04, 30.0, 30.0),
                Triple(-30.5, -30.0, -30.0),
                Triple(29.96, 30.0, 30.0),
                Triple(0.0, null, 0.0),
                Triple(-0.04, null, 0.0),
                Triple(0.25, 0.3, 0.3),
                Triple(0.35, 0.4, 0.4),
                Triple(12.345, 12.3, 12.3),
                Triple(100.0, 30.0, 30.0),
                Triple(-100.0, -30.0, -30.0),
            )
        for ((value, stored, expected) in cases) {
            val next = LyricOffset.clamp(value)
            assertEquals(expected + 0.0, next + 0.0, "clamp $value")
            assertEquals(stored ?: 0.0, next + 0.0, "stored $value")
        }
    }

    @Test
    fun offsetKeyMatchesLegacy() {
        val cases =
            listOf(
                "" to null,
                "Judul|Artis" to "musicverse:lyricsOffset:judul|artis",
                "\u00DCBER|\u0130" to "musicverse:lyricsOffset:\u00FCber|i\u0307",
            )
        for ((key, expected) in cases) assertEquals(expected, LyricOffset.storageKey(key.ifEmpty { null }), "key $key")
    }

    private class Stored(
        val name: String,
        val input: String,
        val expected: LyricsResult?,
    )

    @Test
    fun parseStoredLyricsResultMatchesLegacy() {
        val cases =
            listOf(
                Stored("instrumental", "{\"kind\": \"instrumental\"}", LyricsResult.Instrumental),
                Stored("instrumentalExtra", "{\"kind\": \"instrumental\", \"lines\": []}", LyricsResult.Instrumental),
                Stored("plainOk", "{\"kind\": \"plain\", \"lines\": [\"a\", \"b\"], \"duration\": 200, \"source\": \"ovh\"}", LyricsResult.Plain(listOf("a", "b"), 200.0, LyricOrigin.Ovh)),
                Stored("plainNoDuration", "{\"kind\": \"plain\", \"lines\": [\"a\"]}", LyricsResult.Plain(listOf("a"), null, null)),
                Stored("plainEmpty", "{\"kind\": \"plain\", \"lines\": [], \"duration\": 1}", null),
                Stored("plainNonString", "{\"kind\": \"plain\", \"lines\": [\"a\", 3]}", null),
                Stored("plainBlankLine", "{\"kind\": \"plain\", \"lines\": [\"\", \"a\"], \"duration\": 0}", LyricsResult.Plain(listOf("", "a"), 0.0, null)),
                Stored("plainSourceUnknown", "{\"kind\": \"plain\", \"lines\": [\"a\"], \"source\": \"foo\"}", LyricsResult.Plain(listOf("a"), null, null)),
                Stored("plainDurationString", "{\"kind\": \"plain\", \"lines\": [\"a\"], \"duration\": \"5\"}", LyricsResult.Plain(listOf("a"), null, null)),
                Stored("plainNotArray", "{\"kind\": \"plain\", \"lines\": \"abc\"}", null),
                Stored("syncedMinimal", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\"}], \"duration\": null, \"alternatives\": []}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedNoAlternativesField", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\"}], \"duration\": 3.5}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), 3.5, emptyList(), null, false)),
                Stored("syncedFull", "{\"kind\": \"synced\", \"source\": \"lyricsplus\", \"wordSynced\": true, \"duration\": 200, \"alternatives\": [{\"lines\": [{\"time\": 2, \"text\": \"a\"}], \"duration\": 199}], \"lines\": [{\"time\": 1, \"text\": \"a\", \"end\": 3, \"agent\": \"v1\", \"background\": true, \"translation\": \"tr\", \"transliteration\": \"tl\", \"words\": [{\"time\": 1, \"end\": 2, \"text\": \"w\"}, {\"time\": 2, \"end\": 3, \"text\": \"x\"}], \"transliterationWords\": [{\"time\": 1, \"end\": 2, \"text\": \"ww\"}]}, {\"time\": 4, \"text\": \"\"}]}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = 3.0, words = listOf(LyricWord(1.0, 2.0, "w"), LyricWord(2.0, 3.0, "x")), agent = "v1", background = true, translation = "tr", transliteration = "tl", transliterationWords = listOf(LyricWord(1.0, 2.0, "ww"))), LyricLine(time = 4.0, text = "", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), 200.0, listOf(LyricVersion(listOf(LyricLine(time = 2.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), 199.0)), LyricOrigin.LyricsPlus, true)),
                Stored("syncedBadLine", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\"}, {\"text\": \"no time\"}]}", null),
                Stored("syncedLineNoText", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1}]}", null),
                Stored("syncedEmptyLines", "{\"kind\": \"synced\", \"lines\": []}", null),
                Stored("syncedNotArray", "{\"kind\": \"synced\", \"lines\": {}}", null),
                Stored("syncedAltMixed", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\"}], \"alternatives\": [{\"lines\": [{\"time\": 5, \"text\": \"a\"}], \"duration\": 10}, {\"lines\": [], \"duration\": 1}, null, 4, {\"lines\": [{\"bad\": 1}]}, {\"lines\": [{\"time\": 6, \"text\": \"a\"}], \"duration\": \"x\"}, {\"lines\": [{\"time\": 7, \"text\": \"a\"}]}]}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, listOf(LyricVersion(listOf(LyricLine(time = 5.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), 10.0), LyricVersion(listOf(LyricLine(time = 6.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null), LyricVersion(listOf(LyricLine(time = 7.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null)), null, false)),
                Stored("syncedAltNotArray", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\"}], \"alternatives\": \"x\"}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedWordSyncedFalse", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\"}], \"wordSynced\": false}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedWordSyncedString", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\"}], \"wordSynced\": \"yes\"}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedSourceUnknown", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\"}], \"source\": \"foo\"}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedBadWordDropsAllWords", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\", \"words\": [{\"time\": 1, \"end\": 2, \"text\": \"w\"}, {\"time\": 1}]}]}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedEmptyWords", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\", \"words\": []}]}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedWordMissingEnd", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\", \"words\": [{\"time\": 1, \"text\": \"w\"}]}]}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedTranslationEmpty", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\", \"translation\": \"\", \"transliteration\": \"\"}]}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedTranslationNumber", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\", \"translation\": 5, \"transliteration\": true}]}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedEndString", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\", \"end\": \"3\"}]}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedAgentNumber", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\", \"agent\": 5}]}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedBackgroundString", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\", \"background\": \"true\"}]}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedBackgroundFalse", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\", \"background\": false}]}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("syncedBadTransliterationWords", "{\"kind\": \"synced\", \"lines\": [{\"time\": 1, \"text\": \"a\", \"transliterationWords\": [{\"nope\": 1}]}]}", LyricsResult.Synced(listOf(LyricLine(time = 1.0, text = "a", end = null, words = emptyList(), agent = null, background = false, translation = null, transliteration = null, transliterationWords = emptyList())), null, emptyList(), null, false)),
                Stored("noneKind", "{\"kind\": \"none\"}", null),
                Stored("unknownKind", "{\"kind\": \"weird\", \"lines\": [{\"time\": 1, \"text\": \"a\"}]}", null),
                Stored("noKind", "{\"lines\": [{\"time\": 1, \"text\": \"a\"}]}", null),
                Stored("nullValue", "null", null),
                Stored("stringValue", "\"x\"", null),
                Stored("arrayValue", "[]", null),
                Stored("numberValue", "3", null),
            )
        for (c in cases) {
            assertEquals(c.expected, parseStoredLyricsResult(Json.parseToJsonElement(c.input)), c.name)
        }
    }
}
