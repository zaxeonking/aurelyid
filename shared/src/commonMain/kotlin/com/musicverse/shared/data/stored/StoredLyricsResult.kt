package com.musicverse.shared.data.stored

import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.isJsonTrue
import com.musicverse.shared.data.dto.numberOrNull
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.domain.lyrics.LyricAttribution
import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.LyricOrigin
import com.musicverse.shared.domain.lyrics.LyricVersion
import com.musicverse.shared.domain.lyrics.LyricWord
import com.musicverse.shared.domain.lyrics.LyricsResult
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Kodek hasil lirik untuk cache persisten dan berkas lirik offline (`native/lyricsCache.ts`, `offlineLyrics.ts`).
 * Bentuk JSON SAMA dengan `JSON.stringify(LyricsResult)` legacy, jadi berkas hasil impor bisa dibaca dan sebaliknya.
 * Hanya `synced`, `plain`, `instrumental` yang disimpan ("tidak ditemukan" tidak, supaya bisa dicari lagi).
 * Pembaca tidak memercayai isi: baris rusak menggagalkan seluruh daftar, field opsional yang bentuknya salah dibuang.
 */
private val ORIGIN_IDS =
    mapOf(
        LyricOrigin.Lrclib to "lrclib",
        LyricOrigin.Netease to "netease",
        LyricOrigin.Ovh to "ovh",
        LyricOrigin.YtMusic to "ytmusic",
        LyricOrigin.LyricsPlus to "lyricsplus",
        LyricOrigin.BetterLyrics to "betterlyrics",
        LyricOrigin.SimpMusic to "simpmusic",
        LyricOrigin.Kugou to "kugou",
        LyricOrigin.Unison to "unison",
        LyricOrigin.QqMusic to "qqmusic",
        LyricOrigin.LrcRed to "lrcred",
        LyricOrigin.YtSubtitle to "ytsubtitle",
        LyricOrigin.YtAutoCaption to "ytauto",
        LyricOrigin.Embedded to "embedded",
    )

private fun originOf(id: String?): LyricOrigin? = ORIGIN_IDS.entries.firstOrNull { it.value == id }?.key

private fun wordJson(w: LyricWord): JsonElement =
    buildJsonObject {
        put("time", w.time)
        put("end", w.end)
        put("text", w.text)
    }

private fun lineJson(l: LyricLine): JsonElement =
    buildJsonObject {
        put("time", l.time)
        put("text", l.text)
        l.end?.let { put("end", it) }
        if (l.words.isNotEmpty()) put("words", JsonArray(l.words.map(::wordJson)))
        l.agent?.let { put("agent", it) }
        if (l.background) put("background", true)
        l.translation?.let { put("translation", it) }
        l.transliteration?.let { put("transliteration", it) }
        if (l.transliterationWords.isNotEmpty()) {
            put("transliterationWords", JsonArray(l.transliterationWords.map(::wordJson)))
        }
    }

private fun attributionJson(a: LyricAttribution): JsonElement =
    buildJsonObject {
        a.songUrl?.let { put("songUrl", it) }
        a.submitterName?.let { put("submitterName", it) }
        a.submitterUrl?.let { put("submitterUrl", it) }
    }

/** Hanya tautan https yang diterima: isi berkas simpanan tidak dipercaya. */
private fun cleanAttribution(value: JsonElement?): LyricAttribution? {
    val v = value.asObjectOrNull() ?: return null
    return LyricAttribution(
        songUrl = v["songUrl"].stringOrNull()?.takeIf { it.startsWith("https://") },
        submitterName = v["submitterName"].stringOrNull()?.takeIf { it.isNotBlank() },
        submitterUrl = v["submitterUrl"].stringOrNull()?.takeIf { it.startsWith("https://") },
    )
}

/** JSON hasil lirik, atau `null` bila tidak boleh disimpan ([LyricsResult.None]). */
fun encodeLyricsResult(result: LyricsResult): String? =
    when (result) {
        LyricsResult.None -> null
        LyricsResult.Instrumental -> buildJsonObject { put("kind", "instrumental") }.toString()
        is LyricsResult.Plain ->
            buildJsonObject {
                put("kind", "plain")
                put("lines", JsonArray(result.lines.map { JsonPrimitive(it) }))
                put("duration", result.duration?.let { JsonPrimitive(it) } ?: JsonNull)
                result.source?.let { put("source", ORIGIN_IDS.getValue(it)) }
            }.toString()
        is LyricsResult.Synced ->
            buildJsonObject {
                put("kind", "synced")
                put("lines", JsonArray(result.lines.map(::lineJson)))
                put("duration", result.duration?.let { JsonPrimitive(it) } ?: JsonNull)
                put(
                    "alternatives",
                    JsonArray(
                        result.alternatives.map { v ->
                            buildJsonObject {
                                put("lines", JsonArray(v.lines.map(::lineJson)))
                                put("duration", v.duration?.let { JsonPrimitive(it) } ?: JsonNull)
                            }
                        },
                    ),
                )
                result.source?.let { put("source", ORIGIN_IDS.getValue(it)) }
                if (result.wordSynced) put("wordSynced", true)
                result.attribution?.let { put("attribution", attributionJson(it)) }
            }.toString()
    }

private fun finite(element: JsonElement?): Double? = element.numberOrNull()?.takeIf { it.isFinite() }

private fun cleanWord(value: JsonElement): LyricWord? {
    val w = value.asObjectOrNull() ?: return null
    val time = finite(w["time"]) ?: return null
    val end = finite(w["end"]) ?: return null
    val text = w["text"].stringOrNull() ?: return null
    return LyricWord(time, end, text)
}

private fun cleanWords(value: JsonElement?): List<LyricWord> {
    val array = value as? JsonArray ?: return emptyList()
    if (array.isEmpty()) return emptyList()
    val words = array.map { cleanWord(it) }
    return if (words.all { it != null }) words.filterNotNull() else emptyList()
}

private fun cleanLine(value: JsonElement): LyricLine? {
    val v = value.asObjectOrNull() ?: return null
    val time = finite(v["time"]) ?: return null
    val text = v["text"].stringOrNull() ?: return null
    return LyricLine(
        time = time,
        text = text,
        end = finite(v["end"]),
        agent = v["agent"].stringOrNull(),
        background = v["background"].isJsonTrue(),
        translation = v["translation"].stringOrNull()?.takeIf { it.isNotEmpty() },
        transliteration = v["transliteration"].stringOrNull()?.takeIf { it.isNotEmpty() },
        transliterationWords = cleanWords(v["transliterationWords"]),
        words = cleanWords(v["words"]),
    )
}

private fun cleanLines(value: JsonElement?): List<LyricLine>? {
    val array = value as? JsonArray ?: return null
    if (array.isEmpty()) return null
    val lines = array.map { cleanLine(it) }
    return if (lines.all { it != null }) lines.filterNotNull() else null
}

/** `parseResult`: memastikan isi masih bentuk hasil lirik yang valid; `null` bila rusak atau jenis tak dikenal. */
fun parseStoredLyricsResult(value: JsonElement?): LyricsResult? {
    val v = value as? JsonObject ?: return null
    val kind = v["kind"].stringOrNull()
    if (kind == "instrumental") return LyricsResult.Instrumental
    val duration = finite(v["duration"])
    if (kind == "plain") {
        val array = v["lines"] as? JsonArray ?: return null
        if (array.isEmpty()) return null
        val lines = array.map { it.stringOrNull() }
        if (lines.any { it == null }) return null
        return LyricsResult.Plain(lines.filterNotNull(), duration, originOf(v["source"].stringOrNull()))
    }
    if (kind == "synced") {
        val lines = cleanLines(v["lines"]) ?: return null
        val alternatives =
            ((v["alternatives"] as? JsonArray) ?: JsonArray(emptyList())).mapNotNull { a ->
                val alt = a.asObjectOrNull() ?: return@mapNotNull null
                val altLines = cleanLines(alt["lines"]) ?: return@mapNotNull null
                LyricVersion(altLines, finite(alt["duration"]))
            }
        val wordSynced = (v["wordSynced"] as? JsonPrimitive)?.takeIf { !it.isString }?.content == "true"
        return LyricsResult.Synced(lines, duration, alternatives, originOf(v["source"].stringOrNull()), wordSynced, cleanAttribution(v["attribution"]))
    }
    return null
}
