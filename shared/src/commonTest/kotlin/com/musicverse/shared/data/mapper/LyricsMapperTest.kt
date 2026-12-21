package com.musicverse.shared.data.mapper

import com.musicverse.shared.data.dto.LyricsPlusLineDto
import com.musicverse.shared.data.dto.LyricsPlusSyllableDto
import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.plausibleFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun row(
    timeMs: Double,
    durationMs: Double? = null,
    text: String = "",
    singer: String? = null,
    isBackground: Boolean = false,
    syllabus: List<LyricsPlusSyllableDto> = emptyList(),
) = LyricsPlusLineDto(
    timeMs = timeMs,
    durationMs = durationMs,
    text = text,
    singer = singer,
    isBackground = isBackground,
    syllabus = syllabus,
    translation = "",
    transliteration = "",
    transliterationSyllabus = emptyList(),
)

/** Perilaku DTO -> `LyricLine` yang dikunci tanpa JSON. Paritas luas dengan legacy ada di `Lyrics173GoldenTest`. */
class LyricsMapperTest {
    @Test
    fun noRowsGiveNull() {
        assertNull(mapLyricsPlus(emptyList()))
    }

    @Test
    fun singerIsLowercasedUnlikeTtml() {
        // T11: LyricsPlus menurunkan huruf `singer`; TTML menyimpan agent mentah (lihat TtmlParserTest).
        val lines = mapLyricsPlus(listOf(row(1000.0, text = "x", singer = "V2")))!!
        assertEquals("v2", lines.single().agent)
    }

    @Test
    fun millisecondsBecomeSecondsWithFractionsKept() {
        val syllable = LyricsPlusSyllableDto(timeMs = 1234.5, durationMs = 50.125, text = "f", isBackground = false)
        val source = row(1234.5, durationMs = 100.25, text = "f", syllabus = listOf(syllable))
        val line = mapLyricsPlus(listOf(source))!!.single()
        assertEquals(1.2345, line.time, 1e-9)
        assertEquals(1.33475, line.end!!, 1e-9)
        assertEquals(1.284625, line.words.single().end, 1e-9)
    }

    @Test
    fun backgroundSyllablesBecomeTheirOwnLineWithTheSameSinger() {
        val syllables =
            listOf(
                LyricsPlusSyllableDto(1000.0, 1000.0, "Halo ", false),
                LyricsPlusSyllableDto(2000.0, 1000.0, "(ooh)", true),
            )
        val lines = mapLyricsPlus(listOf(row(1000.0, 2000.0, "x", singer = "v2", syllabus = syllables)))!!
        assertEquals(listOf("Halo", "ooh"), lines.map { it.text })
        assertEquals(listOf(false, true), lines.map { it.background })
        assertEquals(listOf("v2", "v2"), lines.map { it.agent })
    }

    @Test
    fun secondsMistakenForMillisecondsGoUndetected() {
        // KARAKTERISASI risiko T8 (bukan perilaku yang diinginkan): bila server memakai detik, semua waktu ~1000x
        // lebih kecil, tetapi `plausibleFor` tetap lolos. Pemeriksaan satuan = keputusan terbuka D17-8.
        val inSeconds = listOf(row(10.0, text = "a"), row(20.0, text = "b"), row(30.0, text = "c"))
        val lines: List<LyricLine> = mapLyricsPlus(inSeconds)!!
        assertEquals(0.01, lines[0].time, 1e-9)
        assertTrue(plausibleFor(lines, 200.0))
    }
}
