package com.musicverse.shared.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShareCodeTest {
    private val code = "a7k2mq9xzp"

    @Test
    fun kodeSahDanAwalanMode() {
        assertTrue(isValidShareCode(code))
        assertEquals(ShareMode.Anonymous, ShareMode.fromCode(code))
        assertEquals(ShareMode.Account, ShareMode.fromCode("u7k2mq9xzp"))
    }

    @Test
    fun kodeTidakSahDitolak() {
        assertFalse(isValidShareCode("a7k2mq9xz")) // terlalu pendek
        assertFalse(isValidShareCode("a7k2mq9xzpp")) // terlalu panjang
        assertFalse(isValidShareCode("b7k2mq9xzp")) // awalan tak dikenal
        assertFalse(isValidShareCode("a7k2mq9xzl")) // huruf l tidak ada di alfabet
        assertFalse(isValidShareCode("a7k2mq9xz0")) // angka 0 tidak ada
        assertFalse(isValidShareCode(""))
    }

    @Test
    fun tautanDibacaDariSemuaBentuk() {
        assertEquals(code, parseShareLink("https://musicverseid.vercel.app/p/$code"))
        assertEquals(code, parseShareLink("  https://musicverseid.vercel.app/p/$code/?utm=x#y "))
        assertEquals(code, parseShareLink("musicverse://p/$code"))
        assertEquals(code, parseShareLink("/p/$code"))
        assertEquals(code, parseShareLink("MUSICVERSE://P/${code.uppercase()}"))
    }

    @Test
    fun tautanBukanBagikanDitolak() {
        assertNull(parseShareLink("https://contoh.com/p/$code"))
        assertNull(parseShareLink("musicverse://library"))
        assertNull(parseShareLink("musicverse://p/"))
        assertNull(parseShareLink("musicverse://p/$code/extra"))
        assertNull(parseShareLink("https://musicverseid.vercel.app/x/$code"))
        assertNull(parseShareLink(code))
    }

    @Test
    fun tautanDibangunDariKode() {
        assertEquals("https://musicverseid.vercel.app/p/$code", shareWebUrl(code))
        assertEquals("musicverse://p/$code", shareAppLink(code))
    }

    @Test
    fun kodeBaruSahDanBerawalanMode() {
        val random = kotlin.random.Random(42)
        repeat(200) {
            val account = newShareCode(ShareMode.Account, random)
            assertTrue(isValidShareCode(account))
            assertEquals(ShareMode.Account, ShareMode.fromCode(account))
            assertEquals(ShareMode.Anonymous, ShareMode.fromCode(newShareCode(ShareMode.Anonymous, random)))
        }
    }
}
