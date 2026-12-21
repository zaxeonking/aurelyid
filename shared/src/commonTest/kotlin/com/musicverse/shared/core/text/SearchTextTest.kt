package com.musicverse.shared.core.text

import kotlin.test.Test
import kotlin.test.assertEquals

/** Ekspektasi dari `normalizeSearchText` legacy yang dijalankan di Node (`08` §5). */
class SearchTextTest {
    @Test
    fun stripsAccentsLowercasesAndCollapsesSpaces() {
        assertEquals("cafe", normalizeSearchText("Café"))
        assertEquals("ee uni code", normalizeSearchText("  Ée  Ünï \tcode "))
        assertEquals("angstrom", normalizeSearchText("Ångström"))
    }

    @Test
    fun decomposedInputGivesSameKeyAsComposed() {
        assertEquals("e", normalizeSearchText("é"))
        assertEquals(normalizeSearchText("É"), normalizeSearchText("É"))
    }

    @Test
    fun dottedCapitalIBecomesPlainI() {
        assertEquals("istanbul", normalizeSearchText("İstanbul"))
    }

    @Test
    fun finalSigmaAndTitleCaseLetters() {
        assertEquals("οδος", normalizeSearchText("ΟΔΟΣ"))
        assertEquals("ǆ", normalizeSearchText("Ǆ"))
    }

    @Test
    fun compatibilityCharactersAreNotFolded() {
        assertEquals("ﬁ", normalizeSearchText("ﬁ"))
        assertEquals("ａｂｃ", normalizeSearchText("ＡＢＣ"))
    }

    @Test
    fun jsWhitespaceIncludingBomIsTrimmedButZeroWidthSpaceIsKept() {
        assertEquals("x", normalizeSearchText("﻿x﻿"))
        assertEquals("a​b", normalizeSearchText("a​b"))
    }

    @Test
    fun blankInputGivesEmpty() {
        assertEquals("", normalizeSearchText(""))
        assertEquals("", normalizeSearchText("   "))
    }
}
