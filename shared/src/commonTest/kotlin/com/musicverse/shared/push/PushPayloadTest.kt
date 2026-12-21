package com.musicverse.shared.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PushPayloadTest {
    @Test
    fun jenisTakDikenalDitolak() {
        assertNull(PushPayloadParser.parse(mapOf("type" to "hack", "title" to "x")))
        assertNull(PushPayloadParser.parse(mapOf("title" to "x")))
    }

    @Test
    fun judulKosongDitolak() {
        assertNull(PushPayloadParser.parse(mapOf("type" to "announcement", "title" to "   ")))
    }

    @Test
    fun teksDibatasi() {
        val p = PushPayloadParser.parse(mapOf("type" to "announcement", "title" to "a".repeat(500), "body" to "b".repeat(500)))
        assertNotNull(p)
        assertEquals(PushPayloadParser.MAX_TITLE, p.title.length)
        assertEquals(PushPayloadParser.MAX_BODY, p.body.length)
    }

    @Test
    fun rutePeramban_ditolak_ruteDalamDiterima() {
        val web = PushPayloadParser.parse(mapOf("type" to "announcement", "title" to "t", "route" to "https://evil.example/x"))
        assertNull(web?.route)
        val ok = PushPayloadParser.parse(mapOf("type" to "announcement", "title" to "t", "route" to "musicverse://library"))
        assertEquals("musicverse://library", ok?.route)
        val unknown = PushPayloadParser.parse(mapOf("type" to "announcement", "title" to "t", "route" to "musicverse://nope/zzz"))
        assertNull(unknown?.route)
    }

    @Test
    fun uidDibawaSerta() {
        val p = PushPayloadParser.parse(mapOf("type" to "together_invite", "title" to "t", "uid" to "abc"))
        assertEquals("abc", p?.uid)
        assertEquals(PushType.TogetherInvite, p?.type)
    }

    @Test
    fun pesanChatRoomDikenal_ruteTautanRoomDiterima() {
        val p = PushPayloadParser.parse(
            mapOf("type" to "together_chat", "title" to "Budi · Santai", "body" to "halo", "route" to "https://musicverseid.vercel.app/t/ABCDEF", "uid" to "u1"),
        )
        assertEquals(PushType.TogetherChat, p?.type)
        assertEquals("halo", p?.body)
        assertEquals("u1", p?.uid)
        assertNotNull(p?.route)
    }
}
