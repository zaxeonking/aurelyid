package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.data.dto.parseLyricsPlusLines
import com.musicverse.shared.data.mapper.mapLyricsPlus
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// DIHASILKAN oleh docs/migration/17-3-gen-kotlin-tests.py dari keluaran kode LEGACY (17-3-golden.mjs). Jangan diedit
// tangan: ubah masukan di 17-3-golden.mjs lalu hasilkan ulang. Kotlin TIDAK dikompilasi di sesi penulisan.

private fun fmt(x: Double): String {
    val n = floor(x * 1000 + 0.5).toLong()
    val sign = if (n < 0) "-" else ""
    val whole = abs(n) / 1000
    val frac = (abs(n) % 1000).toString().padStart(3, '0').trimEnd('0')
    return sign + whole + (if (frac.isEmpty()) "" else ".$frac")
}

private fun esc(s: String): String {
    val out = StringBuilder()
    for (c in s) {
        when {
            c == '\\' -> out.append("\\\\")
            c.code in 0x20..0x7E -> out.append(c)
            else -> out.append("\\u").append(c.code.toString(16).uppercase().padStart(4, '0'))
        }
    }
    return out.toString()
}

private fun renderWords(words: List<LyricWord>): String =
    words.joinToString(" ") { "${fmt(it.time)}~${fmt(it.end)}:'${esc(it.text)}'" }

private fun render(line: LyricLine): String {
    val end = line.end?.let { fmt(it) } ?: "-"
    val sb = StringBuilder("${fmt(line.time)}~$end ${line.agent ?: "-"}${if (line.background) "*" else ""}")
    sb.append(" '${esc(line.text)}'")
    if (line.words.isNotEmpty()) sb.append(" [${renderWords(line.words)}]")
    line.translation?.let { sb.append(" tr='${esc(it)}'") }
    line.transliteration?.let { sb.append(" tl='${esc(it)}'") }
    if (line.transliterationWords.isNotEmpty()) sb.append(" tw[${renderWords(line.transliterationWords)}]")
    return sb.toString()
}

private class ClockCase(
    val value: String,
    val expected: Double?,
)

private class TtmlCase(
    val name: String,
    val xml: String,
    val expected: List<String>,
)

private class PlusCase(
    val name: String,
    val body: String,
    val expected: List<String>?,
)

private class PlausibleCase(
    val lines: List<LyricLine>,
    val durationSeconds: Double?,
    val expected: Boolean,
)

private val CLOCK_CASES =
    listOf(
        ClockCase("1:02.345", 62.345),
        ClockCase("00:01:02.345", 62.345),
        ClockCase("62.345s", 62.345),
        ClockCase("62345ms", 62.345),
        ClockCase("62.5", 62.5),
        ClockCase("0:10.000", 10.0),
        ClockCase("10", 10.0),
        ClockCase("0", 0.0),
        ClockCase("1:2:3", 3723.0),
        ClockCase("01:02:03.5", 3723.5),
        ClockCase("00:00:01,500", 1.5),
        ClockCase("1:02,5", 62.5),
        ClockCase(" 1:02.3 ", 62.3),
        ClockCase("\u00A01:02\u3000", 62.0),
        ClockCase("1:02\u0085", null),
        ClockCase("62.345S", 62.345),
        ClockCase("62345MS", 62.345),
        ClockCase("5ms", 0.005),
        ClockCase("5.5ms", 0.0055),
        ClockCase("abc", null),
        ClockCase("", null),
        ClockCase("1:02.", null),
        ClockCase(":02", null),
        ClockCase("1::2", null),
        ClockCase("-1", null),
        ClockCase("+1", null),
        ClockCase("1e3", null),
        ClockCase("1.2.3", null),
        ClockCase("12:34:56:78", null),
        ClockCase("1:60", 120.0),
        ClockCase("99:99:99.999", 362439.999),
        ClockCase(".5", null),
        ClockCase("5.", null),
        ClockCase("1,5", null),
        ClockCase("1,5s", null),
        ClockCase("00:00:00", 0.0),
        ClockCase("0.0s", 0.0),
        ClockCase("\uFF13", null),
        ClockCase("1:\uFF10\uFF12", null),
    )

// Dua kasus bertanda DEVIASI: harapan dari cermin Python (D17-11), legacy melempar RangeError.
private val TTML_CASES =
    listOf(
        TtmlCase(
            "legacyTest",
            "<?xml version=\"1.0\"?><tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3" +
                ".org/ns/ttml#metadata\">\n<head><metadata><ttm:agent type=\"person\" xml:id=\"v1\"/></me" +
                "tadata></head><body><div>\n<p begin=\"0:10.000\" end=\"0:12.000\" ttm:agent=\"v1\"><span" +
                " begin=\"0:10.000\" end=\"0:10.500\">Hel</span><span begin=\"0:10.500\" end=\"0:11.000\"" +
                ">lo</span> <span begin=\"0:11.200\" end=\"0:12.000\">world &amp; co</span>\n<span ttm:ro" +
                "le=\"x-bg\"><span begin=\"0:11.500\" end=\"0:12.000\">(ooh)</span></span></p>\n<p begin=" +
                "\"0:13.000\" end=\"0:15.000\" ttm:agent=\"v2\">Baris tanpa span</p>\n</div></body></tt>",
            listOf(
                "10~12 v1 'Hello world & co' [10~10.5:'Hel' 10.5~11:'lo ' 11.2~12:'world & co']",
                "11.5~12 v1* 'ooh' [11.5~12:'(ooh)']",
                "13~15 v2 'Baris tanpa span'",
            ),
        ),
        TtmlCase(
            "empty",
            "",
            emptyList(),
        ),
        TtmlCase(
            "headOnly",
            "<tt><head><metadata/></head><body/></tt>",
            emptyList(),
        ),
        TtmlCase(
            "perLine",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"5.0s\" end=\"8.0s\">Baris satu</p><p begin=\"9.0s\" end=\"12.0s\"" +
                ">Baris<br/>dua</p></div></body></tt>",
            listOf(
                "5~8 - 'Baris satu'",
                "9~12 - 'Baris dua'",
            ),
        ),
        TtmlCase(
            "perLineBrSpaces",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\">a<br/>b<br />c</p></div></body></tt>",
            listOf(
                "1~- - 'a b c'",
            ),
        ),
        TtmlCase(
            "selfClosingP",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" end=\"2.0s\"/><p begin=\"3.0s\" end=\"4.0s\">x</p></div></" +
                "body></tt>",
            listOf(
                "3~4 - 'x'",
            ),
        ),
        TtmlCase(
            "unclosedP",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\">a<p begin=\"2.0s\">b<p begin=\"3.0s\">c</div></body></tt>",
            listOf(
                "1~2 - 'a'",
                "2~3 - 'b'",
                "3~- - 'c'",
            ),
        ),
        TtmlCase(
            "noBegin",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p>tanpa waktu</p><p begin=\"4.0s\">ada waktu</p></div></body></tt>",
            listOf(
                "4~- - 'ada waktu'",
            ),
        ),
        TtmlCase(
            "noBeginTimedSpans",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p><span begin=\"2.0s\" end=\"2.5s\">Ha</span><span begin=\"2.5s\" end=\"3.0" +
                "s\">lo</span></p></div></body></tt>",
            listOf(
                "2~3 - 'Halo' [2~2.5:'Ha' 2.5~3:'lo']",
            ),
        ),
        TtmlCase(
            "entities",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\">a &amp; b &lt; c &gt; d &quot;e&quot; &apos;f&apos; &#65;&" +
                "#x42;&#x1F600; &unknown; &AMP; &#xZZ; &#;</p></div></body></tt>",
            listOf(
                "1~- - 'a & b < c > d \"e\" 'f' AB\\uD83D\\uDE00 &unknown; & &#xZZ; &#;'",
            ),
        ),
        TtmlCase(
            "entityInAttr",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" ttm:agent=\"a&amp;b\">x</p></div></body></tt>",
            listOf(
                "1~- a&b 'x'",
            ),
        ),
        TtmlCase(
            "entityHugeDecimal (DEVIASI D17-11)",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\">a &#1114112; b</p></div></body></tt>",
            listOf(
                "1~- - 'a &#1114112; b'",
            ),
        ),
        TtmlCase(
            "entityHugeHex (DEVIASI D17-11)",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\">a &#x110000; b</p></div></body></tt>",
            listOf(
                "1~- - 'a &#x110000; b'",
            ),
        ),
        TtmlCase(
            "entityZero",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\">a&#0;b</p></div></body></tt>",
            listOf(
                "1~- - 'a\\u0000b'",
            ),
        ),
        TtmlCase(
            "entitySurrogate",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\">a&#xD800;b</p></div></body></tt>",
            listOf(
                "1~- - 'a\\uD800b'",
            ),
        ),
        TtmlCase(
            "entityNbsp",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\"><span begin=\"1.0s\" end=\"2.0s\">a</span>&#160;<span begi" +
                "n=\"2.0s\" end=\"3.0s\">b</span></p></div></body></tt>",
            listOf(
                "1~3 - 'a b' [1~2:'a ' 2~3:'b']",
            ),
        ),
        TtmlCase(
            "comments",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><!-- c1 --><p begin=\"1.0s\">a<!-- <p begin=\"9.0s\">x</p> -->b</p><!--unter" +
                "minated</div></body></tt>",
            listOf(
                "1~- - 'ab'",
            ),
        ),
        TtmlCase(
            "spansNoEnd",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" end=\"4.0s\"><span begin=\"1.0s\">a</span> <span begin=\"2" +
                ".0s\">b</span> <span begin=\"3.0s\">c</span></p></div></body></tt>",
            listOf(
                "1~4 - 'a b c' [1~2:'a ' 2~3:'b ' 3~3.5:'c']",
            ),
        ),
        TtmlCase(
            "spanEndBeforeBegin",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\"><span begin=\"2.0s\" end=\"1.0s\">a</span></p></div></body" +
                "></tt>",
            listOf(
                "2~2.5 - 'a' [2~2.5:'a']",
            ),
        ),
        TtmlCase(
            "spanNoBeginText",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" end=\"3.0s\"><span>sin waktu</span> <span begin=\"2.0s\" e" +
                "nd=\"3.0s\">ber</span></p></div></body></tt>",
            listOf(
                "2~3 - 'ber' [2~3:'ber']",
            ),
        ),
        TtmlCase(
            "nestedTimed",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" end=\"5.0s\"><span begin=\"1.0s\" end=\"5.0s\"><span begin" +
                "=\"2.0s\" end=\"3.0s\">dalam</span> luar</span></p></div></body></tt>",
            listOf(
                "2~5 - 'dalam luar' [2~3:'dalam' 1~5:' luar']",
            ),
        ),
        TtmlCase(
            "selfClosingSpan",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\"><span begin=\"1.0s\" end=\"2.0s\"/>x<span begin=\"2.0s\" e" +
                "nd=\"3.0s\">y</span></p></div></body></tt>",
            listOf(
                "2~3 - 'y' [2~3:'y']",
            ),
        ),
        TtmlCase(
            "emptySpan",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\"><span begin=\"1.0s\" end=\"2.0s\"></span><span begin=\"2.0" +
                "s\" end=\"3.0s\">  </span><span begin=\"3.0s\" end=\"4.0s\">z</span></p></div></body></t" +
                "t>",
            listOf(
                "3~4 - 'z' [3~4:'z']",
            ),
        ),
        TtmlCase(
            "bgNested",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" end=\"4.0s\" ttm:agent=\"v1\"><span begin=\"1.0s\" end=\"2" +
                ".0s\">Main </span><span ttm:role=\"x-bg\"><span begin=\"2.0s\" end=\"3.0s\">(back </span" +
                "><span begin=\"3.0s\" end=\"4.0s\">up)</span></span></p></div></body></tt>",
            listOf(
                "1~4 v1 'Main' [1~2:'Main']",
                "2~4 v1* 'back up' [2~3:'(back ' 3~4:'up)']",
            ),
        ),
        TtmlCase(
            "bgOnly",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" end=\"3.0s\" ttm:agent=\"v2\"><span ttm:role=\"x-bg\"><spa" +
                "n begin=\"1.0s\" end=\"2.0s\">(solo</span><span begin=\"2.0s\" end=\"3.0s\">bg</span></s" +
                "pan></p></div></body></tt>",
            listOf(
                "1~3 v2* 'solobg' [1~2:'(solo' 2~3:'bg']",
            ),
        ),
        TtmlCase(
            "bgDirectTimed",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" end=\"3.0s\"><span begin=\"1.0s\" end=\"2.0s\">A</span> <s" +
                "pan ttm:role=\"x-bg\" begin=\"2.0s\" end=\"3.0s\">(b)</span></p></div></body></tt>",
            listOf(
                "1~3 - 'A' [1~2:'A']",
                "2~3 -* 'b' [2~3:'(b)']",
            ),
        ),
        TtmlCase(
            "bgParens",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\"><span begin=\"1.0s\" end=\"2.0s\">A</span><span ttm:role=" +
                "\"x-bg\"><span begin=\"2.0s\" end=\"3.0s\">(</span></span></p><p begin=\"4.0s\"><span be" +
                "gin=\"4.0s\" end=\"5.0s\">B</span><span ttm:role=\"x-bg\"><span begin=\"5.0s\" end=\"6.0" +
                "s\">oh)</span></span></p><p begin=\"7.0s\"><span begin=\"7.0s\" end=\"8.0s\">C</span><sp" +
                "an ttm:role=\"x-bg\"><span begin=\"8.0s\" end=\"9.0s\">()</span></span></p></div></body>" +
                "</tt>",
            listOf(
                "1~2 - 'A' [1~2:'A']",
                "2~3 -* '' [2~3:'(']",
                "4~5 - 'B' [4~5:'B']",
                "5~6 -* 'oh' [5~6:'oh)']",
                "7~8 - 'C' [7~8:'C']",
                "8~9 -* '' [8~9:'()']",
            ),
        ),
        TtmlCase(
            "bgTextNoSpan",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\">halo<span ttm:role=\"x-bg\"> latar </span> dunia</p></div>" +
                "</body></tt>",
            listOf(
                "1~- - 'halo dunia'",
            ),
        ),
        TtmlCase(
            "bgRoleCase",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\"><span begin=\"1.0s\" end=\"2.0s\">A</span><span ttm:role=" +
                "\"X-BG\"><span begin=\"2.0s\" end=\"3.0s\">b</span></span></p></div></body></tt>",
            listOf(
                "1~2 - 'A' [1~2:'A']",
                "2~3 -* 'b' [2~3:'b']",
            ),
        ),
        TtmlCase(
            "agentVariants",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" ttm:agent=\"v1\">a</p><p begin=\"2.0s\" agent=\"V2\">b</p>" +
                "<p begin=\"3.0s\" ttm:agent=\"\">c</p><p begin=\"4.0s\" tt:agent='v3'>d</p><p begin=\"5." +
                "0s\" xagent=\"v4\">e</p></div></body></tt>",
            listOf(
                "1~2 v1 'a'",
                "2~3 V2 'b'",
                "3~4 - 'c'",
                "4~5 v3 'd'",
                "5~- - 'e'",
            ),
        ),
        TtmlCase(
            "upperCase",
            "<TT><BODY><DIV><P BEGIN=\"1.0s\" END=\"2.0s\" TTM:AGENT=\"V1\"><SPAN BEGIN=\"1.0s\" END=" +
                "\"2.0s\">Up</SPAN></P></DIV></BODY></TT>",
            listOf(
                "1~2 V1 'Up' [1~2:'Up']",
            ),
        ),
        TtmlCase(
            "namespaced",
            "<tt:tt><tt:body><tt:div><tt:p tt:begin=\"1.0s\" tt:end=\"2.0s\"><tt:span tt:begin=\"1.0s" +
                "\" tt:end=\"2.0s\">ns</tt:span></tt:p></tt:div></tt:body></tt:tt>",
            listOf(
                "1~2 - 'ns' [1~2:'ns']",
            ),
        ),
        TtmlCase(
            "singleQuotes",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin='1.0s' end='2.0s'><span begin='1.0s' end='2.0s'>sq</span></p></div>" +
                "</body></tt>",
            listOf(
                "1~2 - 'sq' [1~2:'sq']",
            ),
        ),
        TtmlCase(
            "spacesAroundEquals",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin = \"1.0s\" end =\"2.0s\"><span begin= \"1.0s\" end=\"2.0s\">eq</spa" +
                "n></p></div></body></tt>",
            listOf(
                "1~2 - 'eq' [1~2:'eq']",
            ),
        ),
        TtmlCase(
            "durOnly",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" dur=\"2.0s\">dur</p></div></body></tt>",
            listOf(
                "1~- - 'dur'",
            ),
        ),
        TtmlCase(
            "clockFormats",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"00:00:01.500\" end=\"00:00:02,500\">a</p><p begin=\"3000ms\" end=" +
                "\"4500ms\">b</p><p begin=\"1:05.250\" end=\"1:06\">c</p><p begin=\"xx\">d</p></div></bod" +
                "y></tt>",
            listOf(
                "1.5~2.5 - 'a'",
                "3~4.5 - 'b'",
                "65.25~66 - 'c'",
            ),
        ),
        TtmlCase(
            "outOfOrder",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"9.0s\" end=\"10.0s\">z</p><p begin=\"1.0s\" end=\"2.0s\">a</p><p " +
                "begin=\"5.0s\" end=\"6.0s\">m</p><p begin=\"1.0s\" end=\"1.5s\">same</p></div></body></t" +
                "t>",
            listOf(
                "1~2 - 'a'",
                "1~1.5 - 'same'",
                "5~6 - 'm'",
                "9~10 - 'z'",
            ),
        ),
        TtmlCase(
            "textOutsideP",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div>lepas <span begin=\"1.0s\">x</span> <p begin=\"2.0s\">dalam</p> sisa</div></" +
                "body></tt>",
            listOf(
                "2~- - 'dalam'",
            ),
        ),
        TtmlCase(
            "whitespaceBetween",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" end=\"3.0s\">\n   <span begin=\"1.0s\" end=\"2.0s\">a</spa" +
                "n>\n   <span begin=\"2.0s\" end=\"3.0s\">b</span>\n  </p></div></body></tt>",
            listOf(
                "1~3 - 'a b' [1~2:'a ' 2~3:'b']",
            ),
        ),
        TtmlCase(
            "leadingSpacePending",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\"> \n <span begin=\"1.0s\" end=\"2.0s\">x</span></p><p begin" +
                "=\"3.0s\"> \n teks langsung</p></div></body></tt>",
            listOf(
                "1~2 - 'x' [1~2:'x']",
                "3~- - 'teks langsung'",
            ),
        ),
        TtmlCase(
            "trailingSpaceTrim",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" end=\"3.0s\"><span begin=\"1.0s\" end=\"2.0s\">a </span><s" +
                "pan begin=\"2.0s\" end=\"3.0s\">b </span> </p></div></body></tt>",
            listOf(
                "1~3 - 'a b' [1~2:'a ' 2~3:'b']",
            ),
        ),
        TtmlCase(
            "syllables",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" end=\"3.0s\"><span begin=\"1.0s\" end=\"1.5s\">Sy</span><s" +
                "pan begin=\"1.5s\" end=\"2.0s\">lla</span><span begin=\"2.0s\" end=\"2.5s\">ble</span> <" +
                "span begin=\"2.5s\" end=\"3.0s\">two</span></p></div></body></tt>",
            listOf(
                "1~3 - 'Syllable two' [1~1.5:'Sy' 1.5~2:'lla' 2~2.5:'ble ' 2.5~3:'two']",
            ),
        ),
        TtmlCase(
            "multiSpaceText",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\">  banyak \t  spasi\n\n di sini  </p></div></body></tt>",
            listOf(
                "1~- - 'banyak spasi di sini'",
            ),
        ),
        TtmlCase(
            "wordsWithNbspJoin",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\"><span begin=\"1.0s\" end=\"2.0s\">a\u00A0</span><span begi" +
                "n=\"2.0s\" end=\"3.0s\">b</span></p></div></body></tt>",
            listOf(
                "1~3 - 'a b' [1~2:'a\\u00A0' 2~3:'b']",
            ),
        ),
        TtmlCase(
            "doctypeAndPi",
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?><!DOCTYPE tt><tt><body><div><p begin=\"1.0s\">" +
                "x</p></div></body></tt>",
            listOf(
                "1~- - 'x'",
            ),
        ),
        TtmlCase(
            "strayAngle",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\">a < b > c</p></div></body></tt>",
            listOf(
                "1~- - 'a b > c'",
            ),
        ),
        TtmlCase(
            "attrWithGt",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" note=\"a>b\">x</p></div></body></tt>",
            listOf(
                "1~- - 'b\">x'",
            ),
        ),
        TtmlCase(
            "paraEndOnly",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p end=\"4.0s\">tanpa begin</p></div></body></tt>",
            emptyList(),
        ),
        TtmlCase(
            "emptyP",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\"></p><p begin=\"2.0s\">   </p><p begin=\"3.0s\">ok</p></div" +
                "></body></tt>",
            listOf(
                "3~- - 'ok'",
            ),
        ),
        TtmlCase(
            "cjk",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1.0s\" end=\"3.0s\"><span begin=\"1.0s\" end=\"2.0s\">\u3053" +
                "\u3093</span><span begin=\"2.0s\" end=\"3.0s\">\u306B\u3061\u306F</span></p></div></body" +
                "></tt>",
            listOf(
                "1~3 - '\\u3053\\u3093\\u306B\\u3061\\u306F' [1~2:'\\u3053\\u3093' 2~3:'\\u306B\\u3061\\u" +
                    "306F']",
            ),
        ),
        TtmlCase(
            "bigHours",
            "<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"" +
                "><body><div><p begin=\"1:00:00.0\" end=\"1:00:02.5\">jam</p></div></body></tt>",
            listOf(
                "3600~3602.5 - 'jam'",
            ),
        ),
    )

private val PLUS_CASES =
    listOf(
        PlusCase(
            "legacyBasic",
            "{\"type\":\"Word\",\"lyrics\":[{\"time\":1000,\"duration\":2000,\"text\":\"Halo dunia\"," +
                "\"element\":{\"singer\":\"V2\"},\"syllabus\":[{\"time\":1000,\"duration\":500,\"text\":" +
                "\"Halo \"},{\"time\":1500,\"duration\":1500,\"text\":\"dunia\"}]},{\"time\":5000,\"durat" +
                "ion\":1000,\"text\":\"Baris\",\"isBackground\":true},{\"bad\":true}]}",
            listOf(
                "1~3 v2 'Halo dunia' [1~1.5:'Halo ' 1.5~3:'dunia']",
                "5~6 -* 'Baris'",
            ),
        ),
        PlusCase(
            "notObject",
            "\"x\"",
            null,
        ),
        PlusCase(
            "noLyrics",
            "{}",
            null,
        ),
        PlusCase(
            "emptyLyrics",
            "{\"lyrics\":[]}",
            null,
        ),
        PlusCase(
            "allBadEntries",
            "{\"lyrics\":[{\"bad\":1},\"x\",null,{\"time\":\"a\"}]}",
            null,
        ),
        PlusCase(
            "bgWordSplit",
            "{\"type\":\"Word\",\"lyrics\":[{\"time\":1000,\"duration\":4000,\"text\":\"Halo dunia (o" +
                "oh)\",\"element\":{\"singer\":\"v2\"},\"syllabus\":[{\"time\":1000,\"duration\":1000,\"t" +
                "ext\":\"Halo \"},{\"time\":2000,\"duration\":1000,\"text\":\"dunia \"},{\"time\":3000,\"" +
                "duration\":1000,\"text\":\"(ooh)\",\"isBackground\":true}]}]}",
            listOf(
                "1~5 v2 'Halo dunia' [1~2:'Halo ' 2~3:'dunia ']",
                "3~4 v2* 'ooh' [3~4:'(ooh)']",
            ),
        ),
        PlusCase(
            "allBgWords",
            "{\"lyrics\":[{\"time\":0,\"duration\":1000,\"text\":\"x\",\"syllabus\":[{\"time\":0,\"du" +
                "ration\":500,\"text\":\"a \",\"isBackground\":true},{\"time\":500,\"duration\":500,\"tex" +
                "t\":\"b\",\"isBackground\":true}]}]}",
            listOf(
                "0~1 -* 'a b' [0~0.5:'a ' 0.5~1:'b']",
            ),
        ),
        PlusCase(
            "lineBackgroundFlag",
            "{\"lyrics\":[{\"time\":1000,\"duration\":500,\"text\":\"(la la)\",\"isBackground\":true}" +
                "]}",
            listOf(
                "1~1.5 -* '(la la)'",
            ),
        ),
        PlusCase(
            "lineBackgroundWithWords",
            "{\"lyrics\":[{\"time\":1000,\"duration\":1000,\"text\":\"x\",\"isBackground\":true,\"syl" +
                "labus\":[{\"time\":1000,\"duration\":500,\"text\":\"la \"},{\"time\":1500,\"duration\":5" +
                "00,\"text\":\"la\"}]}]}",
            listOf(
                "1~2 -* 'la la' [1~1.5:'la ' 1.5~2:'la']",
            ),
        ),
        PlusCase(
            "noDuration",
            "{\"lyrics\":[{\"time\":2000,\"text\":\"tanpa durasi\"},{\"time\":4000,\"text\":\"dua\"," +
                "\"syllabus\":[{\"time\":4000,\"text\":\"du\"},{\"time\":4300,\"text\":\"a\"}]}]}",
            listOf(
                "2~4 - 'tanpa durasi'",
                "4~4.8 - 'dua' [4~4.3:'du' 4.3~4.8:'a']",
            ),
        ),
        PlusCase(
            "badSyllables",
            "{\"lyrics\":[{\"time\":1000,\"duration\":1000,\"text\":\"ab\",\"syllabus\":[{\"time\":10" +
                "00,\"duration\":500,\"text\":\"a\"},{\"nope\":1},{\"time\":\"x\",\"text\":\"z\"},{\"time" +
                "\":1500,\"duration\":\"x\",\"text\":\"b\"},null,{\"time\":1700,\"duration\":100}]}]}",
            listOf(
                "1~2 - 'ab' [1~1.5:'a' 1.5~2:'b']",
            ),
        ),
        PlusCase(
            "syllabusEmptyText",
            "{\"lyrics\":[{\"time\":1000,\"duration\":1000,\"text\":\"Teks baris\",\"syllabus\":[]}]}",
            listOf(
                "1~2 - 'Teks baris'",
            ),
        ),
        PlusCase(
            "syllabusBlankWords",
            "{\"lyrics\":[{\"time\":1000,\"duration\":1000,\"text\":\"Teks\",\"syllabus\":[{\"time\":" +
                "1000,\"duration\":500,\"text\":\" \"}]}]}",
            listOf(
                "1~2 - '' [1~1.5:' ']",
            ),
        ),
        PlusCase(
            "singerCases",
            "{\"lyrics\":[{\"time\":1000,\"text\":\"a\",\"element\":{\"singer\":\"V1\"}},{\"time\":20" +
                "00,\"text\":\"b\",\"element\":{\"singer\":\"\"}},{\"time\":3000,\"text\":\"c\",\"element" +
                "\":{\"singer\":5}},{\"time\":4000,\"text\":\"d\",\"element\":\"x\"},{\"time\":5000,\"tex" +
                "t\":\"e\",\"element\":{\"singer\":\"\u0130STANBUL\"}}]}",
            listOf(
                "1~2 v1 'a'",
                "2~3 - 'b'",
                "3~4 - 'c'",
                "4~5 - 'd'",
                "5~- i\u0307stanbul 'e'",
            ),
        ),
        PlusCase(
            "sortStable",
            "{\"lyrics\":[{\"time\":9000,\"text\":\"z\"},{\"time\":1000,\"text\":\"a1\"},{\"time\":10" +
                "00,\"text\":\"a2\"},{\"time\":5000,\"text\":\"m\"}]}",
            listOf(
                "1~- - 'a1'",
                "1~5 - 'a2'",
                "5~9 - 'm'",
                "9~- - 'z'",
            ),
        ),
        PlusCase(
            "sortWithBg",
            "{\"lyrics\":[{\"time\":1000,\"duration\":3000,\"text\":\"x\",\"syllabus\":[{\"time\":300" +
                "0,\"duration\":500,\"text\":\"late \"},{\"time\":1000,\"duration\":500,\"text\":\"(early" +
                ")\",\"isBackground\":true}]},{\"time\":2000,\"duration\":500,\"text\":\"mid\"}]}",
            listOf(
                "1~4 - 'late' [3~3.5:'late ']",
                "1~1.5 -* 'early' [1~1.5:'(early)']",
                "2~2.5 - 'mid'",
            ),
        ),
        PlusCase(
            "translations",
            "{\"lyrics\":[{\"time\":0,\"duration\":1000,\"text\":\"\u3053\u3093\u306B\u3061\u306F\"," +
                "\"translation\":{\"lang\":\"id\",\"text\":\"Halo\"},\"transliteration\":{\"lang\":\"ja\"" +
                ",\"text\":\"konnichiwa\",\"syllabus\":[]}},{\"time\":2000,\"duration\":1000,\"text\":\"S" +
                "ame\",\"translation\":\"Same\",\"transliteration\":{\"text\":\"  \"}},{\"time\":3000,\"d" +
                "uration\":1000,\"text\":\"Str\",\"translation\":\"  banyak   spasi \",\"transliteration" +
                "\":\"str\"},{\"time\":4000,\"duration\":1000,\"text\":\"Num\",\"translation\":5,\"transl" +
                "iteration\":null}]}",
            listOf(
                "0~1 - '\\u3053\\u3093\\u306B\\u3061\\u306F' tr='Halo' tl='konnichiwa'",
                "2~3 - 'Same'",
                "3~4 - 'Str' tr='banyak spasi' tl='str'",
                "4~5 - 'Num'",
            ),
        ),
        PlusCase(
            "translitWords",
            "{\"lyrics\":[{\"time\":1000,\"duration\":2000,\"text\":\"\u3053\u3093\u306B\u3061\u306F" +
                "\",\"transliteration\":{\"lang\":\"ja\",\"text\":\"konnichiwa\",\"syllabus\":[{\"time\":" +
                "1000,\"duration\":500,\"text\":\"kon\"},{\"time\":1500,\"duration\":500,\"text\":\"nichi" +
                "\"},{\"time\":2000,\"duration\":1000,\"text\":\"wa\"}]}},{\"time\":4000,\"duration\":100" +
                "0,\"text\":\"\u3055\u3088\u306A\u3089\",\"transliteration\":{\"lang\":\"ja\",\"text\":\"" +
                "sayonara\",\"syllabus\":[{\"time\":4000,\"duration\":500,\"text\":\"xx\"}]}},{\"time\":6" +
                "000,\"duration\":1000,\"text\":\"\u3042\",\"transliteration\":{\"lang\":\"ja\",\"syllabu" +
                "s\":[{\"time\":6000,\"duration\":500,\"text\":\"a\"},{\"nope\":1}]}},{\"time\":8000,\"du" +
                "ration\":1000,\"text\":\"\u3044\",\"transliteration\":{\"lang\":\"ja\",\"text\":\"i\",\"" +
                "syllabus\":[{\"time\":8000,\"text\":\"i\"}]}},{\"time\":9000,\"duration\":1000,\"text\":" +
                "\"same\",\"transliteration\":{\"lang\":\"en\",\"syllabus\":[{\"time\":9000,\"duration\":" +
                "500,\"text\":\"same\"}]}},{\"time\":10000,\"duration\":1000,\"text\":\"u\",\"translitera" +
                "tion\":{\"lang\":\"ja\",\"text\":\"u u\",\"syllabus\":[{\"time\":10000,\"duration\":300," +
                "\"text\":\"u \"},{\"time\":10300,\"duration\":300,\"text\":\"u\"}]}}]}",
            listOf(
                "1~3 - '\\u3053\\u3093\\u306B\\u3061\\u306F' tl='konnichiwa' tw[1~1.5:'kon' 1.5~2:'nichi'" +
                    " 2~3:'wa']",
                "4~5 - '\\u3055\\u3088\\u306A\\u3089' tl='sayonara'",
                "6~7 - '\\u3042' tl='a' tw[6~6.5:'a']",
                "8~9 - '\\u3044' tl='i' tw[8~8:'i']",
                "9~10 - 'same'",
                "10~11 - 'u' tl='u u' tw[10~10.3:'u ' 10.3~10.6:'u']",
            ),
        ),
        PlusCase(
            "bgParens",
            "{\"lyrics\":[{\"time\":1000,\"duration\":1000,\"text\":\"a\",\"syllabus\":[{\"time\":100" +
                "0,\"duration\":500,\"text\":\"A \"},{\"time\":1500,\"duration\":500,\"text\":\"(\",\"isB" +
                "ackground\":true}]},{\"time\":3000,\"duration\":1000,\"text\":\"b\",\"syllabus\":[{\"tim" +
                "e\":3000,\"duration\":500,\"text\":\"B \"},{\"time\":3500,\"duration\":500,\"text\":\"oh" +
                ")\",\"isBackground\":true}]},{\"time\":5000,\"duration\":1000,\"text\":\"c\",\"syllabus" +
                "\":[{\"time\":5000,\"duration\":500,\"text\":\"C \"},{\"time\":5500,\"duration\":500,\"t" +
                "ext\":\"()\",\"isBackground\":true}]}]}",
            listOf(
                "1~2 - 'A' [1~1.5:'A ']",
                "1.5~2 -* '' [1.5~2:'(']",
                "3~4 - 'B' [3~3.5:'B ']",
                "3.5~4 -* 'oh' [3.5~4:'oh)']",
                "5~6 - 'C' [5~5.5:'C ']",
                "5.5~6 -* '' [5.5~6:'()']",
            ),
        ),
        PlusCase(
            "fractionalMs",
            "{\"lyrics\":[{\"time\":1234.5,\"duration\":100.25,\"text\":\"f\",\"syllabus\":[{\"time\"" +
                ":1234.5,\"duration\":50.125,\"text\":\"f\"}]}]}",
            listOf(
                "1.235~1.335 - 'f' [1.235~1.285:'f']",
            ),
        ),
        PlusCase(
            "negativeAndZero",
            "{\"lyrics\":[{\"time\":0,\"duration\":0,\"text\":\"zero\"},{\"time\":-500,\"duration\":1" +
                "00,\"text\":\"neg\"}]}",
            listOf(
                "-0.5~-0.4 - 'neg'",
                "0~0 - 'zero'",
            ),
        ),
        PlusCase(
            "textNotString",
            "{\"lyrics\":[{\"time\":1000,\"duration\":500,\"text\":5},{\"time\":2000,\"duration\":500" +
                "}]}",
            listOf(
                "1~1.5 - ''",
                "2~2.5 - ''",
            ),
        ),
        PlusCase(
            "whitespaceText",
            "{\"lyrics\":[{\"time\":1000,\"duration\":500,\"text\":\"  banyak \\t spasi\\n baris  \"}" +
                ",{\"time\":2000,\"duration\":500,\"text\":\"\u00A0nbsp\uFEFF\"}]}",
            listOf(
                "1~1.5 - 'banyak spasi baris'",
                "2~2.5 - 'nbsp'",
            ),
        ),
    )

private fun l(
    time: Double,
    text: String,
    end: Double? = null,
) = LyricLine(time = time, text = text, end = end)

private val PLAUSIBLE_CASES =
    listOf(
        PlausibleCase(emptyList(), 100.0, false),
        PlausibleCase(emptyList(), null, false),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b")), 100.0, false),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b"), l(3.0, "c")), null, true),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b"), l(3.0, "c")), 100.0, true),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b"), l(3.0, "c")), 2.0, true),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b"), l(3.0, "c")), 0.0, false),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, " "), l(3.0, "c"), l(4.0, "")), null, false),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b"), l(3.0, "\u00A0"), l(4.0, "d")), null, true),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b"), l(3.0, "c"), l(110.0, "", 112.0)), 100.0, true),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b"), l(3.0, "c", 112.0)), 100.0, true),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b"), l(3.0, "c", 112.0001)), 100.0, false),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b"), l(3.0, "c", 111.999)), 100.0, true),
        PlausibleCase(listOf(l(101.0, "a"), l(102.0, "b"), l(103.0, "c")), 100.0, false),
        PlausibleCase(listOf(l(100.0, "a"), l(100.5, "b"), l(101.0, "c")), 100.0, true),
        PlausibleCase(listOf(l(100.0001, "a"), l(100.5, "b"), l(101.0, "c")), 100.0, false),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b"), l(3.0, "c", 50.0)), 30.0, false),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b"), l(3.0, "c")), Double.NaN, false),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b"), l(3.0, "c")), Double.POSITIVE_INFINITY, true),
        PlausibleCase(listOf(l(1.0, "a"), l(2.0, "b"), l(3.0, "c")), -1.0, false),
        PlausibleCase(listOf(l(0.0, "a"), l(2.0, "b"), l(3.0, "c", 3.0)), 0.0, true),
        PlausibleCase(listOf(l(-5.0, "a"), l(2.0, "b"), l(3.0, "c", 3.0)), 0.0, true),
    )

class Lyrics173GoldenTest {
    @Test
    fun parseClockMatchesLegacy() {
        for (case in CLOCK_CASES) {
            val actual = parseClock(case.value)
            val expected = case.expected
            if (expected == null) {
                assertNull(actual, "parseClock(${esc(case.value)})")
            } else {
                assertTrue(actual != null && abs(actual - expected) < 1e-9, "parseClock(${esc(case.value)}) = $actual")
            }
        }
        assertNull(parseClock(null))
    }

    @Test
    fun parseTtmlMatchesLegacy() {
        for (case in TTML_CASES) {
            assertEquals(case.expected, parseTtml(case.xml).map(::render), case.name)
        }
    }

    @Test
    fun mapLyricsPlusMatchesLegacy() {
        for (case in PLUS_CASES) {
            val rows = parseLyricsPlusLines(Json.parseToJsonElement(case.body))
            val actual = rows?.let { mapLyricsPlus(it) }?.map(::render)
            assertEquals(case.expected, actual, case.name)
        }
    }

    @Test
    fun plausibleForMatchesLegacy() {
        for ((index, case) in PLAUSIBLE_CASES.withIndex()) {
            assertEquals(case.expected, plausibleFor(case.lines, case.durationSeconds), "plausibleFor #$index")
        }
    }
}
