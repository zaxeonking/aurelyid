package com.musicverse.shared.search

import kotlin.test.Test
import kotlin.test.assertEquals

/** Ekspektasi dari salinan harfiah `collectAllSongs` legacy di Node (`21-5-golden.mjs`). */
class AllSongsTest {
    private fun sp(id: String) = "https://open.spotify.com/track/$id"

    @Test
    fun mergesSourcesKeepsFirstAndRenamesClashingIds() {
        val all =
            collectAllSongs(
                listOf(
                    listOf(
                        searchTrack("p1", "Sewindu", "Tulus", url = sp("AAA")),
                        searchTrack("p2", "  ", "X"),
                        searchTrack("p3", "Lain", "Raisa"),
                    ),
                    listOf(
                        searchTrack("c1", "Sewindu (salinan)", "Tulus", url = sp("AAA")),
                        searchTrack("p1", "Beda Lagu Id Sama", "Hindia"),
                        searchTrack("c3", "LAIN", " raisa "),
                    ),
                    listOf(
                        searchTrack("p1", "Beda Lagu Id Sama", "Noah", url = sp("ZZZ")),
                        searchTrack("c4", "Lain", "Raisa"),
                    ),
                ),
            )
        assertEquals(
            listOf("p1|Sewindu", "p3|Lain", "p1~2|Beda Lagu Id Sama", "c3|LAIN", "p1~3|Beda Lagu Id Sama"),
            all.map { "${it.id.value}|${it.title}" },
        )
    }

    @Test
    fun emptySourcesGiveEmptyList() {
        assertEquals(emptyList(), collectAllSongs(emptyList()))
        assertEquals(emptyList(), collectAllSongs(listOf(emptyList(), emptyList())))
    }
}
