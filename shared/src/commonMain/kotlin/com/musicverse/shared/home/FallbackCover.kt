package com.musicverse.shared.home

/**
 * Sampul cadangan per teks (legacy `utils/fallbackCover.ts`): dipakai saat gambar jaringan kosong, gagal, atau belum
 * termuat. Warna ARGB (alfa penuh, D21-6); pemetaan ke `Color` Compose dikerjakan di `androidApp`.
 *
 * [shape] null = tanpa hiasan. Itu CERMIN legacy, bukan kelalaian: di TypeScript `(h >> 3) % 4` memakai `>>` bertanda
 * 32 bit, jadi untuk hash >= 2^31 hasilnya bisa negatif dan `SHAPES[negatif]` bernilai `undefined` (diverifikasi di
 * Node; contoh "Dewa 19", "Hindia"). Palet memakai `h % 8` tak bertanda dan tidak terpengaruh.
 */
data class FallbackCover(
    val from: Long,
    val to: Long,
    val shape: MoodShape?,
)

private val PALETTES: List<Pair<Long, Long>> =
    listOf(
        0xFF762F43L to 0xFF24121A,
        0xFFff9a3cL to 0xFF8a2f12L,
        0xFF4f7cffL to 0xFF10204fL,
        0xFFff4d6dL to 0xFF4a0f22L,
        0xFFe8c547L to 0xFF5c4a08L,
        0xFF9b5de5L to 0xFF2a0f4fL,
        0xFF00c2b8L to 0xFF063f3cL,
        0xFFf15bb5L to 0xFF4f0c37L,
    )

private val SHAPES = listOf(MoodShape.Rings, MoodShape.Bars, MoodShape.Sun, MoodShape.Dots)

fun fallbackCover(seed: String): FallbackCover {
    val h = hashOf(seed)
    val (from, to) = PALETTES[(h % PALETTES.size).toInt()]
    // `h >> 3` legacy: h dipaksa ke Int32 bertanda, geser aritmetika; sisa negatif = tanpa hiasan.
    val index = (h.toInt() shr 3) % SHAPES.size
    return FallbackCover(from, to, if (index < 0) null else SHAPES[index])
}
