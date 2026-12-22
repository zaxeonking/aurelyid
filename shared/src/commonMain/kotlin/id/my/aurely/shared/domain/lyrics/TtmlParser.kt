package id.my.aurely.shared.domain.lyrics

import id.my.aurely.shared.core.text.collapseJsWhitespace
import id.my.aurely.shared.core.text.isJsWhitespace
import id.my.aurely.shared.core.text.trimJs

private const val WS = "\\t\\n\\u000B\\u000C\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

private val COMMENT = Regex("<!--[\\s\\S]*?-->")
private val TOKEN = Regex("<(/?)([A-Za-z0-9_:.-]+)([^>]*?)(/?)>|([^<]+)")
private val ENTITY = Regex("&(?:#([0-9]+)|#x([0-9a-f]+)|([a-z]+));", RegexOption.IGNORE_CASE)
private val BACKGROUND_ROLE = Regex("x-bg", RegexOption.IGNORE_CASE)
private val NAMED_ENTITIES = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'")

private const val MAX_CODE_POINT = 0x10FFFFL

private fun codePointString(codePoint: Long?): String? {
    if (codePoint == null || codePoint < 0 || codePoint > MAX_CODE_POINT) return null
    val cp = codePoint.toInt()
    if (cp <= 0xFFFF) return cp.toChar().toString()
    val v = cp - 0x10000
    return charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString()
}

private fun decodeEntities(text: String): String =
    ENTITY.replace(text) { match ->
        val dec = match.groups[1]?.value
        val hex = match.groups[2]?.value
        val name = match.groups[3]?.value
        when {
            dec != null -> codePointString(dec.toLongOrNull(10)) ?: match.value
            hex != null -> codePointString(hex.toLongOrNull(16)) ?: match.value
            else -> NAMED_ENTITIES[name.orEmpty().lowercase()] ?: match.value
        }
    }

private val CLOCK_MS = Regex("([0-9]+(?:\\.[0-9]+)?)ms", RegexOption.IGNORE_CASE)
private val CLOCK_S = Regex("([0-9]+(?:\\.[0-9]+)?)s", RegexOption.IGNORE_CASE)
private val CLOCK_HMS = Regex("(?:([0-9]+):)?([0-9]+):([0-9]+(?:[.,][0-9]+)?)")
private val CLOCK_PLAIN = Regex("[0-9]+(?:\\.[0-9]+)?")

fun parseClock(value: String?): Double? {
    if (value.isNullOrEmpty()) return null
    val v = value.trimJs()
    CLOCK_MS.matchEntire(v)?.let { return it.groupValues[1].toDouble() / 1000 }
    CLOCK_S.matchEntire(v)?.let { return it.groupValues[1].toDouble() }
    CLOCK_HMS.matchEntire(v)?.let { m ->
        val hours = m.groups[1]?.value?.toDouble() ?: 0.0
        return hours * 3600 + m.groupValues[2].toDouble() * 60 + m.groupValues[3].replace(',', '.').toDouble()
    }
    return if (CLOCK_PLAIN.matches(v)) v.toDouble() else null
}

private fun attrRegex(name: String): Regex =
    Regex("(?:^|[$WS])(?:[A-Za-z0-9_-]+:)?$name[$WS]*=[$WS]*(?:\"([^\"]*)\"|'([^']*)')", RegexOption.IGNORE_CASE)

private val ATTR_BEGIN = attrRegex("begin")
private val ATTR_END = attrRegex("end")
private val ATTR_AGENT = attrRegex("agent")
private val ATTR_ROLE = attrRegex("role")

private fun attr(
    tag: String,
    regex: Regex,
): String? {
    val match = regex.find(tag) ?: return null
    return decodeEntities(match.groups[1]?.value ?: match.groups[2]?.value ?: "")
}

private class WordBuf(
    val time: Double,
    val end: Double,
    var text: String,
)

private class SpanFrame(
    val begin: Double?,
    val end: Double?,
    val background: Boolean,
    var text: String = "",
)

private fun List<WordBuf>.toWords(): List<LyricWord> = map { LyricWord(time = it.time, end = it.end, text = it.text) }

private fun String.trimEndJs(): String = trimEnd { it.isJsWhitespace() }

private class TtmlReader {
    val lines = ArrayList<LyricLine>()
    var paraOpen = false
    var paraBegin: Double? = null
    var paraEnd: Double? = null
    var paraAgent: String? = null
    var words = ArrayList<WordBuf>()
    var bgWords = ArrayList<WordBuf>()
    var bareText = ""
    var pendingSpace = false
    val spans = ArrayList<SpanFrame>()

    private fun insideBackground(): Boolean = spans.any { it.background }

    fun closeWord(frame: SpanFrame) {
        val begin = frame.begin
        if (frame.text.trimJs().isEmpty() || begin == null) return
        val word = WordBuf(time = begin, end = frame.end ?: begin, text = frame.text)
        val insideBg = frame.background || insideBackground()
        (if (insideBg) bgWords else words).add(word)
    }

    fun pushSpaceToLast() {
        val last = (if (insideBackground()) bgWords else words).lastOrNull() ?: return
        if (last.text.isEmpty() || !last.text.last().isJsWhitespace()) last.text += " "
    }

    fun flushPara() {
        if (!paraOpen) return
        words.lastOrNull()?.let { it.text = it.text.trimEndJs() }
        bgWords.lastOrNull()?.let { it.text = it.text.trimEndJs() }
        val mainRaw = if (words.isNotEmpty()) words.joinToString("") { it.text } else bareText
        val mainText = mainRaw.collapseJsWhitespace().trimJs()
        val start = if (words.isNotEmpty()) words[0].time else paraBegin
        if (start != null && (mainText.isNotEmpty() || words.isNotEmpty())) {
            lines.add(
                LyricLine(time = start, text = mainText, end = paraEnd, words = words.toWords(), agent = paraAgent),
            )
        }
        if (bgWords.isNotEmpty()) {
            val joined = bgWords.joinToString("") { it.text }.collapseJsWhitespace().trimJs()
            lines.add(
                LyricLine(
                    time = bgWords[0].time,
                    text = joined.removePrefix("(").removeSuffix(")"),
                    words = bgWords.toWords(),
                    agent = paraAgent,
                    background = true,
                ),
            )
        }
        paraOpen = false
        words = ArrayList()
        bgWords = ArrayList()
        bareText = ""
        pendingSpace = false
        spans.clear()
    }

    fun onText(raw: String) {
        if (!paraOpen) return
        val decoded = decodeEntities(raw)
        val blank = decoded.trimJs().isEmpty()
        val timed = spans.lastOrNull { it.begin != null }
        if (timed != null && (!blank || timed.text.isNotEmpty())) {
            timed.text += decoded
        } else if (blank) {
            if (words.isNotEmpty() || bgWords.isNotEmpty()) pushSpaceToLast() else pendingSpace = true
        } else if (!insideBackground()) {
            bareText += (if (pendingSpace) " " else "") + decoded
            pendingSpace = false
        }
    }

    fun onTag(
        rawName: String,
        rawAttrs: String,
        closing: Boolean,
        selfClose: Boolean,
    ) {
        when (rawName.lowercase().substringAfterLast(':')) {
            "p" -> {
                flushPara()
                if (!closing) {
                    paraOpen = true
                    paraBegin = parseClock(attr(rawAttrs, ATTR_BEGIN))
                    paraEnd = parseClock(attr(rawAttrs, ATTR_END))
                    paraAgent = attr(rawAttrs, ATTR_AGENT)?.takeIf { it.isNotEmpty() }
                    if (selfClose) flushPara()
                }
            }
            "span" ->
                if (paraOpen) {
                    if (closing) {
                        if (spans.isNotEmpty()) closeWord(spans.removeAt(spans.lastIndex))
                    } else if (!selfClose) {
                        spans.add(
                            SpanFrame(
                                begin = parseClock(attr(rawAttrs, ATTR_BEGIN)),
                                end = parseClock(attr(rawAttrs, ATTR_END)),
                                background = BACKGROUND_ROLE.containsMatchIn(attr(rawAttrs, ATTR_ROLE).orEmpty()),
                            ),
                        )
                    }
                }
            "br" -> if (paraOpen) bareText += " "
        }
    }
}

fun parseTtml(xml: String): List<LyricLine> {
    val reader = TtmlReader()
    for (match in TOKEN.findAll(COMMENT.replace(xml, ""))) {
        val textNode = match.groups[5]?.value
        if (textNode != null) {
            reader.onText(textNode)
        } else {
            reader.onTag(
                rawName = match.groupValues[2],
                rawAttrs = match.groupValues[3],
                closing = match.groupValues[1].isNotEmpty(),
                selfClose = match.groupValues[4].isNotEmpty(),
            )
        }
    }
    reader.flushPara()
    return finalizeLines(reader.lines.sortedBy { it.time })
}
