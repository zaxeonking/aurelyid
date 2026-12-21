package com.musicverse.shared.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdatePollingTest {
    @Test
    fun belumPernahCekSelaluBoleh() {
        assertTrue(UpdatePolling.shouldCheck(1_000, 0, UpdatePolling.MIN_GAP_MS, busy = false))
    }

    @Test
    fun sibukMenolak() {
        assertFalse(UpdatePolling.shouldCheck(10_000_000, 0, UpdatePolling.MIN_GAP_MS, busy = true))
    }

    @Test
    fun jarakMinimumDihormati() {
        val last = 1_000_000L
        assertFalse(UpdatePolling.shouldCheck(last + UpdatePolling.RESUME_GAP_MS - 1, last, UpdatePolling.RESUME_GAP_MS, false))
        assertTrue(UpdatePolling.shouldCheck(last + UpdatePolling.RESUME_GAP_MS, last, UpdatePolling.RESUME_GAP_MS, false))
    }

    @Test
    fun ringkasanMengambilBarisPertamaYangBermakna() {
        assertEquals("Pemutar lebih cepat", releaseHighlight("## \n\n- **Pemutar** lebih cepat\n- lain"))
        assertEquals("Lihat catatan", releaseHighlight("> [Lihat catatan](https://x.y/z)"))
    }

    @Test
    fun ringkasanNullBilaKosongAtauTerlaluPendek() {
        assertNull(releaseHighlight(""))
        assertNull(releaseHighlight("## \n- ab\n   \n"))
    }
}
