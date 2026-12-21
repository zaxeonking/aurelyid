package com.musicverse.shared.share

/** Alamat web tautan bagikan (situs MusicVerse di Vercel). Halaman `/p/<kode>` = rencana web, bukan tugas aplikasi ini. */
const val SHARE_WEB_BASE: String = "https://aurely.my.id"

/**
 * Mode bagikan. Awalan huruf pertama kode menentukan DATABASE mana yang ditanya penerima, jadi penerima tidak perlu
 * mencoba dua database dan tidak perlu login untuk membuka tautan dari mode mana pun.
 */
enum class ShareMode(
    val prefix: Char,
) {
    /** Database tanpa akun. */
    Anonymous('a'),

    /** Database akun (Firestore, tertaut ke akun Google: permanen dan bisa dikelola dari perangkat mana pun). */
    Account('u'),
    ;

    companion object {
        fun fromCode(code: String): ShareMode? = entries.firstOrNull { it.prefix == code.firstOrNull() }
    }
}

/** Panjang kode: 1 huruf awalan + 9 karakter acak. Harus sama dengan SQL (`share_new_code`). */
const val SHARE_CODE_LENGTH: Int = 10

/** 31 karakter tanpa i, l, o, 0, 1 (mudah tertukar). Harus sama dengan SQL. */
private const val CODE_ALPHABET = "23456789abcdefghjkmnpqrstuvwxyz"

/**
 * Kode baru untuk [mode]: awalan + 9 karakter acak dari alfabet di atas. [random] harus yang kuat (SecureRandom di
 * Android) karena kode = kunci baca tautan. Dipakai backend yang kodenya dibuat di perangkat (Firestore); backend SQL
 * membuat kode sendiri di server (`share_new_code`).
 */
fun newShareCode(
    mode: ShareMode,
    random: kotlin.random.Random,
): String = buildString(SHARE_CODE_LENGTH) {
    append(mode.prefix)
    repeat(SHARE_CODE_LENGTH - 1) { append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)]) }
}

fun isValidShareCode(code: String): Boolean =
    code.length == SHARE_CODE_LENGTH && ShareMode.fromCode(code) != null && code.drop(1).all { it in CODE_ALPHABET }

fun shareWebUrl(code: String): String = "$SHARE_WEB_BASE/p/$code"

fun shareAppLink(code: String): String = "aurely://p/$code"

/**
 * Kode dari tautan bagikan: `https://aurely.my.id/p/<kode>`, `musicverse://p/<kode>`, atau `/p/<kode>`.
 * Query, fragmen, dan garis miring penutup diabaikan; huruf besar diterima (kode selalu huruf kecil). Null bila bukan
 * tautan bagikan yang sah (host lain ditolak).
 */
fun parseShareLink(raw: String): String? {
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
    if (parts.size != 2 || !parts[0].equals("p", ignoreCase = true)) return null
    val code = parts[1].lowercase()
    return code.takeIf { isValidShareCode(it) }
}
