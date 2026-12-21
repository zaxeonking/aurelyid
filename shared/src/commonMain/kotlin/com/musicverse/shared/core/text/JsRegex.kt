package com.musicverse.shared.core.text

/**
 * Potongan pola regex yang meniru arti JavaScript (tanpa flag `u`), karena `\s`, `.`, `\b`, dan `$` di
 * Java/ICU (Android) TIDAK sama: `\s` hanya ASCII, `.` juga mengecualikan U+0085, `\b` dan `\w` sadar Unicode
 * di Android, dan `$` cocok sebelum pemisah baris terakhir. Dipakai di tempat legacy memakai regex yang hasilnya
 * memengaruhi pencocokan lagu (`cleanTitle`, `primaryArtist`, `stripArtistPrefix`).
 */

/** Isi kelas karakter spasi `\s` JS (WhiteSpace + LineTerminator), tanpa kurung siku. */
internal const val JS_WS_BODY =
    "\\t\\n\\u000B\\u000C\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

/** Padanan `\s` JS. */
internal const val JS_SPACE = "[$JS_WS_BODY]"

/** Padanan `.` JS (tanpa flag `s`): semua kecuali LF, CR, U+2028, U+2029. */
internal const val JS_ANY = "[^\\n\\r\\u2028\\u2029]"

/** Padanan `\b` JS: batas antara karakter kata ASCII `[A-Za-z0-9_]` dan yang bukan. */
internal const val JS_WORD_BOUNDARY =
    "(?:(?<=[A-Za-z0-9_])(?![A-Za-z0-9_])|(?<![A-Za-z0-9_])(?=[A-Za-z0-9_]))"

/** Padanan `$` JS tanpa flag `m`: hanya akhir teks (bukan sebelum pemisah baris terakhir seperti Java). */
internal const val JS_END = "(?![\\s\\S])"
