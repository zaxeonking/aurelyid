package com.musicverse.shared.data.dto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

private fun runs(vararg texts: String) = texts.joinToString(",") { """{"text":"$it"}""" }

private fun search(vararg texts: String) = """{"searchSuggestionRenderer":{"suggestion":{"runs":[${runs(*texts)}]}}}"""

private fun history(vararg texts: String) =
    """{"historySuggestionRenderer":{"suggestion":{"runs":[${runs(*texts)}]}}}"""

class SearchSuggestionsDtoTest {
    private fun ytm(
        vararg items: String,
        limit: Int = 8,
    ): List<String> {
        val body =
            json(
                """{"contents":[{"searchSuggestionsSectionRenderer":{"contents":[${items.joinToString(",")}]}},""" +
                    """{"searchSuggestionsSectionRenderer":{"contents":[${search("second")}]}}]}""",
            )
        return parseYtmSuggestions(body, limit)
    }

    @Test
    fun ytmJoinsRunsIncludesHistoryAndSkipsBlankAndExactDuplicates() {
        val list =
            ytm(
                search("hello ", "world"),
                history("hist"),
                search("hello world"),
                search("Hello World"),
                search("  "),
                """{"other":1}""",
                search(),
            )
        assertEquals(listOf("hello world", "hist", "Hello World"), list)
    }

    @Test
    fun ytmReadsOnlyFirstSectionAndHonoursLimit() {
        assertEquals(listOf("a", "b"), ytm(search("a"), search("b"), search("c"), limit = 2))
        assertTrue("second" !in ytm(search("a")))
    }

    @Test
    fun ytmHistoryUsedOnlyWhenSearchRendererIsNull() {
        val item =
            """{"searchSuggestionRenderer":null,""" +
                """"historySuggestionRenderer":{"suggestion":{"runs":[{"text":"fromhist"}]}}}"""
        assertEquals(listOf("fromhist"), ytm(item))
    }

    @Test
    fun ytmToleratesWrongShapes() {
        assertTrue(parseYtmSuggestions(json("""{"contents":[]}""")).isEmpty())
        assertTrue(parseYtmSuggestions(json("""{"contents":[{}]}""")).isEmpty())
        assertTrue(parseYtmSuggestions(json("""{"contents":"x"}""")).isEmpty())
        assertTrue(parseYtmSuggestions(null).isEmpty())
    }

    @Test
    fun itunesJoinsTitleAndArtistWithoutCaseInsensitiveDuplicates() {
        val body =
            json(
                """{"results":[{"trackName":" Song ","artistName":"Art "},{"trackName":"song","artistName":"ART"},""" +
                    """{"trackName":"","artistName":"x"},{"trackName":"Only"},{"trackName":5},"str",""" +
                    """{"trackName":"Z","artistName":""}]}""",
            )
        assertEquals(listOf("Song Art", "Only", "Z"), parseItunesSuggestions(body))
        val three = json("""{"results":[{"trackName":"a"},{"trackName":"b"},{"trackName":"c"}]}""")
        assertEquals(listOf("a", "b"), parseItunesSuggestions(three, 2))
        assertTrue(parseItunesSuggestions(json("""{"results":"x"}""")).isEmpty())
    }

    @Test
    fun musicBrainzJoinsCreditsAndDropsLowScores() {
        val body =
            json(
                """{"recordings":[""" +
                    """{"title":"T1","score":100,"artist-credit":""" +
                    """[{"name":"A","joinphrase":" feat. "},{"name":"B","joinphrase":"&"}]},""" +
                    """{"title":"T2","score":59,"artist-credit":[{"name":"X"}]},""" +
                    """{"title":"T3","artist-credit":[{"artist":{"name":"Nested"}}]},""" +
                    """{"title":"T1","score":90,"artist-credit":""" +
                    """[{"name":"A","joinphrase":" feat. "},{"name":"B"}]},""" +
                    """{"title":"NoCredit"},{"title":" ","score":99},""" +
                    """{"title":"S","score":"10","artist-credit":[{"name":"Z","joinphrase":", "}]}]}""",
            )
        assertEquals(listOf("T1 A feat. B", "T3 Nested", "NoCredit", "S Z"), parseMusicBrainzSuggestions(body))
        assertTrue(parseMusicBrainzSuggestions(json("{}")).isEmpty())
    }

    @Test
    fun escapeLuceneBackslashesEverySpecialCharacter() {
        assertEquals("Hello\\: \\(Live\\)", escapeLucene("Hello: (Live)"))
        assertEquals("a\\+b\\-c\\&d\\|e\\!f", escapeLucene("a+b-c&d|e!f"))
        assertEquals("\\{\\}\\[\\]\\^\\\"\\~\\*\\?\\\\\\/", escapeLucene("{}[]^\"~*?\\/"))
        assertEquals("plain", escapeLucene("plain"))
    }

    @Test
    fun mergeKeepsOrderDropsQueryAndDuplicatesAndStopsAtLimit() {
        val merged = mergeSuggestions(listOf(listOf("a", "B ", " c"), listOf("b", "D", "", "  ", "a")), "Query", 8)
        assertEquals(listOf("a", "B", "c", "D"), merged)
        assertEquals(listOf("x", "Y"), mergeSuggestions(listOf(listOf("query", "x"), listOf("Y", "z")), " QUERY ", 2))
        assertTrue(mergeSuggestions(emptyList(), "q", 3).isEmpty())
    }
}
