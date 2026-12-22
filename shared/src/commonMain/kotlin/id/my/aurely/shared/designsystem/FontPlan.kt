package id.my.aurely.shared.designsystem

object MvFontPlan {
    const val DISPLAY_FAMILY = "Bricolage Grotesque"
    const val BODY_FAMILY = "DM Sans"

    const val CSS_ENDPOINT = "https://fonts.googleapis.com/css2"
    const val TRUSTED_FONT_HOST = "fonts.gstatic.com"

    const val FETCH_USER_AGENT = "Aurely-FontLoader/1"

    const val CACHE_VERSION = 1

    val displayWeights: List<Int> = listOf(600, 700, 800)

    fun bodyWeights(includeHeavyBody: Boolean): List<Int> =
        if (includeHeavyBody) listOf(400, 500, 600, 800) else listOf(400, 500, 600)

    fun cssUrl(includeHeavyBody: Boolean): String =
        CSS_ENDPOINT +
            "?family=" + displayWeights.joinToString(";", prefix = "Bricolage+Grotesque:wght@") +
            "&family=" + bodyWeights(includeHeavyBody).joinToString(";", prefix = "DM+Sans:wght@") +
            "&display=swap"

    fun cacheFileName(
        family: String,
        weight: Int,
    ): String = family.lowercase().replace(' ', '-') + "-" + weight + ".ttf"
}

data class FontFaceSource(
    val family: String,
    val weight: Int,
    val variable: Boolean,
    val url: String,
)

object FontCss {
    private val block = Regex("""@font-face\s*\{([^}]*)\}""")
    private val familyRe = Regex("""font-family\s*:\s*['"]?([^;'"]+)['"]?\s*;""")
    private val weightRe = Regex("""font-weight\s*:\s*(\d{1,4})(?:\s+(\d{1,4}))?\s*;""")
    private val styleRe = Regex("""font-style\s*:\s*([a-z]+)\s*;""")
    private val urlRe = Regex("""url\(\s*['"]?([^)'"\s]+)['"]?\s*\)""")

    fun parse(css: String): List<FontFaceSource> {
        val seen = HashSet<String>()
        val out = ArrayList<FontFaceSource>()
        for (match in block.findAll(css)) {
            val body = match.groupValues[1]
            val family = familyRe.find(body)?.groupValues?.get(1)?.trim() ?: continue
            val weightMatch = weightRe.find(body) ?: continue
            val style = styleRe.find(body)?.groupValues?.get(1) ?: "normal"
            val url = urlRe.find(body)?.groupValues?.get(1) ?: continue
            if (style != "normal" || !isTrustedFontUrl(url)) continue
            val weight = weightMatch.groupValues[1].toInt()
            if (seen.add("$family|$weight")) {
                out += FontFaceSource(family, weight, weightMatch.groupValues[2].isNotEmpty(), url)
            }
        }
        return out
    }

    fun isTrustedFontUrl(url: String): Boolean {
        val prefix = "https://${MvFontPlan.TRUSTED_FONT_HOST}/"
        if (!url.startsWith(prefix) || url.length == prefix.length) return false
        return url.none { it.isWhitespace() || it == '"' || it == '\'' || it == '\\' || it == '@' }
    }

    fun looksLikeSfnt(head: ByteArray): Boolean {
        if (head.size < 4) return false
        val b = IntArray(4) { head[it].toInt() and 0xFF }
        val trueType = b[0] == 0 && b[1] == 1 && b[2] == 0 && b[3] == 0
        val ascii = String(CharArray(4) { b[it].toChar() })
        return trueType || ascii == "true" || ascii == "OTTO"
    }
}
