package com.musicverse.shared.sync.remote

import kotlin.test.Test
import kotlin.test.assertEquals

class YtmFeedParserTest {
    @Test
    fun carouselPlaylist() {
        val page =
            parseJsonOrNull(
                """{"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"Rak"}]}}},
                "contents":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Indie"}]},
                "navigationEndpoint":{"browseEndpoint":{"browseId":"VLabc"}}}}]}}""",
            )!!
        val section = YtmFeedParser.sections(page).single()
        assertEquals("Rak", section.title)
        assertEquals(YtmItem(YtmItemKind.Playlist, "VLabc", "Indie", "", null), section.items.single())
    }

    @Test
    fun genreButton() {
        val page =
            parseJsonOrNull(
                """{"gridRenderer":{"header":{"gridHeaderRenderer":{"title":{"runs":[{"text":"Genre"}]}}},
                "items":[{"musicNavigationButtonRenderer":{"buttonText":{"runs":[{"text":"Pop"}]},
                "solid":{"leftStripeColor":4294951424},"clickCommand":{"browseEndpoint":{"params":"p1"}}}}]}}""",
            )!!
        assertEquals(YtmCategory("Genre", "Pop", "p1", 4294951424L), YtmFeedParser.categories(page).single())
    }
}
