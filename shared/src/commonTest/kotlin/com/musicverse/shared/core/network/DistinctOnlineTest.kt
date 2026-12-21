package com.musicverse.shared.core.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DistinctOnlineTest {
    @Test
    fun emitsOnlyOnChange() {
        val seen = mutableListOf<Boolean>()
        val edges = DistinctOnline(initial = true) { seen += it }
        edges.report(true)
        assertTrue(seen.isEmpty())
        edges.report(false)
        edges.report(false)
        edges.report(true)
        edges.report(true)
        assertEquals(listOf(false, true), seen)
    }

    @Test
    fun initialOfflineEmitsOnlineFirst() {
        val seen = mutableListOf<Boolean>()
        val edges = DistinctOnline(initial = false) { seen += it }
        edges.report(false)
        edges.report(true)
        assertEquals(listOf(true), seen)
    }
}
