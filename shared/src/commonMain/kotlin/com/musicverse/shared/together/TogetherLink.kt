package com.musicverse.shared.together

import com.musicverse.shared.share.SHARE_WEB_BASE

/**
 * Tautan gabung Listen Together (tahap E butir 6): `https://aurely.my.id/t/<kode>` (halaman web `api/t.mjs`, juga
 * App Links ke app) dan `musicverse://t/<kode>`. Murni. Tautan HANYA membuka lembar Dengar bareng dengan kode terisi;
 * bergabung tetap butuh ketukan pengguna (tautan tidak pernah memicu aksi sendiri).
 */
fun togetherJoinUrl(code: String): String = "$SHARE_WEB_BASE/t/${code.lowercase()}"

/**
 * Kode room dari tautan gabung, atau null. Query, fragmen, dan garis miring penutup diabaikan; huruf besar diterima.
 * Host lain ditolak (hanya situs MusicVerse atau skema `musicverse`).
 */
fun parseTogetherLink(raw: String): String? {
    var text = raw.trim()
    text.indexOf('#').takeIf { it >= 0 }?.let { text = text.substring(0, it) }
    text.indexOf('?').takeIf { it >= 0 }?.let { text = text.substring(0, it) }
    text = text.trimEnd('/')
    val path =
        when {
            text.startsWith("aurely://", ignoreCase = true) -> text.substring("aurely://".length)
            text.startsWith("musicverse://", ignoreCase = true) -> text.substring("musicverse://".length)
            text.startsWith("$SHARE_WEB_BASE/", ignoreCase = true) -> text.substring(SHARE_WEB_BASE.length + 1)
            text.startsWith("/") -> text.substring(1)
            else -> return null
        }
    val parts = path.split('/')
    if (parts.size != 2 || !parts[0].equals("t", ignoreCase = true)) return null
    return normalizeRoomCode(parts[1])
}
