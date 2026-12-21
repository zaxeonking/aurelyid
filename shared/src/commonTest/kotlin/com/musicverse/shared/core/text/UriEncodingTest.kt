package com.musicverse.shared.core.text

import kotlin.test.Test
import kotlin.test.assertEquals

/** Ekspektasi dari `encodeURIComponent` JavaScript (Node). */
class UriEncodingTest {
    @Test
    fun matchesEncodeUriComponent() {
        assertEquals("abc%20XYZ", encodeUriComponent("abc XYZ"))
        assertEquals("a%20b%26c%3Dd", encodeUriComponent("a b&c=d"))
        assertEquals("-_.!~*'()", encodeUriComponent("-_.!~*'()"))
        assertEquals("%C3%9Cn%C3%AF", encodeUriComponent("Ünï"))
        assertEquals("a%2Fb%3Fc%23d", encodeUriComponent("a/b?c#d"))
        assertEquals("%E6%97%A5%E6%9C%AC", encodeUriComponent("日本"))
        assertEquals("%25", encodeUriComponent("%"))
        assertEquals("%C3%B1%2B", encodeUriComponent("ñ+"))
    }

    @Test
    fun surrogatePairBecomesFourByteSequence() {
        assertEquals("%F0%9F%98%80", encodeUriComponent("😀"))
    }
}
