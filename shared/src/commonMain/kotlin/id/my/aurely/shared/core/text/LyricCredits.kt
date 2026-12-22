package id.my.aurely.shared.core.text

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

internal fun stripLyricCredits(lrc: String): String =
    lrc.split(LINE_BREAK).filterNot { CREDIT_LINE.containsMatchIn(it) }.joinToString("\n")
