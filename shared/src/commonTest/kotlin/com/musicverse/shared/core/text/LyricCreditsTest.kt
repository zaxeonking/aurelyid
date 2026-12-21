package com.musicverse.shared.core.text

import kotlin.test.Test
import kotlin.test.assertEquals

/** Ekspektasi dihasilkan dengan menjalankan `CREDIT_LINE`/`stripCredits` asli `lyricsApi.ts` di Node. */
class LyricCreditsTest {
    @Test
    fun dropsCreditLinesAndKeepsLyrics() {
        val input =
            listOf(
                "[00:00.00]作词 : 某人",
                "[00:01.00] 作曲：某人",
                "[00:02.00]Lyrics by: Foo",
                "[00:03.00]LYRICS  BY : Foo",
                "[00:04.00]Composer: X",
                "[00:05.00]Composed by: X",
                " [00:06.00] Produced by　:",
                "[00:07.00]Real lyric: here",
                "[00:08.00]词",
                "[00:09.00]词汇 : x",
                "[00:10.00]Hello",
            ).joinToString("\r\n")

        val expected =
            "[00:04.00]Composer: X\n[00:07.00]Real lyric: here\n[00:08.00]词\n[00:09.00]词汇 : x\n[00:10.00]Hello"
        assertEquals(expected, stripLyricCredits(input))
    }

    @Test
    fun normalizesLineBreaksAndKeepsEmptyLines() {
        assertEquals("a\n\nb", stripLyricCredits("a\r\n\r\nb"))
        assertEquals("", stripLyricCredits(""))
        assertEquals("", stripLyricCredits("[00:00.00]Music by: Z"))
    }
}
