package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.core.text.JS_SPACE
import com.musicverse.shared.core.text.JS_WS_BODY
import com.musicverse.shared.core.text.collapseJsWhitespace
import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.core.text.trimJs

private val NOT_LETTER_DIGIT_SPACE = Regex("[^\\p{L}\\p{N}$JS_WS_BODY]")
private val ARTIST_LIST_SEPARATOR = Regex("$JS_SPACE*(?:,|&|;| feat\\.? | ft\\.? | and | x )$JS_SPACE*")
private val TITLE_SEPARATOR = Regex("$JS_SPACE+[-\\u2013\\u2014|]$JS_SPACE+")

/** Padanan `plain` di `utils/trackTitle.ts`: kunci banding tanpa tanda baca. */
private fun plain(value: String): String =
    normalizeSearchText(value).replace(NOT_LETTER_DIGIT_SPACE, " ").collapseJsWhitespace().trimJs()

private fun artistList(artists: String): List<String> =
    normalizeSearchText(artists).split(ARTIST_LIST_SEPARATOR).map { plain(it) }.filter { it.isNotEmpty() }

private fun isArtist(
    part: String,
    names: List<String>,
): Boolean {
    val p = plain(part)
    if (p.isEmpty()) return false
    return names.any { n -> p == n || (p.length >= 3 && n.contains(p)) || (n.length >= 3 && p.contains(n)) }
}

/**
 * Padanan `stripArtistPrefix`: HANYA untuk pencocokan dan pencarian. Judul playlist kadang "Artis - Judul"; bagian
 * artis dibuang supaya perbandingan adil. Hasilnya tidak pernah disimpan atau ditampilkan. Hanya membuang bagian yang
 * jelas nama artis (utuh, minimal 3 huruf) dan tidak pernah menghasilkan judul yang terlalu pendek ("Ho-Kago Tea Time"
 * tidak boleh jadi "Ho").
 */
fun stripArtistPrefix(
    title: String,
    artists: String,
): String {
    val trimmed = title.trimJs()
    val names = artistList(artists)
    if (names.isEmpty()) return trimmed
    val seps = TITLE_SEPARATOR.findAll(trimmed).toList()
    if (seps.isEmpty()) return trimmed

    fun usable(value: String): Boolean = plain(value).length >= 3

    fun before(sep: MatchResult): String = trimmed.substring(0, sep.range.first)

    fun after(sep: MatchResult): String = trimmed.substring(sep.range.last + 1)

    // Nama artis yang sendiri memuat pemisah: segmen awal/akhir yang PERSIS nama artis dibuang.
    for (sep in seps) {
        val rest = after(sep).trimJs()
        if (usable(rest) && plain(before(sep)) in names) return rest
    }
    for (sep in seps.asReversed()) {
        val head = before(sep).trimJs()
        if (usable(head) && plain(after(sep)) in names) return head
    }
    val first = seps.first()
    val firstRest = after(first).trimJs()
    // Kedua sisi sama-sama terbaca sebagai artis: ambigu, jangan dipotong.
    if (firstRest.isNotEmpty() && usable(firstRest) && isArtist(before(first), names) && !isArtist(firstRest, names)) {
        return firstRest
    }
    val last = seps.last()
    val lastHead = before(last).trimJs()
    if (lastHead.isNotEmpty() && usable(lastHead) && isArtist(after(last), names) && !isArtist(lastHead, names)) {
        return lastHead
    }
    return trimmed
}
