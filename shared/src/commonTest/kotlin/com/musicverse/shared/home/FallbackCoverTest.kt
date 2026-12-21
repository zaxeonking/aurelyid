package com.musicverse.shared.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Ekspektasi dari menjalankan `fallbackCover.ts` HARFIAH di Node 22 (21.4b). */
class FallbackCoverTest {
    private fun check(
        seed: String,
        from: Long,
        to: Long,
        shape: MoodShape?,
    ) {
        assertEquals(FallbackCover(0xFF000000L or from, 0xFF000000L or to, shape), fallbackCover(seed), seed)
    }

    @Test
    fun matchesLegacyForSmallAndMediumHashes() {
        check("", 0x762F43, 0x24121A, MoodShape.Rings)
        check("a", 0xff9a3c, 0x8a2f12, MoodShape.Rings)
        check("Playlist", 0x4f7cff, 0x10204f, MoodShape.Sun)
        check("Tulus", 0xff9a3c, 0x8a2f12, MoodShape.Bars)
        check("Bright morning", 0x4f7cff, 0x10204f, MoodShape.Bars)
        check("New releases", 0xe8c547, 0x5c4a08, MoodShape.Bars)
        check("Taylor Swift1989", 0xf15bb5, 0x4f0c37, MoodShape.Dots)
        check("x3", 0xff4d6d, 0x4a0f22, MoodShape.Dots)
    }

    @Test
    fun unicodeUsesUtf16Units() {
        check("Ünïcode ♪ 漢字", 0xff9a3c, 0x8a2f12, MoodShape.Rings)
    }

    @Test
    fun hashAtOrAboveTwoToThe31CanLoseTheShapeLikeLegacy() {
        // h = 2201088264, 2161645039, 3225073469: `(h >> 3) % 4` negatif -> SHAPES[...] undefined.
        check("abcdefghijklmnop", 0x762F43, 0x24121A, null)
        check("Hindia", 0xf15bb5, 0x4f0c37, null)
        check("Dewa 19", 0x9b5de5, 0x2a0f4f, null)
        // h = 2713988160: sisa tepat 0 (bukan negatif) -> hiasan tetap ada.
        check("zzzzzzzzzz", 0x762F43, 0x24121A, MoodShape.Rings)
    }

    @Test
    fun sameSeedIsStable() {
        assertEquals(fallbackCover("Bernadya"), fallbackCover("Bernadya"))
        assertNull(fallbackCover("Dewa 19").shape)
    }
}
