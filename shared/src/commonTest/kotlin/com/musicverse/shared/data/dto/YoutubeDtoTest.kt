package com.musicverse.shared.data.dto

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.Outcome
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

/** Baris YouTube Music: [meta] = isi kolom kedua (runs digabung). */
private fun songRow(
    id: String = "vid1",
    title: String = "Title",
    meta: String = "Song • Artist • Album • 3:45",
): String =
    """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id"},"flexColumns":[""" +
        """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"$title"}]}}},""" +
        """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"$meta"}]}}}],""" +
        """"thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":""" +
        """[{"url":"https://i/small"},{"url":"https://i/big"}]}}}}}"""

private fun musicBody(vararg rows: String): JsonElement {
    val items = rows.joinToString(",")
    return json("""{"contents":{"tab":[{"shelf":{"contents":[$items]}}]}}""")
}

private fun videoRow(
    id: String = "yv1",
    length: String = """{"simpleText":"4:05"}""",
    owner: String = """{"runs":[{"text":"Chan - Topic"}]}""",
    title: String = """{"runs":[{"text":"Vid "},{"text":"Title"}]}""",
    extra: String = "",
): String =
    """{"videoRenderer":{"videoId":"$id","title":$title,"lengthText":$length,"ownerText":$owner,$extra""" +
        """"thumbnail":{"thumbnails":[{"url":"a"},{"url":"b"}]}}}"""

private fun videoBody(vararg rows: String) = json("""{"contents":[{"items":[${rows.joinToString(",")}]}]}""")

class YoutubeDtoTest {
    // ---- pencarian YouTube Music ----

    @Test
    fun musicHitReadsSongRow() {
        val hit = parseYoutubeMusicHits(musicBody(songRow())).single()
        assertEquals(YoutubeHitDto("vid1", "Title", "Artist", "Album", 225L, "https://i/big"), hit)
    }

    @Test
    fun musicHitDropsVideoPrefixAndReadsHours() {
        val hit = parseYoutubeMusicHits(musicBody(songRow(meta = "Video • Art • 1:02:03"))).single()
        assertEquals("Art", hit.artist)
        assertEquals("", hit.album)
        assertEquals(3723L, hit.durationSec)
    }

    @Test
    fun musicHitWithoutClockKeepsAllSegmentsAndNullDuration() {
        val hit = parseYoutubeMusicHits(musicBody(songRow(meta = "Song • A • B • notaclock"))).single()
        assertNull(hit.durationSec)
        assertEquals("A", hit.artist)
        assertEquals("B", hit.album)
    }

    @Test
    fun musicHitFallsBackToOverlayIdOnlyWhenPlaylistIdIsMissingOrNull() {
        val overlay =
            """"overlay":{"musicItemThumbnailOverlayRenderer":{"content":{"musicPlayButtonRenderer":""" +
                """{"playNavigationEndpoint":{"watchEndpoint":{"videoId":"ovl"}}}}}}"""
        val columns =
            """"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"T"}]}}}]"""
        fun body(playlistItem: String) =
            json("""{"a":[{"musicResponsiveListItemRenderer":{$playlistItem$overlay,$columns}}]}""")

        assertEquals("ovl", parseYoutubeMusicHits(body("")).single().id)
        assertEquals("ovl", parseYoutubeMusicHits(body(""""playlistItemData":{"videoId":null},""")).single().id)
        // String kosong BUKAN "tidak ada" (`??` JS): tidak jatuh ke overlay, hit dibuang.
        assertTrue(parseYoutubeMusicHits(body(""""playlistItemData":{"videoId":""},""")).isEmpty())
        // Angka juga tidak jatuh ke overlay.
        assertTrue(parseYoutubeMusicHits(body(""""playlistItemData":{"videoId":123},""")).isEmpty())
    }

    @Test
    fun musicHitDropsBlankTitleAndNonObjectRenderers() {
        val body =
            musicBody(songRow(title = "   "), """{"musicResponsiveListItemRenderer":"str"}""", songRow(id = "ok"))
        assertEquals(listOf("ok"), parseYoutubeMusicHits(body).map { it.id })
    }

    @Test
    fun musicHitTrimsJsWhitespaceInTitle() {
        val hit = parseYoutubeMusicHits(musicBody(songRow(title = "  Spaced ﻿"))).single()
        assertEquals("Spaced", hit.title)
    }

    @Test
    fun musicHitsAreCappedAtEightAndRendererIsNotDescended() {
        val rows = (0 until 12).map { songRow(id = "v$it", title = "T$it") }
        assertEquals((0 until 8).map { "v$it" }, parseYoutubeMusicHits(musicBody(*rows.toTypedArray())).map { it.id })
        assertTrue(parseYoutubeMusicHits(null).isEmpty())
        assertTrue(parseYoutubeMusicHits(json("[]")).isEmpty())
    }

    // ---- pencarian YouTube (video) ----

    @Test
    fun videoHitReadsDurationOwnerAndCover() {
        val hit = parseYoutubeVideoHits(videoBody(videoRow())).single()
        assertEquals(YoutubeHitDto("yv1", "Vid Title", "Chan", "", 245L, "b"), hit)
    }

    @Test
    fun videoHitWithoutReadableDurationIsDropped() {
        val live = videoRow(id = "live", length = """{"simpleText":"LIVE"}""")
        val none = videoRow(id = "none").replace(""""lengthText":{"simpleText":"4:05"},""", "")
        assertTrue(parseYoutubeVideoHits(videoBody(live, none)).isEmpty())
    }

    @Test
    fun cleanChannelStripsTopicAndVevoCaseInsensitively() {
        fun artist(owner: String) =
            parseYoutubeVideoHits(videoBody(videoRow(owner = """{"runs":[{"text":"$owner"}]}"""))).single().artist
        assertEquals("ArtistA", artist("ArtistAVEVO"))
        assertEquals("artist", artist("artist - topic"))
        assertEquals("A", artist("A  -  TOPIC"))
        assertEquals("Topic", artist("Topic - Topic"))
        assertEquals("Plain", artist("Plain"))
    }

    @Test
    fun videoOwnerFallsBackToShortBylineWhenEmpty() {
        val row =
            videoRow(owner = """{"runs":[]}""", extra = """"shortBylineText":{"runs":[{"text":"Short - Topic"}]},""")
        assertEquals("Short", parseYoutubeVideoHits(videoBody(row)).single().artist)
        val simple = videoRow(owner = """{"simpleText":"Simple"}""")
        assertEquals("Simple", parseYoutubeVideoHits(videoBody(simple)).single().artist)
    }

    // ---- stream ----

    private fun fmt(
        mime: String = "audio/webm; codecs=\\\"opus\\\"",
        bitrate: String = "128000",
        url: String = "\"url\":\"https://rr.test/videoplayback?expire=1700000000&x=1\"",
        extra: String = "",
    ) = """{"mimeType":"$mime","bitrate":$bitrate,$url$extra}"""

    private fun player(
        adaptive: List<String>,
        formats: List<String> = emptyList(),
        config: String = "",
        status: String = "OK",
    ): JsonElement =
        json(
            """{"playabilityStatus":{"status":"$status","reason":"secret reason"},$config""" +
                """"streamingData":{"adaptiveFormats":[${adaptive.joinToString(",")}],""" +
                """"formats":[${formats.joinToString(",")}]}}""",
        )

    private fun streams(body: JsonElement?): List<YoutubeStreamDto> {
        val result = assertIs<Outcome.Ok<List<YoutubeStreamDto>>>(parseYoutubePlayerStreams(body, "UA-X"))
        return result.value
    }

    @Test
    fun streamsPreferMp4ThenBitrateAndReadExpireAndUserAgent() {
        val body =
            player(
                adaptive =
                    listOf(
                        fmt(bitrate = "50000"),
                        fmt(mime = "audio/mp4; codecs=\\\"mp4a\\\"", bitrate = "128000"),
                        fmt(bitrate = "160000"),
                    ),
                formats = listOf(fmt(mime = "audio/mp4", bitrate = "48000")),
            )
        val list = streams(body)
        assertEquals(listOf(128000L, 48000L, 160000L, 50000L), list.map { it.bitrate })
        assertEquals(1_700_000_000_000L, list[0].expiresAtMs)
        assertEquals("UA-X", list[0].userAgent)
    }

    @Test
    fun streamsSkipVideoAndCipheredFormats() {
        val body =
            player(
                listOf(
                    fmt(mime = "video/mp4"),
                    fmt(url = "\"signatureCipher\":\"abc\""),
                    fmt(url = "\"url\":\"https://ok.test/v\""),
                ),
            )
        assertEquals(listOf("https://ok.test/v"), streams(body).map { it.url })
    }

    @Test
    fun streamsReadBitrateLikeJsNumber() {
        val body = player(listOf(fmt(bitrate = "\"x\""), fmt(bitrate = "\"64000\""), fmt(bitrate = "null")))
        assertEquals(listOf(64000L, 0L, 0L), streams(body).map { it.bitrate })
    }

    @Test
    fun streamsReadExpireOnlyFromPositiveDigits() {
        fun expire(url: String) = streams(player(listOf(fmt(url = "\"url\":\"$url\"")))).single().expiresAtMs
        assertEquals(1_800_000_000_000L, expire("https://rr.test/v?a=1&expire=1800000000#f"))
        assertNull(expire("https://rr.test/v?expire=abc"))
        assertNull(expire("https://rr.test/v"))
        assertNull(expire("https://rr.test/v?expire=0"))
        assertNull(expire("not a url?expire=5"))
    }

    @Test
    fun loudnessPrefersPlayerConfigThenFormat() {
        val config = """"playerConfig":{"audioConfig":{"loudnessDb":-3.5}},"""
        val two = fmt(extra = ",\"loudnessDb\":2")
        assertEquals(-3.5, streams(player(listOf(two), config = config)).single().loudnessDb)
        assertEquals(2.0, streams(player(listOf(two))).single().loudnessDb)
        assertNull(streams(player(listOf(fmt(extra = ",\"loudnessDb\":\"x\"")))).single().loudnessDb)
        // `Number(null)` JS = 0: loudnessDb null di config dihitung 0 dan MENANG atas format.
        val nullConfig = """"playerConfig":{"audioConfig":{"loudnessDb":null}},"""
        assertEquals(0.0, streams(player(listOf(two), config = nullConfig)).single().loudnessDb)
        val text = """"playerConfig":{"audioConfig":{"loudnessDb":"-4.25"}},"""
        assertEquals(-4.25, streams(player(listOf(fmt()), config = text)).single().loudnessDb)
    }

    @Test
    fun playerStatusOtherThanOkIsBadResponseWithoutReason() {
        val denied = parseYoutubePlayerStreams(player(emptyList(), status = "LOGIN_REQUIRED"), "UA")
        assertEquals(Outcome.Err(MvError.BadResponse("player_LOGIN_REQUIRED")), denied)
        assertEquals(
            Outcome.Err(MvError.BadResponse(YoutubeParseError.PLAYER_UNKNOWN)),
            parseYoutubePlayerStreams(json("""{"playabilityStatus":{}}"""), "UA"),
        )
        assertEquals(
            Outcome.Err(MvError.BadResponse(YoutubeParseError.PLAYER_UNKNOWN)),
            parseYoutubePlayerStreams(player(emptyList(), status = "bad status!"), "UA"),
        )
        assertEquals(
            Outcome.Err(MvError.BadResponse(YoutubeParseError.PLAYER_UNKNOWN)),
            parseYoutubePlayerStreams(null, "UA"),
        )
    }

    @Test
    fun okStatusWithoutStreamingDataIsEmptyListNotError() {
        assertTrue(streams(json("""{"playabilityStatus":{"status":"OK"}}""")).isEmpty())
    }

    @Test
    fun streamToStringDoesNotLeakUrl() {
        val secret = fmt(url = "\"url\":\"https://secret.test/v?sig=TOPSECRET\"")
        val text = streams(player(listOf(secret))).single().toString()
        assertFalse("TOPSECRET" in text)
        assertFalse("secret.test" in text)
    }

    // ---- visitorData ----

    @Test
    fun visitorDataIsReadFromNestedArrayAfterGuardPrefix() {
        val payload = """[[0,1,[[[0,0,0,0,0,0,0,0,0,0,0,0,0,"VISITOR123"]]]]]"""
        assertEquals("VISITOR123", parseYoutubeVisitorData(")]}'\n$payload"))
        assertEquals("VISITOR123", parseYoutubeVisitorData(payload))
    }

    @Test
    fun visitorDataIsNullWhenMissingEmptyOrNotJson() {
        assertNull(parseYoutubeVisitorData("""[[0,1,[[[0,0,0,0,0,0,0,0,0,0,0,0,0,""]]]]]"""))
        assertNull(parseYoutubeVisitorData("""[[0,1,[[[0,0,0,0,0,0,0,0,0,0,0,0,0,7]]]]]"""))
        assertNull(parseYoutubeVisitorData("not json"))
        assertNull(parseYoutubeVisitorData("[]"))
    }

    // ---- lirik ----

    @Test
    fun lyricsBrowseIdFindsMplytAnywhere() {
        val body =
            json(
                """{"tabs":[{"endpoint":{"browseEndpoint":{"browseId":"MPLYt_abc-123"}}},""" +
                    """{"browseId":"MPLYt_zzz"}]}""",
            )
        assertEquals("MPLYt_abc-123", parseYoutubeLyricsBrowseId(body))
        assertNull(parseYoutubeLyricsBrowseId(json("""{"a":{"browseId":"FEmusic_x"}}""")))
        assertNull(parseYoutubeLyricsBrowseId(json("""{"a":{"browseId":"MPLYt"}}""")))
        assertNull(parseYoutubeLyricsBrowseId(null))
    }

    @Test
    fun plainLyricsJoinStringRunsAndNormalizeNewlines() {
        val body =
            json(
                """{"a":[{"musicDescriptionShelfRenderer":{"description":{"runs":""" +
                    """[{"text":"Line1\r\nLine2"},{"text":5},{"text":"\n  "}]}}}]}""",
            )
        assertEquals("Line1\nLine2", parseYoutubePlainLyrics(body))
        val blank = json("""{"musicDescriptionShelfRenderer":{"description":{"runs":[{"text":"   "}]}}}""")
        assertNull(parseYoutubePlainLyrics(blank))
        assertNull(parseYoutubePlainLyrics(json("""{"musicDescriptionShelfRenderer":{"description":{}}}""")))
        assertNull(parseYoutubePlainLyrics(null))
    }

    private fun timed(vararg rows: Pair<String, String>): JsonElement =
        json(
            """{"contents":[{"m":{"timedLyricsData":[""" +
                rows.joinToString(",") { (line, start) ->
                    """{"lyricLine":"$line","cueRange":{"startTimeMilliseconds":$start}}"""
                } + "]}}]}",
        )

    @Test
    fun timedLyricsBecomeLrcWithStringOrNumericStarts() {
        val body = timed("a" to "\"0\"", "b  b\\n c" to "\"1230\"", "c" to "5000")
        assertEquals("[00:00.00]a\n[00:01.23]b b c\n[00:05.00]c", parseYoutubeTimedLyricsToLrc(body))
    }

    @Test
    fun timedLyricsNeedAtLeastThreeUsableRows() {
        assertNull(parseYoutubeTimedLyricsToLrc(timed("a" to "0", "b" to "1230")))
        // Baris tanpa waktu berhingga dilewati: "x" dan undefined dibuang, null dihitung 0.
        val body = timed("a" to "0", "b" to "null", "c" to "\"x\"", "d" to "100")
        assertEquals("[00:00.00]a\n[00:00.00]b\n[00:00.10]d", parseYoutubeTimedLyricsToLrc(body))
        assertNull(parseYoutubeTimedLyricsToLrc(json("""{"timedLyricsData":null}""")))
        assertNull(parseYoutubeTimedLyricsToLrc(null))
    }

    @Test
    fun lrcStampRoundsLikeToFixedOnTheExactBinaryValue() {
        // Nilai ini dibandingkan dengan Node pada `ytLyricsParse.ts` asli (lihat 09 §4i).
        val body = timed("a" to "48815", "b" to "883505", "c" to "113145", "d" to "59999", "e" to "3600000")
        assertEquals(
            "[00:48.81]a\n[14:43.50]b\n[01:53.14]c\n[00:60.00]d\n[60:00.00]e",
            parseYoutubeTimedLyricsToLrc(body),
        )
    }

    // ---- pembantu ----

    @Test
    fun parseJsonTextRejectsBareLiteralsThatJsonParseWouldThrowOn() {
        val notJson = Outcome.Err(MvError.BadResponse(ProviderParseError.NOT_JSON))
        for (text in listOf("<html>", "oops", "12abc", "nul", "'x'", "", "{", "[1,]")) {
            assertEquals(notJson, parseJsonText(text), text)
        }
        assertEquals(Outcome.Ok(json("null")), parseJsonText(" null "))
        assertEquals(Outcome.Ok(json("12.5e3")), parseJsonText("12.5e3"))
        assertEquals(Outcome.Ok(json("true")), parseJsonText("true"))
        assertEquals(Outcome.Ok(json("\"s\"")), parseJsonText("\"s\""))
        assertEquals(Outcome.Ok(json("[1]")), parseJsonText("[1]"))
    }

    @Test
    fun parseClockAcceptsMinutesAndHoursOnly() {
        assertEquals(5L, parseClockSeconds("0:05"))
        assertEquals(225L, parseClockSeconds(" 3:45 "))
        assertEquals(3723L, parseClockSeconds("1:02:03"))
        assertNull(parseClockSeconds("3:5"))
        assertNull(parseClockSeconds("123"))
        assertNull(parseClockSeconds(""))
    }

    @Test
    fun jsNumberFollowsJavaScriptNumberForJsonValues() {
        assertTrue(null.jsNumber().isNaN())
        assertEquals(0.0, json("null").jsNumber())
        assertEquals(1.0, json("true").jsNumber())
        assertEquals(12.5, json("\"  12.5 \"").jsNumber())
        assertEquals(0.0, json("\"\"").jsNumber())
        assertEquals(1000.0, json("\"1e3\"").jsNumber())
        assertTrue(json("\"abc\"").jsNumber().isNaN())
        assertTrue(json("{}").jsNumber().isNaN())
    }

    // ---- stream video (mode Video pemutar) ----

    private fun vfmt(
        mime: String,
        height: Int,
        width: Int = height * 16 / 9,
        url: String = "\"url\":\"https://rr.test/videoplayback?expire=1700000000&h=$height\"",
    ) = """{"mimeType":"$mime","bitrate":900000,"width":$width,"height":$height,$url}"""

    private fun videoStreams(body: JsonElement?): List<YoutubeVideoStreamDto> {
        val result = assertIs<Outcome.Ok<List<YoutubeVideoStreamDto>>>(parseYoutubePlayerVideoStreams(body, "UA-V"))
        return result.value
    }

    @Test
    fun videoStreamsKeepOnlyMp4VideoWithUrlAndPreferHighestWithinCap() {
        val avc = "video/mp4; codecs=avc1.64001f"
        val body =
            player(
                adaptive =
                    listOf(
                        vfmt(avc, 1080),
                        vfmt(avc, 360),
                        vfmt(avc, 720),
                        vfmt(avc, 480),
                        vfmt("video/webm; codecs=vp9", 720),
                        vfmt(avc, 144, url = "\"signatureCipher\":\"x\""),
                        fmt(mime = "audio/mp4; codecs=mp4a.40.2"),
                    ),
            )
        val out = videoStreams(body)
        // Yang muat batas 480 p dahulu (tertinggi dahulu), baru yang lebih tinggi.
        assertEquals(listOf(480, 360, 720, 1080), out.map { it.height })
        assertTrue(out.all { it.userAgent == "UA-V" && it.mime.startsWith("video/mp4") })
        assertEquals(1_700_000_000_000L, out.first().expiresAtMs)
        assertEquals(853, out.first().width)
    }

    @Test
    fun withLowerStepsListsOnlySmallerSizesNotBelowFloorBiggestFirstOnePerHeight() {
        val avc = "video/mp4; codecs=avc1.64001f"
        val body =
            player(
                adaptive =
                    listOf(
                        vfmt(avc, 480),
                        vfmt(avc, 360),
                        vfmt("video/mp4; codecs=av01.0.08M.08", 360),
                        vfmt(avc, 240),
                        vfmt(avc, 720),
                    ),
            )
        val all = videoStreams(body)
        val top = all.first().withLowerSteps(all)
        assertEquals(480, top.height)
        // 240 p di bawah batas bawah, 720 p lebih besar: hanya 360 p (avc1 didahulukan, satu saja).
        assertEquals(listOf(360), top.lowerSteps.map { it.height })
        assertTrue(top.lowerSteps.single().mime.contains("avc1"))
        assertTrue(top.lowerSteps.all { it.lowerSteps.isEmpty() })
        // Yang sudah paling kecil tak punya langkah turun.
        val smallest = all.first { it.height == 360 }
        assertTrue(smallest.withLowerSteps(all).lowerSteps.isEmpty())
    }

    @Test
    fun videoStreamsPreferAvcOnEqualHeightAndReadMuxedFormatsToo() {
        val body =
            player(
                adaptive = listOf(vfmt("video/mp4; codecs=av01.0.08M.08", 720)),
                formats = listOf(vfmt("video/mp4; codecs=avc1.42001E", 720)),
            )
        val out = videoStreams(body)
        assertEquals(2, out.size)
        assertTrue(out.first().mime.contains("avc1"))
    }

    @Test
    fun videoStreamsRejectNonOkStatusWithoutLeakingReasonAndHideUrlInToString() {
        val denied = parseYoutubePlayerVideoStreams(player(emptyList(), status = "LOGIN_REQUIRED"), "UA")
        assertEquals(Outcome.Err(MvError.BadResponse("player_LOGIN_REQUIRED")), denied)
        assertFalse(denied.toString().contains("secret reason"))
        val one = videoStreams(player(listOf(vfmt("video/mp4; codecs=avc1.64001f", 360)))).single()
        assertFalse(one.toString().contains("rr.test"))
        assertTrue(videoStreams(player(listOf(fmt()))).isEmpty())
    }
}
