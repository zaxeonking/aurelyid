package com.musicverse.shared.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b

class CoverAccentTest {
    @Test
    fun kosongAtauTakLayakMenghasilkanNull() {
        assertNull(CoverAccent.accentHex(IntArray(0)))
        assertNull(CoverAccent.accentHex(IntArray(16) { argb(0, 255, 0, 0) })) // transparan
        assertNull(CoverAccent.accentHex(IntArray(16) { argb(255, 0, 0, 0) })) // hitam
        assertNull(CoverAccent.accentHex(IntArray(16) { argb(255, 255, 255, 255) })) // putih
    }

    @Test
    fun warnaJenuhMenang_atasAbuAbuYangLebihBanyak() {
        val px = IntArray(40) { argb(255, 120, 120, 120) } + IntArray(10) { argb(255, 220, 30, 30) }
        val hex = assertNotNull(CoverAccent.accentHex(px))
        val rgb = hexToRgb(hex)
        assertTrue(rgb.r > rgb.g + 40 && rgb.r > rgb.b + 40, "harus condong merah: $hex")
    }

    @Test
    fun vividMenjagaJenuhDanTerangSedangUntukSampulBerwarna() {
        val vivid = rgbToHsl(CoverAccent.vivid(Rgb(60.0, 50.0, 70.0)))
        assertTrue(vivid.s >= 0.55 - 1e-9)
        assertTrue(vivid.l in 0.5 - 1e-9..0.62 + 1e-9)
    }

    @Test
    fun sampulMonokromTetapAbuAbuTidakBerubahMenjadiPink() {
        val neutral = rgbToHsl(CoverAccent.vivid(Rgb(112.0, 112.0, 112.0)))
        assertTrue(neutral.s < 0.01, "sampul abu-abu harus tetap netral: $neutral")
        assertTrue(neutral.l in 0.34 - 1e-9..0.52 + 1e-9)
    }

    @Test
    fun formatHexSah() {
        val hex = assertNotNull(CoverAccent.accentHex(IntArray(8) { argb(255, 30, 60, 200) }))
        assertEquals(7, hex.length)
        assertEquals('#', hex[0])
    }
}
