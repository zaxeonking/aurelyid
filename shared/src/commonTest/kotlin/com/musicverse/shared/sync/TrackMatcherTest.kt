package com.musicverse.shared.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackMatcherTest {
    @Test
    fun isrcSamaSkor100() {
        assertEquals(100, TrackMatcher.score(t("A", isrc = "USX1"), t("Beda", "Lain", isrc = "usx1")))
    }

    @Test
    fun judulDilipatDariFeatKurungDanSufiksStrip() {
        val a = TrackMatcher.ids(t("Hello (feat. X) - Remastered 2011", "Adele & Dua"))
        val b = TrackMatcher.ids(t("Hello", "Adele"))
        assertTrue(a.intersect(b).isNotEmpty())
    }

    @Test
    fun spotifyBerIsrcCocokDenganYoutubeTanpaIsrcLewatKunciTeks() {
        val sp = TrackMatcher.ids(t("Song", "Band", isrc = "US123"))
        val yt = TrackMatcher.ids(t("Song", "Band", isrc = null))
        assertTrue(sp.intersect(yt).isNotEmpty())
    }

    @Test
    fun bestMenolakSkorRendah() {
        val wanted = t("Lagu Satu", "Artis A", dur = 200)
        val candidates = listOf(r("x", t("Lagu Lain", "Artis B", dur = 120)))
        assertNull(TrackMatcher.best(wanted, candidates))
    }

    @Test
    fun bestMemilihJudulArtisDurasiSama() {
        val wanted = t("Lagu Satu", "Artis A", dur = 200)
        val candidates =
            listOf(
                r("salah", t("Lagu Satu", "Artis B", dur = 200)),
                r("benar", t("Lagu Satu", "Artis A", dur = 201)),
            )
        assertEquals("benar", assertNotNull(TrackMatcher.best(wanted, candidates)).providerId)
    }
}
