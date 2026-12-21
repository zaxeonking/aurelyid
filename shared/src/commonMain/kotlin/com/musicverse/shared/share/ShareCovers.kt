package com.musicverse.shared.share

/**
 * Sampul untuk kipas pratinjau bagikan (tengah, kiri, kanan): sampai [max] alamat https BERBEDA urut dari lagu
 * pertama. Playlist yang hanya punya 1-2 sampul unik (album: semua lagunya satu sampul) tidak lagi meninggalkan
 * sampul samping kosong (gradien + not); sampul yang ada diulang berurutan, mis. [A] -> [A, A, A], [A, B] -> [A, B, A].
 * Tanpa satu pun sampul sah = daftar kosong (UI memakai gradien cadangan).
 */
fun fanCovers(
    urls: List<String?>,
    max: Int = 3,
): List<String> {
    val unique =
        urls
            .mapNotNull { u -> u?.trim()?.takeIf { it.startsWith("https://") } }
            .distinct()
            .take(max)
    if (unique.isEmpty()) return unique
    return List(max) { unique[it % unique.size] }
}
