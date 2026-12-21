package com.musicverse.shared.domain.track

/**
 * Identitas lagu LOKAL (audio yang sudah ada di perangkat, di luar unduhan MusicVerse): `url` = `local:<id>`, id berupa
 * angka (id MediaStore di Android). Padanan `utils/localTrack.ts`. Murni teks, tanpa tipe platform.
 */
const val LOCAL_URL_PREFIX = "local:"

/** Awalan kunci lagu lokal (`downloadKeyOf`); tidak pernah bentrok dengan `sp-`/`tt-` milik unduhan. */
const val LOCAL_KEY_PREFIX = "lc-"

private val LOCAL_ID_PATTERN = Regex("[0-9]{1,18}")

/** 1 sampai 18 angka ASCII, seluruh teks (padanan `/^\d{1,18}$/`; `\d` JS hanya ASCII). */
fun isValidLocalId(id: String): Boolean = LOCAL_ID_PATTERN.matches(id)

/** Id dari `local:<id>`; null bila bukan lagu lokal atau id-nya tak valid. */
fun localIdOf(url: String?): String? {
    if (url.isNullOrEmpty() || !url.startsWith(LOCAL_URL_PREFIX)) return null
    val id = url.substring(LOCAL_URL_PREFIX.length)
    return if (isValidLocalId(id)) id else null
}

fun isLocalTrackUrl(url: String?): Boolean = localIdOf(url) != null

fun localUrlFor(id: String): String = "$LOCAL_URL_PREFIX$id"
