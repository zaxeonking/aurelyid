package com.musicverse.shared.domain.lyrics

/**
 * Satu kata (atau suku kata) bertanda waktu, detik dari awal lagu (`LyricWord` di `utils/lrc.ts`).
 * [text] membawa spasi aslinya (mis. `"kata "`), jadi menggabungkan [text] semua kata mengembalikan barisnya.
 */
data class LyricWord(
    val time: Double,
    val end: Double,
    val text: String,
)

/**
 * Satu baris lirik bertanda waktu, detik dari awal lagu (`LyricLine` di `utils/lrc.ts`).
 *
 * Beda dari legacy: tipe ini tidak berubah (legacy `finalizeLines` memutasi objeknya); [finalizeLines] mengembalikan
 * salinan. Field opsional legacy (`undefined`) menjadi `null` atau daftar kosong; legacy sendiri memperlakukan
 * `words` kosong sama dengan tidak ada (`line.words && line.words.length > 0`).
 *
 * @property end waktu selesai baris. Diisi sumber, atau [finalizeLines] dari kata terakhir / baris berikutnya.
 * @property words waktu per kata ASLI dari sumber (eLRC / TTML / LyricsPlus). Kosong = LRC biasa.
 * @property agent penyanyi (mis. `"v1"`, `"v2"`) untuk duet; `null` = satu penyanyi.
 * @property background vokal latar: tampil lebih kecil dan redup.
 * @property translation terjemahan baris dari server.
 * @property transliteration romanisasi baris dari server.
 * @property transliterationWords romanisasi PER KATA dengan waktu (hanya dari server).
 */
data class LyricLine(
    val time: Double,
    val text: String,
    val end: Double? = null,
    val words: List<LyricWord> = emptyList(),
    val agent: String? = null,
    val background: Boolean = false,
    val translation: String? = null,
    val transliteration: String? = null,
    val transliterationWords: List<LyricWord> = emptyList(),
) {
    /** Apakah baris punya waktu kata ASLI dari sumber (`hasRealWordTiming`). */
    val hasRealWordTiming: Boolean get() = words.isNotEmpty()
}

/** Batas bawah panjang kata tanpa akhir dan tanpa kata/baris berikutnya (detik), seperti legacy. */
private const val DEFAULT_WORD_SPAN_S = 0.5

/**
 * Padanan `finalizeLines`: baris berakhir di kata terakhirnya (bila ada) atau di awal baris berikutnya; kata tanpa
 * akhir (`end <= time`) berakhir di awal kata berikutnya, atau di awal baris berikutnya untuk kata terakhir, atau
 * [DEFAULT_WORD_SPAN_S] setelah mulainya bila tak ada yang valid. `end` yang sudah diisi sumber tidak ditimpa.
 * Mengembalikan daftar baru; [lines] tidak diubah.
 */
fun finalizeLines(lines: List<LyricLine>): List<LyricLine> =
    lines.mapIndexed { i, line ->
        val nextTime = lines.getOrNull(i + 1)?.time
        if (line.words.isNotEmpty()) {
            val fixed =
                line.words.mapIndexed { w, word ->
                    if (word.end > word.time) {
                        word
                    } else {
                        val following = line.words.getOrNull(w + 1)?.time ?: nextTime
                        val end = if (following != null && following > word.time) following else word.time + DEFAULT_WORD_SPAN_S
                        word.copy(end = end)
                    }
                }
            line.copy(words = fixed, end = line.end ?: fixed.last().end)
        } else if (line.end == null && nextTime != null && nextTime > line.time) {
            line.copy(end = nextTime)
        } else {
            line
        }
    }

/**
 * Padanan `findActiveLine`: indeks baris terakhir yang waktunya <= [time]; -1 bila belum sampai baris pertama.
 * [lines] harus terurut menurut waktu (hasil parser selalu begitu).
 */
fun findActiveLine(
    lines: List<LyricLine>,
    time: Double,
): Int {
    var low = 0
    var high = lines.size - 1
    var found = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].time <= time) {
            found = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return found
}
