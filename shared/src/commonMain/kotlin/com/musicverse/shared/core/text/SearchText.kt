package com.musicverse.shared.core.text

/**
 * Padanan `normalizeSearchText` legacy (`utils/trackSearch.ts`): NFD, buang tanda gabung U+0300..U+036F (é -> e),
 * huruf kecil, deretan spasi JS jadi satu spasi, lalu pangkas. Urutan langkah sama dengan legacy.
 *
 * Dipakai sebagai KUNCI pembanding (judul lagu, nama artis/album), bukan untuk tampilan.
 */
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
