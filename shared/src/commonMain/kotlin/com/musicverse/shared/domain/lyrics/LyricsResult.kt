package com.musicverse.shared.domain.lyrics

/**
 * Asal lirik (`LyricsResult.source` / `LrclibRecord.source` di `lyricsApi.ts`): sumber lama ([Lrclib], [Netease],
 * [Ovh], [YtMusic]) atau provider per kata ([LyricsPlus], [BetterLyrics], [SimpMusic], [Kugou]). [Embedded] = tag di
 * berkas lagu lokal sendiri; bukan sumber daring, jadi tidak ada di [LyricSourceOrder.Default] dan tidak bisa dimatikan.
 */
enum class LyricOrigin { Lrclib, Netease, Ovh, YtMusic, LyricsPlus, BetterLyrics, SimpMusic, Kugou, Unison, QqMusic, LrcRed, YtSubtitle, YtAutoCaption, Embedded }

/** Kredit bertaut yang diwajibkan sumbernya (Unison: halaman lagu + pengirim; lrc.red: halaman lagu). */
data class LyricAttribution(
    val songUrl: String?,
    val submitterName: String? = null,
    val submitterUrl: String? = null,
)

/**
 * `true` untuk lirik simpanan dari sumber yang mewajibkan kredit tetapi disimpan tanpa kreditnya (versi aplikasi lama).
 * Entri seperti ini tidak boleh ditampilkan; cari ulang.
 */
fun LyricsResult.lacksRequiredCredit(): Boolean =
    this is LyricsResult.Synced && attribution == null && (source == LyricOrigin.Unison || source == LyricOrigin.LrcRed)

/** Hasil yang boleh disimpan di cache dan berkas offline (`storable` / `isStorable`): selain "tidak ditemukan". */
fun LyricsResult.isStorable(): Boolean = this !is LyricsResult.None

/**
 * Hasil pencarian lirik (`LyricsResult` legacy). Galat TIDAK ada di sini: pemanggil menerima `AppResult` (legacy
 * melempar `LyricsError`).
 */
sealed interface LyricsResult {
    /**
     * Lirik bertanda waktu. [duration] = durasi lagu pada data lirik (detik) untuk mendeteksi versi audio yang berbeda;
     * `null` = anggap cocok dengan audio. [alternatives] = versi lain dengan durasi mirip (pemutar memilih ulang dengan
     * `pickVersion`). [wordSynced] `true` = ada waktu kata ASLI (karaoke tepat), bukan perkiraan.
     */
    data class Synced(
        val lines: List<LyricLine>,
        val duration: Double?,
        val alternatives: List<LyricVersion>,
        val source: LyricOrigin?,
        val wordSynced: Boolean = false,
        val attribution: LyricAttribution? = null,
    ) : LyricsResult

    /** Lirik biasa tanpa waktu. */
    data class Plain(
        val lines: List<String>,
        val duration: Double?,
        val source: LyricOrigin?,
    ) : LyricsResult

    /** Sumber menandai lagu instrumental. */
    data object Instrumental : LyricsResult

    /** Tidak ditemukan (BUKAN galat: semua sumber menjawab dan tidak punya lirik). */
    data object None : LyricsResult
}
