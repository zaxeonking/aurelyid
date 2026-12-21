package com.musicverse.shared.search

import com.musicverse.shared.core.text.JS_SPACE
import com.musicverse.shared.core.text.JS_WS_BODY
import com.musicverse.shared.core.text.collapseJsWhitespace
import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.core.text.trimJs
import com.musicverse.shared.domain.lyrics.stripArtistPrefix
import com.musicverse.shared.domain.track.Track

private val NOT_LETTER_DIGIT_SPACE = Regex("[^\\p{L}\\p{N}$JS_WS_BODY]")
private val ARTIST_LIST_SEPARATOR = Regex("$JS_SPACE*(?:,|&|;| feat\\.? | ft\\.? | and | x )$JS_SPACE*")

/** Bagian lagu yang cukup untuk mengenali lagu yang sama (legacy `SongRef`, `utils/sameSong.ts`). */
data class SongRef(
    val id: String?,
    val title: String,
    val artists: String?,
    val url: String?,
)

fun Track.songRef(): SongRef = SongRef(id.value, title, artistText, externalUrl)

private data class SongKey(
    val title: String,
    val artists: List<String>,
)

private fun plain(value: String): String =
    normalizeSearchText(value).replace(NOT_LETTER_DIGIT_SPACE, " ").collapseJsWhitespace().trimJs()

private fun keyOf(song: SongRef): SongKey {
    val artistsRaw = song.artists ?: ""
    val artists = normalizeSearchText(artistsRaw).split(ARTIST_LIST_SEPARATOR).map { plain(it) }.filter { it.isNotEmpty() }
    return SongKey(plain(stripArtistPrefix(song.title, artistsRaw)), artists)
}

private fun sameKey(
    ka: SongKey,
    kb: SongKey,
): Boolean {
    if (ka.title.isEmpty() || ka.title != kb.title) return false
    if (ka.artists.isEmpty() || kb.artists.isEmpty()) return true
    return ka.artists.any { name -> name in kb.artists }
}

/**
 * Lagu yang sama walau datang dari sumber berbeda (hasil cari, album, lagu artis, playlist, unduhan, lokal): ID atau URL
 * yang persis sama, atau judul sama dan artis beririsan (bila salah satu tanpa artis, judul saja cukup). Versi lain
 * (mis. "(Live)") dianggap lagu lain. Padanan `isSameSong`.
 */
fun isSameSong(
    a: SongRef,
    b: SongRef,
): Boolean {
    if (!a.id.isNullOrEmpty() && !b.id.isNullOrEmpty() && a.id == b.id) return true
    if (!a.url.isNullOrEmpty() && !b.url.isNullOrEmpty() && a.url == b.url) return true
    return sameKey(keyOf(a), keyOf(b))
}

/**
 * Pencocokan untuk daftar (`makeSongMatcher`): bila lagu aktif ada di daftar dengan ID yang persis sama, hanya baris
 * itu yang aktif; bila tidak, semua baris yang lagu yang sama. Tanpa lagu aktif = tidak ada yang cocok.
 */
fun makeSongMatcher(
    list: List<SongRef>,
    playing: SongRef?,
): (SongRef) -> Boolean {
    if (playing == null) return { false }
    val playingId = playing.id
    val exact = !playingId.isNullOrEmpty() && list.any { it.id == playingId }
    if (exact) return { song -> song.id == playingId }
    val playingKey = keyOf(playing)
    return { song ->
        val sameIdentity =
            (!song.id.isNullOrEmpty() && song.id == playingId) ||
                (!song.url.isNullOrEmpty() && song.url == playing.url)
        sameIdentity || sameKey(keyOf(song), playingKey)
    }
}

/** `songTitleKey`: judul yang sudah dinormalkan, kunci pengelompokan sebelum [isSameSong]. */
fun songTitleKey(song: SongRef): String = keyOf(song).title
