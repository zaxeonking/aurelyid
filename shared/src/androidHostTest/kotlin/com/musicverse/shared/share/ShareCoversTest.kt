package com.musicverse.shared.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShareCoversTest {
    private val a = "https://i.scdn.co/image/a"
    private val b = "https://i.scdn.co/image/b"
    private val c = "https://i.scdn.co/image/c"
    private val d = "https://i.scdn.co/image/d"

    @Test
    fun albumWithOneSharedCoverFillsAllThreeSlots() {
        assertEquals(listOf(a, a, a), fanCovers(List(24) { a }))
    }

    @Test
    fun twoUniqueCoversAreRepeatedInOrder() {
        assertEquals(listOf(a, b, a), fanCovers(listOf(a, a, b, b)))
    }

    @Test
    fun threeOrMoreUniqueCoversKeepFirstThreeDistinct() {
        assertEquals(listOf(a, b, c), fanCovers(listOf(a, b, a, c, d)))
    }

    @Test
    fun blankNullAndNonHttpsAreSkipped() {
        assertEquals(listOf(b, b, b), fanCovers(listOf(null, "", "  ", "http://x/y.jpg", "file:///c.png", b)))
    }

    @Test
    fun noUsableCoverGivesEmptyList() {
        assertTrue(fanCovers(listOf(null, "", "content://x")).isEmpty())
        assertTrue(fanCovers(emptyList()).isEmpty())
    }
}
