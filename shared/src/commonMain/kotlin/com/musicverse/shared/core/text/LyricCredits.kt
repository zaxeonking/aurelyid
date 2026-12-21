package com.musicverse.shared.core.text

/**
 * `CREDIT_LINE` di `lyricsApi.ts`: baris LRC yang hanya kredit ("[00:00.00]作词 : ...", "[00:01]Lyrics by: ...").
 * Bendera `i` JS (tanpa `u`) hanya memengaruhi huruf ASCII di sini, sama dengan `IGNORE_CASE` Java tanpa Unicode.
 */
private val CREDIT_LINE =
    Regex(
        "^$JS_SPACE*\\[[^\\]]+\\]$JS_SPACE*" +
            "(?:作词|作曲|编曲|制作人?|混音|母带|监制|词|曲|" +
            "lyrics?$JS_SPACE+by|music$JS_SPACE+by|composed?$JS_SPACE+by|" +
            "produced?$JS_SPACE+by|arranged?$JS_SPACE+by)" +
            "$JS_SPACE*[:：]",
        RegexOption.IGNORE_CASE,
    )

private val LINE_BREAK = Regex("\r?\n")

/**
 * Padanan `stripCredits` (`lyricsApi.ts`): buang baris kredit NetEase, sisanya digabung lagi dengan `\n`
 * (pemisah `\r\n` menjadi `\n`, seperti `split(/\r?\n/).join('\n')` di legacy).
 */
internal fun stripLyricCredits(lrc: String): String =
    lrc.split(LINE_BREAK).filterNot { CREDIT_LINE.containsMatchIn(it) }.joinToString("\n")
