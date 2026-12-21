package com.musicverse.shared.domain.player.proxy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ProxySourceRegistryTest {
    private var now = 0L
    private var counter = 0

    private fun registry(max: Int = 3) =
        ProxySourceRegistry({ now }, { "t${++counter}" }, maxSources = max, staleAfterMs = 1_000)

    @Test
    fun registerAndFind() {
        val r = registry()
        val t = r.register("https://x/a", "UA")
        assertEquals("https://x/a", r.find(t)?.url)
        assertEquals("UA", r.find(t)?.userAgent)
        assertNull(r.find("nope"))
        assertEquals("", r.find(r.register("https://x/b", null))?.userAgent)
    }

    @Test
    fun sameUrlAndAgentReusesToken() {
        val r = registry()
        val a = r.register("https://x/a", "UA")
        assertEquals(a, r.register("https://x/a", "UA"))
        assertEquals(1, r.size)
        assertEquals(2, listOf(a, r.register("https://x/a", "OTHER")).distinct().size)
    }

    @Test
    fun fullRegistryDropsStaleEntriesFirst() {
        val r = registry(max = 3)
        val old1 = r.register("u1", null)
        val old2 = r.register("u2", null)
        now = 5_000
        val fresh = r.register("u3", null)
        val newest = r.register("u4", null) // penuh: u1, u2 basi dibuang
        assertNull(r.find(old1))
        assertNull(r.find(old2))
        assertNotNull(r.find(fresh))
        assertNotNull(r.find(newest))
    }

    @Test
    fun fullRegistryOfFreshEntriesIsCleared() {
        val r = registry(max = 2)
        val a = r.register("u1", null)
        val b = r.register("u2", null)
        val c = r.register("u3", null)
        assertNull(r.find(a))
        assertNull(r.find(b))
        assertNotNull(r.find(c))
        assertEquals(1, r.size)
    }

    @Test
    fun toStringHidesUrl() {
        val r = registry()
        val shown = r.find(r.register("https://secret/x", "UA")).toString()
        assertEquals(false, shown.contains("secret"))
    }
}
