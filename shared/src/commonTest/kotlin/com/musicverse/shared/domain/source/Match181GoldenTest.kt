@file:Suppress("ktlint:standard:max-line-length")

package com.musicverse.shared.domain.source

import com.musicverse.shared.domain.track.parseDurationSeconds
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Mencocokkan Kotlin dengan nilai acuan yang dijalankan di kode LEGACY (`18-1-golden.mjs`): skor kecocokan lagu,
 * artis terverifikasi, beda aksara, ejaan, penanda versi, ketidakcocokan metadata, urutan stream menurut kualitas.
 * Data di [Match181GoldenData] (dihasilkan, jangan disunting tangan).
 */
class Match181GoldenTest {
    private val root: JsonObject by lazy { Json.parseToJsonElement(Match181GoldenData.json).jsonObject }

    private fun JsonElement.str(): String? = if (this is JsonNull) null else jsonPrimitive.content

    private fun JsonElement.dbl(): Double? = if (this is JsonNull) null else jsonPrimitive.double

    private fun JsonObject.arr(key: String): JsonArray = getValue(key).jsonArray

    private fun wantedOf(o: JsonObject): WantedTrack =
        WantedTrack(
            title = o.getValue("title").str()!!,
            artists = o.getValue("artists").str()!!,
            durationSeconds = parseDurationSeconds(o.getValue("duration").str()),
            url = o["url"]?.str(),
        )

    private fun infoOf(o: JsonObject): MatchCandidate =
        MatchCandidate(
            title = o.getValue("title").str()!!,
            artist = o.getValue("artist").str()!!,
            durationSeconds = parseDurationSeconds(o.getValue("duration").str()),
            spotifyUrl = o.getValue("spotifyUrl").str()!!,
        )

    private fun aliasesOf(a: JsonArray): List<TrackAlias> =
        a.map { TrackAlias(it.jsonObject.getValue("title").str()!!, it.jsonObject.getValue("artist").str()!!) }

    @Test
    fun scoresMatchLegacy() {
        val cases = root.arr("score")
        assertEquals(4200, cases.size)
        for ((i, e) in cases.withIndex()) {
            val c = e.jsonObject
            val wanted = wantedOf(c.getValue("wanted").jsonObject)
            val info = infoOf(c.getValue("info").jsonObject)
            val actual = c.getValue("actual").dbl()
            val viaLink = c.getValue("viaLink").jsonPrimitive.boolean
            val ignoreTitle = c.getValue("ignoreTitle").jsonPrimitive.boolean
            val aliases = aliasesOf(c.arr("aliases"))
            val tag = "case $i $wanted $info actual=$actual"
            assertEquals(c.getValue("score").dbl(), scoreCandidate(wanted, info, viaLink, actual, ignoreTitle), "score $tag")
            assertEquals(
                c.getValue("scoreAlias").dbl(),
                scoreWithAliases(wanted, info, viaLink, actual, aliases),
                "scoreAlias $tag",
            )
            assertEquals(c.getValue("verified").jsonPrimitive.boolean, artistVerified(wanted, info, aliases), "verified $tag")
            assertEquals(c.getValue("both").jsonPrimitive.boolean, bothScriptGap(wanted, info), "both $tag")
            assertEquals(c.getValue("mismatch").str(), metadataMismatch(wanted, info), "mismatch $tag")
        }
    }

    @Test
    fun scriptGapMatchesLegacy() {
        for (e in root.arr("scriptGap")) {
            val c = e.jsonObject
            val a = c.getValue("a").str()!!
            val b = c.getValue("b").str()!!
            assertEquals(c.getValue("r").jsonPrimitive.boolean, scriptGap(a, b), "scriptGap '$a' '$b'")
        }
    }

    @Test
    fun sameSpellingMatchesLegacy() {
        for (e in root.arr("sameSpelling")) {
            val c = e.jsonObject
            val a = c.getValue("a").str()!!
            val b = c.getValue("b").str()!!
            assertEquals(c.getValue("r").jsonPrimitive.boolean, sameSpelling(a, b), "sameSpelling '$a' '$b'")
        }
    }

    @Test
    fun expandReduplicationMatchesLegacy() {
        for (e in root.arr("expand")) {
            val c = e.jsonObject
            val v = c.getValue("v").str()!!
            assertEquals(c.getValue("r").str(), expandReduplication(v), "expand '$v'")
        }
    }

    @Test
    fun versionMarkersMatchLegacy() {
        for (e in root.arr("markers")) {
            val c = e.jsonObject
            val t = c.getValue("t").str()!!
            val a = c.getValue("a").str()!!
            val expected = c.arr("r").map { it.jsonPrimitive.content }
            assertEquals(expected, versionMarkers(t, a).toList(), "markers '$t' '$a'")
        }
    }

    @Test
    fun gapDurationFitMatchesLegacy() {
        for (e in root.arr("gap")) {
            val c = e.jsonObject
            val a = c.getValue("a").dbl()!!
            val x = c.getValue("e").dbl()!!
            assertEquals(c.getValue("r").dbl(), gapDurationFit(a, x), "gap $a $x")
        }
    }

    @Test
    fun unwantedInstrumentalMatchesLegacy() {
        for (e in root.arr("unwanted")) {
            val c = e.jsonObject
            val w = wantedOf(c.getValue("w").jsonObject)
            val g = c.getValue("g").str()!!
            assertEquals(c.getValue("r").jsonPrimitive.boolean, isUnwantedInstrumental(w, g), "unwanted $w '$g'")
        }
    }

    @Test
    fun streamOrderMatchesLegacy() {
        for (e in root.arr("quality")) {
            val c = e.jsonObject
            val streams =
                c.arr("set").map {
                    val o = it.jsonObject
                    StreamSource(
                        url = o.getValue("url").str()!!,
                        bitrate = o.getValue("bitrate").jsonPrimitive.content.toInt(),
                        mime = o.getValue("mime").str()!!,
                        userAgent = null,
                        expiresAtMs = null,
                        loudnessDb = null,
                    )
                }
            val q =
                when (c.getValue("q").str()) {
                    "high" -> DownloadQuality.High
                    "normal" -> DownloadQuality.Normal
                    else -> DownloadQuality.Low
                }
            val expected = c.arr("r").map { it.jsonPrimitive.content }
            assertEquals(expected, orderStreamsForQuality(streams, q).map { it.url }, "quality $q")
        }
    }
}
