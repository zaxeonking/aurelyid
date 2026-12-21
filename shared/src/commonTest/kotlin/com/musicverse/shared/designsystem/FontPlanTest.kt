package com.musicverse.shared.designsystem

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FontPlanTest {
    private val g = "https://fonts.gstatic.com/s/dmsans/v15"

    @Test
    fun cssUrlMatchesLegacyWeights() {
        assertEquals(
            "https://fonts.googleapis.com/css2?family=Bricolage+Grotesque:wght@600;700;800" +
                "&family=DM+Sans:wght@400;500;600&display=swap",
            MvFontPlan.cssUrl(includeHeavyBody = false),
        )
    }

    @Test
    fun heavyBodyAddsEightHundredOnly() {
        assertEquals(listOf(400, 500, 600), MvFontPlan.bodyWeights(false))
        assertEquals(listOf(400, 500, 600, 800), MvFontPlan.bodyWeights(true))
        assertTrue(MvFontPlan.cssUrl(true).contains("DM+Sans:wght@400;500;600;800"))
    }

    @Test
    fun cacheFileName() {
        assertEquals("bricolage-grotesque-800.ttf", MvFontPlan.cacheFileName("Bricolage Grotesque", 800))
        assertEquals("dm-sans-400.ttf", MvFontPlan.cacheFileName("DM Sans", 400))
    }

    @Test
    fun parsesStaticBlocks() {
        val css =
            """
            /* latin */
            @font-face {
              font-family: 'DM Sans';
              font-style: normal;
              font-weight: 400;
              src: url($g/a.ttf) format('truetype');
            }
            @font-face {
              font-family: 'Bricolage Grotesque';
              font-style: normal;
              font-weight: 700;
              src: url($g/b.ttf) format('truetype');
            }
            """.trimIndent()
        val parsed = FontCss.parse(css)
        assertEquals(
            listOf(
                FontFaceSource("DM Sans", 400, false, "$g/a.ttf"),
                FontFaceSource("Bricolage Grotesque", 700, false, "$g/b.ttf"),
            ),
            parsed,
        )
    }

    @Test
    fun weightRangeMarksVariable() {
        val css =
            "@font-face { font-family: 'DM Sans'; font-style: normal; font-weight: 100 1000; " +
                "src: url($g/v.ttf); }"
        assertEquals(listOf(FontFaceSource("DM Sans", 100, true, "$g/v.ttf")), FontCss.parse(css))
    }

    @Test
    fun firstDuplicateWinsAndItalicIsDropped() {
        val css =
            "@font-face { font-family: 'DM Sans'; font-style: normal; font-weight: 500; src: url($g/1.ttf); }" +
                "@font-face { font-family: 'DM Sans'; font-style: normal; font-weight: 500; src: url($g/2.ttf); }" +
                "@font-face { font-family: 'DM Sans'; font-style: italic; font-weight: 600; src: url($g/3.ttf); }"
        assertEquals(listOf(FontFaceSource("DM Sans", 500, false, "$g/1.ttf")), FontCss.parse(css))
    }

    @Test
    fun untrustedOrIncompleteBlocksAreDropped() {
        val css =
            "@font-face { font-family: 'DM Sans'; font-weight: 400; src: url(https://evil.example/a.ttf); }" +
                "@font-face { font-family: 'DM Sans'; font-weight: 500; src: url(http://fonts.gstatic.com/a.ttf); }" +
                "@font-face { font-family: 'DM Sans'; src: url($g/x.ttf); }" +
                "@font-face { font-weight: 600; src: url($g/y.ttf); }"
        assertEquals(emptyList(), FontCss.parse(css))
    }

    @Test
    fun trustedUrlRules() {
        assertTrue(FontCss.isTrustedFontUrl("https://fonts.gstatic.com/s/a.ttf"))
        assertFalse(FontCss.isTrustedFontUrl("https://fonts.gstatic.com/"))
        assertFalse(FontCss.isTrustedFontUrl("https://fonts.gstatic.com.evil.example/a.ttf"))
        assertFalse(FontCss.isTrustedFontUrl("https://user@fonts.gstatic.com/a.ttf"))
        assertFalse(FontCss.isTrustedFontUrl("https://fonts.gstatic.com/a b.ttf"))
        assertFalse(FontCss.isTrustedFontUrl("https://fonts.gstatic.com:8443/a.ttf"))
    }

    @Test
    fun sfntMagic() {
        assertTrue(FontCss.looksLikeSfnt(byteArrayOf(0, 1, 0, 0, 9)))
        assertTrue(FontCss.looksLikeSfnt("true".encodeToByteArray()))
        assertTrue(FontCss.looksLikeSfnt("OTTO".encodeToByteArray()))
        assertFalse(FontCss.looksLikeSfnt("wOF2".encodeToByteArray()))
        assertFalse(FontCss.looksLikeSfnt("<htm".encodeToByteArray()))
        assertFalse(FontCss.looksLikeSfnt(byteArrayOf(0, 1)))
    }
}
