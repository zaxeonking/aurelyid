package com.musicverse.shared.domain.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** `estimateActive` dari `useLyricTiming.ts` legacy (salinan tangan di `17-1-golden.mjs`; 100+ titik cocok di cermin Python). */
class LyricTimingTest {
    private val texts = listOf("Halo dunia kita semua", "", "FULi FULi yo", "こんにちは世界のみなさん", "Penutup yang agak panjang di sini")

    @Test
    fun estimateFollowsProgressWithLengthWeightsAndSkipsBlankLines() {
        val at = { t: Double -> estimateActive(texts, t, 200.0) }
        assertEquals(0, at(52.0))
        assertEquals(2, at(54.0))
        assertEquals(2, at(74.0))
        assertEquals(3, at(76.0))
        assertEquals(3, at(120.0))
        assertEquals(4, at(122.0))
        // Di luar rentang dijepit ke baris pertama / terakhir.
        assertEquals(0, at(-5.0))
        assertEquals(4, at(250.0))
    }

    @Test
    fun estimateNeedsAValidDurationAndSomeText() {
        assertEquals(-1, estimateActive(texts, 10.0, 0.0))
        assertEquals(-1, estimateActive(texts, 10.0, null))
        assertEquals(-1, estimateActive(texts, 10.0, Double.POSITIVE_INFINITY))
        assertEquals(-1, estimateActive(texts, 10.0, Double.NaN))
        assertEquals(-1, estimateActive(listOf(" "), 10.0, 100.0))
    }

    @Test
    fun lineWeightCountsScriptsSpacesAndAstralSymbols() {
        assertEquals(6.0, lineWeight(""))
        assertEquals(6.0, lineWeight("abc"))
        assertEquals(9.0, lineWeight("こんにちは"))
        assertEquals(6.0, lineWeight("a b"))
        // 7 emoji (pasangan surrogate) = 7 huruf biasa, bukan 14.
        assertEquals(7.0, lineWeight("😀😀😀😀😀😀😀"))
        assertEquals(18.9, lineWeight("Halo dunia kita semua"), 1e-9)
    }

    @Test
    fun modeIsExactWithinTwoSecondsScaledWithinRatioBandElseEstimated() {
        assertEquals(LyricTiming(TimingMode.Exact, 1.0), timingFor(null, 200.0))
        assertEquals(LyricTiming(TimingMode.Exact, 1.0), timingFor(200.0, null))
        assertEquals(LyricTiming(TimingMode.Exact, 1.0), timingFor(0.0, 200.0))
        assertEquals(TimingMode.Exact, timingFor(201.9, 200.0).mode)
        assertEquals(TimingMode.Exact, timingFor(272.2, 269.0).mode) // selisih kecil: tidak diskalakan
        assertEquals(TimingMode.Scaled, timingFor(210.0, 200.0).mode)
        assertEquals(1.05, timingFor(210.0, 200.0).ratio, 1e-12)
        assertEquals(TimingMode.Scaled, timingFor(160.0, 200.0).mode)
        assertEquals(TimingMode.Scaled, timingFor(250.0, 200.0).mode)
        assertEquals(TimingMode.Estimated, timingFor(159.0, 200.0).mode)
        assertEquals(TimingMode.Estimated, timingFor(251.0, 200.0).mode)
        assertEquals(TimingMode.Estimated, timingFor(200.0, 0.0).mode)
    }

    @Test
    fun scaledModeDividesPositionByRatioOnlyThen() {
        val scaled = timingFor(210.0, 200.0)
        assertEquals(100.0, lyricTime(105.0, scaled), 1e-9)
        assertEquals(105.0, lyricTime(105.0, timingFor(200.0, 200.0)))
        assertEquals(105.0, lyricTime(105.0, timingFor(100.0, 200.0)))
    }

    @Test
    fun pickVersionChoosesClosestDurationOnlyWhenClearlyBetter() {
        val primary = LyricVersion(emptyList(), 240.0)
        val near = LyricVersion(emptyList(), 201.0)
        val far = LyricVersion(emptyList(), 260.0)
        assertSame(near, pickVersion(primary, listOf(far, near), 200.0))
        // Alternatif hanya 1 dtk lebih dekat: tetap versi utama.
        val p2 = LyricVersion(emptyList(), 203.0)
        assertSame(p2, pickVersion(p2, listOf(LyricVersion(emptyList(), 202.0)), 200.0))
        // Belum ada durasi audio / tanpa alternatif: belum memilih.
        assertNull(pickVersion(primary, listOf(near), null))
        assertNull(pickVersion(primary, listOf(near), 0.0))
        assertNull(pickVersion(primary, emptyList(), 200.0))
    }

    @Test
    fun activeLineUsesLyricTimeOffsetAndLead() {
        val lines = parseLrc("[00:10.00]a\n[00:20.00]b\n[00:30.00]c")
        val exact = timingFor(null, null)
        // LEAD 0,45: baris b mulai ~19,55 detik posisi audio (dites dengan jarak aman dari batas, hindari galat desimal).
        assertEquals(0, activeLineIndex(lines, exact, 19.5, 0.0, null))
        assertEquals(1, activeLineIndex(lines, exact, 19.6, 0.0, null))
        // Offset positif memajukan lirik; negatif menundanya.
        assertEquals(1, activeLineIndex(lines, exact, 18.6, 1.0, null))
        assertEquals(0, activeLineIndex(lines, exact, 19.6, -1.0, null))
        assertEquals(-1, activeLineIndex(lines, exact, 9.5, 0.0, null))
    }

    @Test
    fun activeLineScaledAndEstimated() {
        val lines = parseLrc("[00:10.00]a\n[00:20.00]b\n[00:30.00]c")
        val scaled = timingFor(210.0, 200.0)
        // 21 dtk audio = 20 dtk lirik; +0,45 lead.
        assertEquals(1, activeLineIndex(lines, scaled, 21.0, 0.0, 210.0))
        val estimated = timingFor(100.0, 200.0)
        assertEquals(estimateActive(lines.map { it.text }, 50.0, 100.0), activeLineIndex(lines, estimated, 50.0, 5.0, 100.0))
    }

    @Test
    fun seekAndTrackChangeLeaveNoResidue() {
        val a = parseLrc("[00:10.00]a\n[00:20.00]b")
        val b = parseLrc("[00:05.00]x")
        val t = timingFor(null, null)
        // Fungsi murni: urutan seek maju-mundur memberi jawaban yang sama untuk posisi yang sama.
        val first = activeLineIndex(a, t, 25.0, 0.0, null)
        activeLineIndex(a, t, 3.0, 0.0, null)
        assertEquals(first, activeLineIndex(a, t, 25.0, 0.0, null))
        // Ganti lagu: lirik lama tidak terbawa.
        assertEquals(0, activeLineIndex(b, t, 25.0, 0.0, null))
    }

    @Test
    fun offsetRulesRoundClampAndKey() {
        assertEquals(0.3, LyricOffset.clamp(0.25), 1e-12)
        assertEquals(-0.2, LyricOffset.clamp(-0.25), 1e-12)
        assertEquals(30.0, LyricOffset.clamp(45.0))
        assertEquals(-30.0, LyricOffset.clamp(-31.0))
        assertEquals(0.0, LyricOffset.clamp(Double.NaN))
        assertEquals("musicverse:lyricsOffset:judul|artis", LyricOffset.storageKey("Judul|Artis"))
        assertNull(LyricOffset.storageKey(null))
        assertNull(LyricOffset.storageKey(""))
    }

    @Test
    fun staleAudioDurationIsDroppedSoActiveLineDoesNotJumpToTheEnd() {
        // Posisi 5 dtk pada "durasi" 1 dtk = progres 500%: dulu baris terakhir, sekarang tanpa tebakan.
        assertNull(sanitizeAudioDuration(1.0, 5.0))
        assertEquals(-1, estimateActive(listOf("a", "b", "c", "d"), 5.0, 1.0))
        assertEquals(200.0, sanitizeAudioDuration(200.0, 199.0))
        assertNull(sanitizeAudioDuration(Double.NaN, 0.0))
    }

    @Test
    fun lyricSpanCrammedIntoFirstSecondsDoesNotFitAudio() {
        val crammed = (0 until 40).map { LyricLine(time = it * 0.6, text = "baris $it") }
        val real = (0 until 40).map { LyricLine(time = 10.0 + it * 5.0, text = "baris $it") }
        assertEquals(false, lyricSpanFitsAudio(crammed, 234.0))
        assertEquals(true, lyricSpanFitsAudio(real, 234.0))
        assertEquals(true, lyricSpanFitsAudio(crammed, null))
    }
}
