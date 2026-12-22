package id.my.aurely.shared.update

object UpdatePolling {
    const val FIRST_CHECK_MS: Long = 4_000

    const val POLL_MS: Long = 5 * 60_000

    const val MIN_GAP_MS: Long = 4 * 60_000

    const val RESUME_GAP_MS: Long = 60_000

    fun shouldCheck(
        nowMs: Long,
        lastCheckMs: Long,
        gapMs: Long,
        busy: Boolean,
    ): Boolean = !busy && (lastCheckMs == 0L || nowMs - lastCheckMs >= gapMs)
}

private val LEADING_MARKS = Regex("^[\\s#>*\\-+\u2022]+")
private val INLINE_MARKS = Regex("[*_`]")
private val MD_LINK = Regex("\\[([^\\]]+)]\\([^)]*\\)")

fun releaseHighlight(notes: String): String? {
    for (raw in notes.split('\n')) {
        val line =
            raw
                .replace(LEADING_MARKS, "")
                .replace(INLINE_MARKS, "")
                .replace(MD_LINK, "$1")
                .trim()
        if (line.length >= 4) return line
    }
    return null
}
