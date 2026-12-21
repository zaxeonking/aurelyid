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

/** Kata kunci, anggaran waktu, pembulatan durasi, dan peringkat kandidat vs kode LEGACY (`18-1-golden.mjs`). */
class Selection182GoldenTest {
    private val root: JsonObject by lazy { Json.parseToJsonElement(Match181GoldenData.json).jsonObject }

    private fun JsonElement.str(): String? = if (this is JsonNull) null else jsonPrimitive.content

    private fun JsonElement.dbl(): Double? = if (this is JsonNull) null else jsonPrimitive.double

    private fun JsonObject.arr(key: String): JsonArray = getValue(key).jsonArray

    private fun wantedOf(o: JsonObject) =
        WantedTrack(
            o.getValue("title").str()!!,
            o.getValue("artists").str()!!,
            parseDurationSeconds(o.getValue("duration").str()),
            o["url"]?.str(),
        )

    @Test
    fun searchQueriesMatchLegacy() {
        for (e in root.arr("queries")) {
            val c = e.jsonObject
            val w = WantedTrack(c.getValue("t").str()!!, c.getValue("a").str()!!, null)
            assertEquals(c.arr("r").map { it.jsonPrimitive.content }, buildSearchQueries(w), "queries $w")
        }
    }

    @Test
    fun checkBudgetMatchesLegacy() {
        for (e in root.arr("checkBudget")) {
            val c = e.jsonObject
            val expected = c.getValue("e").dbl()
            assertEquals(c.getValue("r").jsonPrimitive.content.toLong(), checkBudgetMs(expected), "budget $expected")
        }
    }

    @Test
    fun clockRoundTripMatchesLegacy() {
        for (e in root.arr("clockSec")) {
            val c = e.jsonObject
            val v = c.getValue("v").dbl()
            val expected = c.getValue("r").let { if (it is JsonNull) null else it.jsonPrimitive.content.toInt() }
            assertEquals(expected, clockSecondsOf(v), "clock $v")
        }
    }

    @Test
    fun rankingMatchesLegacy() {
        var accepted = 0
        for ((i, e) in root.arr("rank").withIndex()) {
            val c = e.jsonObject
            val wanted = wantedOf(c.getValue("wanted").jsonObject)
            val found =
                c.arr("found").map {
                    val o = it.jsonObject
                    SourceHit(
                        o.getValue("id").str()!!,
                        o.getValue("title").str()!!,
                        o.getValue("artist").str()!!,
                        o.getValue("album").str()!!,
                        o.getValue("durationSec").dbl(),
                        o.getValue("cover").str()!!,
                    )
                }
            val seen = c.arr("seenIds").map { it.jsonPrimitive.content }.toMutableSet()
            val aliases =
                c.arr("aliases").map {
                    TrackAlias(it.jsonObject.getValue("title").str()!!, it.jsonObject.getValue("artist").str()!!)
                }
            val strict = c.getValue("strict").jsonPrimitive.boolean
            val got = rankHits(wanted, found, seen, aliases, strict)
            val expected = c.arr("r").map { it.jsonObject }
            assertEquals(expected.size, got.size, "rank count #$i $wanted")
            accepted += got.size
            for ((x, g) in expected.zip(got)) {
                assertEquals(x.getValue("id").str(), g.hit.id, "rank id #$i")
                assertEquals(x.getValue("score").dbl(), g.score, "rank score #$i")
                assertEquals(x.getValue("tolerant").jsonPrimitive.boolean, g.tolerant, "rank tolerant #$i")
                assertEquals(x.getValue("rank").dbl(), g.rank, "rank rank #$i")
            }
        }
        assertEquals(424, accepted)
    }
}
