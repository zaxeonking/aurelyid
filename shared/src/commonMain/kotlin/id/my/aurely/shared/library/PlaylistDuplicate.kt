package id.my.aurely.shared.library

import id.my.aurely.shared.domain.track.Track

const val DUPLICATE_OVERLAP = 0.7

fun playlistNameKey(name: String): String {
    val sb = StringBuilder(name.length)
    var space = false
    for (ch in name.lowercase()) {
        if (ch.isLetterOrDigit()) {
            if (space && sb.isNotEmpty()) sb.append(' ')
            sb.append(ch)
            space = false
        } else {
            space = true
        }
    }
    return sb.toString().ifEmpty { name.trim().lowercase() }
}

private fun tidy(text: String): String {
    val sb = StringBuilder(text.length)
    var space = false
    for (ch in text.lowercase()) {
        if (ch.isLetterOrDigit()) {
            if (space && sb.isNotEmpty()) sb.append(' ')
            sb.append(ch)
            space = false
        } else {
            space = true
        }
    }
    return sb.toString()
}

private fun coreTitle(title: String): String {
    val noBrackets = title.replace(Regex("[\\(\\[][^\\)\\]]*[\\)\\]]"), " ")
    val head = noBrackets.substringBefore(" - ")
    return tidy(head).ifEmpty { tidy(title) }
}

private fun firstArtist(artistText: String): String {
    val first = artistText.split(',', '&', ';', '/').first().split(Regex("(?i)\\s+(feat\\.?|ft\\.?|featuring|x)\\s+")).first()
    return tidy(first)
}

fun songKey(
    title: String,
    artistText: String,
): String = coreTitle(title) + "|" + firstArtist(artistText)

fun songKey(track: Track): String = songKey(track.title, track.artistText)

fun isSamePlaylist(
    nameA: String,
    keysA: Set<String>,
    nameB: String,
    keysB: Set<String>,
): Boolean {
    if (playlistNameKey(nameA) != playlistNameKey(nameB)) return false
    if (keysA.isEmpty() || keysB.isEmpty()) return true
    val shared = if (keysA.size <= keysB.size) keysA.count { it in keysB } else keysB.count { it in keysA }
    return shared.toDouble() / minOf(keysA.size, keysB.size) >= DUPLICATE_OVERLAP
}

fun isSamePlaylist(
    nameA: String,
    tracksA: List<Track>,
    nameB: String,
    tracksB: List<Track>,
): Boolean = isSamePlaylist(nameA, tracksA.mapTo(HashSet()) { songKey(it) }, nameB, tracksB.mapTo(HashSet()) { songKey(it) })

class KnownPlaylist(
    val name: String,
    val keys: Set<String>,
    val sourceId: String?,
    val aliases: Set<String> = emptySet(),
)

fun isDuplicateOfAny(
    known: Collection<KnownPlaylist>,
    name: String,
    keys: Set<String>,
    sourceId: String? = null,
): Boolean =
    known.any { k ->
        (sourceId != null && (k.sourceId == sourceId || sourceId in k.aliases)) ||
            isSamePlaylist(k.name, k.keys, name, keys)
    }
