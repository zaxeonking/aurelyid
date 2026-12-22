package id.my.aurely.shared.core.text

fun normalizeSearchText(value: String): String {
    val lowered =
        buildString {
            for (ch in decomposeCanonical(value)) {
                if (ch !in '̀'..'ͯ') append(ch)
            }
        }.lowercase()
    val out = StringBuilder(lowered.length)
    var inSpace = false
    for (ch in lowered) {
        if (ch.isJsWhitespace()) {
            inSpace = true
        } else {
            if (inSpace && out.isNotEmpty()) out.append(' ')
            inSpace = false
            out.append(ch)
        }
    }
    return out.toString()
}
