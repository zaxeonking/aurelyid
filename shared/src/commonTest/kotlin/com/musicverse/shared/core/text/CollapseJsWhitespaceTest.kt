package com.musicverse.shared.core.text

import kotlin.test.Test
import kotlin.test.assertEquals

class CollapseJsWhitespaceTest {
    @Test
    fun collapsesRunsIntoOneSpaceWithoutTrimming() {
        assertEquals(" a b ", "  a \t\n b\u00A0".collapseJsWhitespace())
        assertEquals("a b", "a\uFEFFb".collapseJsWhitespace())
        assertEquals("a b c", "a\u2003\u3000b c".collapseJsWhitespace())
    }

    @Test
    fun leavesOtherCharactersAlone() {
        assertEquals("", "".collapseJsWhitespace())
        assertEquals("a\u180Eb\u0085c\u200Bd", "a\u180Eb\u0085c\u200Bd".collapseJsWhitespace())
        assertEquals("x", "x".collapseJsWhitespace())
    }
}
