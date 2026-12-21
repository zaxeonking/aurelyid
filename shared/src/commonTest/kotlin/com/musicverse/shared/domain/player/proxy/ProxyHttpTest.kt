package com.musicverse.shared.domain.player.proxy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProxyHttpTest {
    @Test
    fun parseRangeLikeLegacy() {
        assertEquals(ProxyRange(0, null), ProxyHttp.parseRange("bytes=0-"))
        assertEquals(ProxyRange(100, 199), ProxyHttp.parseRange("bytes=100-199"))
        assertEquals(ProxyRange(0, 99), ProxyHttp.parseRange("bytes=0-99,200-299"))
        assertNull(ProxyHttp.parseRange("bytes=-500")) // sufiks = tanpa Range [K]
        assertNull(ProxyHttp.parseRange(null))
        assertNull(ProxyHttp.parseRange(""))
        assertNull(ProxyHttp.parseRange("bytes=99999999999999999999-"))
    }

    @Test
    fun requestLine() {
        assertEquals(ProxyRequestLine("GET", "abc"), ProxyHttp.parseRequestLine("GET /s/abc HTTP/1.1"))
        assertEquals(ProxyRequestLine("HEAD", "abc"), ProxyHttp.parseRequestLine("HEAD /s/abc HTTP/1.1"))
        assertNull(ProxyHttp.parseRequestLine("GET /x/abc HTTP/1.1"))
        assertNull(ProxyHttp.parseRequestLine("GET"))
    }

    @Test
    fun firstChunkEnd() {
        assertEquals(1_048_575L, ProxyHttp.firstChunkEnd(0, null))
        assertEquals(99L, ProxyHttp.firstChunkEnd(0, 99))
        assertEquals(1_048_575L, ProxyHttp.firstChunkEnd(0, 5_000_000))
        assertEquals(3_048_575L, ProxyHttp.firstChunkEnd(2_000_000, null))
        assertEquals(Long.MAX_VALUE, ProxyHttp.firstChunkEnd(Long.MAX_VALUE - 5, null))
    }

    @Test
    fun totalLength() {
        assertEquals(1234L, ProxyHttp.totalLength(206, "bytes 0-9/1234", 10))
        assertEquals(-1L, ProxyHttp.totalLength(206, "bytes 0-9/*", 10))
        assertEquals(-1L, ProxyHttp.totalLength(206, null, 10))
        assertEquals(500L, ProxyHttp.totalLength(200, null, 500))
        assertEquals(-1L, ProxyHttp.totalLength(200, null, -1))
    }

    @Test
    fun planShapes() {
        assertEquals(ProxyPlan.Ranged(false, 0, 999, 1000, "t"), ProxyHttp.plan(1000, null, "t"))
        assertEquals(ProxyPlan.Ranged(true, 0, 999, 1000, "t"), ProxyHttp.plan(1000, ProxyRange(0, null), "t"))
        assertEquals(ProxyPlan.Ranged(true, 100, 999, 1000, "t"), ProxyHttp.plan(1000, ProxyRange(100, 5000), "t"))
        assertEquals(ProxyPlan.NotSatisfiable(1000), ProxyHttp.plan(1000, ProxyRange(1000, null), "t"))
        assertEquals(ProxyPlan.Passthrough("t"), ProxyHttp.plan(-1, null, "t"))
        assertEquals(ProxyPlan.Passthrough("t"), ProxyHttp.plan(0, null, "t"))
        assertEquals(500L, (ProxyHttp.plan(1000, ProxyRange(500, null), "t") as ProxyPlan.Ranged).length)
    }

    @Test
    fun headsOnTheWire() {
        val partial = ProxyHttp.headFor(ProxyHttp.plan(1000, ProxyRange(100, null), "audio/webm"))
        assertEquals(
            "HTTP/1.1 206 Partial Content\r\nContent-Type: audio/webm\r\nAccept-Ranges: bytes\r\n" +
                "Content-Range: bytes 100-999/1000\r\nContent-Length: 900\r\nConnection: close\r\n\r\n",
            partial.toWire(),
        )
        assertEquals(
            "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */1000\r\nContent-Length: 0\r\n" +
                "Connection: close\r\n\r\n",
            ProxyHttp.headFor(ProxyPlan.NotSatisfiable(1000)).toWire(),
        )
        assertEquals(
            "HTTP/1.1 403 Upstream Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
            ProxyHttp.upstreamError(403).toWire(),
        )
    }

    @Test
    fun urls() {
        assertEquals("http://127.0.0.1:5000/s/tok", ProxyHttp.localUrl(5000, "tok"))
        assertTrue(ProxyHttp.isProxyable("https://a.b/c"))
        assertTrue(ProxyHttp.isProxyable("HTTP://a.b/c"))
        assertFalse(ProxyHttp.isProxyable("file:///x.mp3"))
        assertFalse(ProxyHttp.isProxyable("content://media/1"))
    }
}
