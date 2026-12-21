package com.musicverse.shared.data.dto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Ekspektasi dihasilkan dengan menjalankan `asRecord`/`parseNeteaseSongs` asli `lyricsApi.ts` di Node. */
class LyricsDtoTest {
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    private val empty =
        LyricsRecordDto("", "", null, false, null, null, LyricsSource.Lrclib)

    @Test
    fun lrclibRecordReadsFieldsAndKeepsLyricsUntrimmed() {
        val record =
            parseLrclibRecord(
                json(
                    """{"trackName":"A","artistName":"B","duration":200.5,"instrumental":true,""" +
                        """"plainLyrics":" x ","syncedLyrics":"  "}""",
                ),
            )
        assertEquals(LyricsRecordDto("A", "B", 200.5, true, " x ", null, LyricsSource.Lrclib), record)
    }

    @Test
    fun lrclibRecordWrongTypesBecomeDefaults() {
        assertEquals(empty, parseLrclibRecord(json("""{"instrumental":"true","duration":"3"}""")))
        assertEquals(empty, parseLrclibRecord(json("""{"instrumental":1,"trackName":5,"plainLyrics":7}""")))
    }

    @Test
    fun lrclibRecordNonObjectsFollowLegacy() {
        assertNull(parseLrclibRecord(null))
        assertNull(parseLrclibRecord(json("null")))
        assertNull(parseLrclibRecord(json("\"s\"")))
        assertNull(parseLrclibRecord(json("5")))
        // Array lolos `typeof === 'object'` di legacy dan menjadi rekaman kosong.
        assertEquals(empty, parseLrclibRecord(json("[]")))
    }

    @Test
    fun lrclibListReadsOnlyArraysAndSkipsNonObjects() {
        val list = parseLrclibList(json("""[{"trackName":"A"},"x",null,{"trackName":"B"}]"""))
        assertEquals(listOf("A", "B"), list.map { it.trackName })
        assertEquals(emptyList(), parseLrclibList(json("""{"trackName":"A"}""")))
        assertEquals(emptyList(), parseLrclibList(null))
    }

    @Test
    fun neteaseSongsFollowLegacyRules() {
        val body =
            json(
                """{"result":{"songs":[
                {"id":1,"name":"A","artists":[{"name":"X"},{"name":"Y"},{},{"name":""}],"duration":200500},
                {"id":2,"name":"B","ar":[{"name":"Z"}],"dt":180000},
                {"id":"3","name":"C"},{"id":4},
                {"id":5,"name":"E","artists":[],"ar":[{"name":"Q"}]},
                {"id":6,"name":"F","artists":"x","duration":0,"dt":5},
                null,[],{"id":7,"name":""}]}}""",
            )
        assertEquals(
            listOf(
                NeteaseSongDto("1", "A", "X, Y", 200.5),
                NeteaseSongDto("2", "B", "Z", 180.0),
                NeteaseSongDto("5", "E", "", null),
                NeteaseSongDto("6", "F", "", 0.0),
                NeteaseSongDto("7", "", "", null),
            ),
            parseNeteaseSongs(body),
        )
    }

    @Test
    fun neteaseSongsMalformedBodiesAreEmpty() {
        for (text in listOf("""{"result":{"songs":"x"}}""", """{"result":[]}""", "[]", "null", "{}")) {
            assertEquals(emptyList(), parseNeteaseSongs(json(text)), text)
        }
        assertEquals(emptyList(), parseNeteaseSongs(null))
    }

    @Test
    fun neteaseLyricNeedsTimestamps() {
        assertEquals("[00:01.00]hi", parseNeteaseLyric(json("""{"lrc":{"lyric":"[00:01.00]hi"}}""")))
        assertEquals("[123:45]x", parseNeteaseLyric(json("""{"lrc":{"lyric":"[123:45]x"}}""")))
        assertNull(parseNeteaseLyric(json("""{"lrc":{"lyric":"no time here"}}""")))
        assertNull(parseNeteaseLyric(json("""{"lrc":{"lyric":"[1234:00]x"}}""")))
        assertNull(parseNeteaseLyric(json("""{"lrc":{"lyric":5}}""")))
        assertNull(parseNeteaseLyric(json("""{"lrc":"[00:01]x"}""")))
        assertNull(parseNeteaseLyric(json("""{"nolrc":true}""")))
        assertNull(parseNeteaseLyric(json("[]")))
        assertNull(parseNeteaseLyric(null))
    }

    @Test
    fun ovhLyricsAreTrimmedAndBlankIsNull() {
        assertEquals("la la\nla", parseOvhLyrics(json("""{"lyrics":"\n la la\nla ﻿ "}""")))
        assertNull(parseOvhLyrics(json("""{"lyrics":"   "}""")))
        assertNull(parseOvhLyrics(json("""{"lyrics":5}""")))
        assertNull(parseOvhLyrics(json("""{"error":"No lyrics found"}""")))
        assertNull(parseOvhLyrics(null))
    }
}
