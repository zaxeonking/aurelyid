package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.core.text.isJsWhitespace
import com.musicverse.shared.core.text.trimJs
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Aturan waktu lirik berwaktu (bagian murni `hooks/useLyricTiming.ts` dan `utils/lyricOffset.ts`): pemilihan versi,
 * mode exact/scaled/estimated, penyelarasan manual, dan baris aktif. Semuanya FUNGSI atas posisi audio: tanpa status
 * tersembunyi, jadi seek, jeda, dan ganti lagu tidak bisa meninggalkan sisa (lirik selalu turunan posisi + data).
 * Penyampling per frame, `useSyncExternalStore`, dan penyimpanan offset ada di lapisan pemakai (irisan berikutnya).
 */

/** Baris disorot sedikit lebih awal: posisi audio mendahului suara yang terdengar (latensi keluaran, apalagi Bluetooth). */
const val LEAD_S: Double = 0.45

/** Selisih durasi (detik) lirik vs audio: sampai batas ini waktu lirik dipakai apa adanya. */
const val TIMING_EXACT_S: Double = 2.0
/**
 * Selisih kecil (di atas [TIMING_EXACT_S] sampai batas ini) umumnya versi lain dengan awal/akhir bergeser, bukan tempo
 * berbeda: waktu lirik dipakai apa adanya supaya tidak meregang dan makin melenceng di tengah lagu. Penyelarasan
 * manual per lagu tetap bisa menutup sisa geseran tetap itu.
 */
const val SCALE_MIN_DIFF_S: Double = 8.0
const val SCALE_MIN: Double = 0.8
const val SCALE_MAX: Double = 1.25

/** [Exact] waktu apa adanya, [Scaled] diskalakan rasio durasi, [Estimated] waktu per baris tak dipercaya (dibagi menurut panjang teks). */
enum class TimingMode { Exact, Scaled, Estimated }

/** Satu versi lirik berwaktu; [duration] detik, `null` bila sumber tak memberi tahu (`SyncedVersion`). */
data class LyricVersion(
    val lines: List<LyricLine>,
    val duration: Double?,
)

/** Hasil [timingFor]: [mode] dan [ratio] (durasi audio / durasi lirik; 1 bila tak diketahui). */
data class LyricTiming(
    val mode: TimingMode,
    val ratio: Double,
)

private fun Double?.usableDuration(): Boolean = this != null && isFinite() && this > 0.0

/**
 * Padanan penentuan mode di `useLyricTiming`. "Diketahui" = durasi audio valid (>0, hingga) DAN durasi lirik ada
 * (legacy tidak memeriksa durasi lirik selain `null`; 0 menghasilkan rasio tak hingga dan mode [TimingMode.Estimated]).
 */
fun timingFor(
    audioDuration: Double?,
    lyricsDuration: Double?,
): LyricTiming {
    val known = audioDuration.usableDuration() && lyricsDuration != null
    if (!known) return LyricTiming(TimingMode.Exact, 1.0)
    val diff = abs(lyricsDuration!! - audioDuration!!)
    val ratio = audioDuration / lyricsDuration
    val mode =
        when {
            diff <= SCALE_MIN_DIFF_S -> TimingMode.Exact
            ratio in SCALE_MIN..SCALE_MAX -> TimingMode.Scaled
            else -> TimingMode.Estimated
        }
    return LyricTiming(mode, ratio)
}

/** Posisi audio ([position], detik) dalam waktu lirik: dibagi rasio hanya pada mode [TimingMode.Scaled]. */
fun lyricTime(
    position: Double,
    timing: LyricTiming,
): Double = if (timing.mode == TimingMode.Scaled) position / timing.ratio else position

/**
 * Pilih versi yang durasinya paling dekat dengan audio. Dilakukan SATU KALI saat durasi audio diketahui lalu dikunci
 * oleh pemanggil (ganti versi di tengah lagu membuat lirik loncat). Versi alternatif menang hanya bila lebih dekat
 * minimal [TIMING_EXACT_S] dari versi utama; durasi `null` = jarak tak hingga (jadi dua-duanya `null` memilih alternatif).
 * Tanpa alternatif atau durasi audio belum valid: `null` (pemanggil tetap di [primary]).
 */
fun pickVersion(
    primary: LyricVersion,
    alternatives: List<LyricVersion>,
    audioDuration: Double?,
): LyricVersion? {
    if (alternatives.isEmpty() || !audioDuration.usableDuration()) return null
    val audio = audioDuration!!

    fun gap(v: LyricVersion): Double = if (v.duration == null) Double.POSITIVE_INFINITY else abs(v.duration - audio)
    val best = alternatives.reduce { a, b -> if (gap(b) < gap(a)) b else a }
    return if (gap(best) <= gap(primary) - TIMING_EXACT_S) best else primary
}

/** Durasi audio yang lebih pendek dari posisi sekarang (+ batas ini) pasti basi/salah: tidak dipakai. */
private const val DURATION_STALE_SLACK_S = 2.0

/** Lirik yang baris terakhirnya mulai sebelum sebagian kecil lagu ini dianggap berwaktu rusak (satuan salah, dsb). */
private const val LYRIC_SPAN_MIN_FRACTION = 0.25

/** Di bawah durasi ini rasio rentang lirik tidak diperiksa (lagu pendek / klip). */
private const val LYRIC_SPAN_CHECK_MIN_AUDIO_S = 60.0

/** Baris terakhir yang mulai lebih dari ini setelah lagu usai = lirik lagu/versi lain atau satuan waktu salah. */
private const val LYRIC_SPAN_MAX_OVERRUN_S = 30.0

/**
 * Durasi audio yang boleh dipercaya untuk menebak baris aktif. `null` bila tidak valid (NaN, <= 0) atau lebih pendek
 * dari posisi yang sedang diputar: pada kasus itu progres (posisi / durasi) melebihi 100% dan baris aktif langsung
 * loncat ke baris TERAKHIR dan tersangkut di sana. Lebih baik tanpa tebakan (-1) daripada tebakan yang pasti salah.
 */
fun sanitizeAudioDuration(
    duration: Double?,
    position: Double,
): Double? {
    if (!duration.usableDuration()) return null
    if (position.isFinite() && position > duration!! + DURATION_STALE_SLACK_S) return null
    return duration
}

/**
 * Apakah rentang waktu baris-baris lirik masuk akal untuk lagu sepanjang [audioDuration]? Sumber yang satuan waktunya
 * salah (detik dibaca milidetik, dsb) menghasilkan baris yang semuanya menumpuk di beberapa detik pertama; `findActiveLine`
 * lalu mengembalikan baris terakhir sejak detik pertama. Tanpa durasi valid (atau lagu pendek) selalu `true`.
 * [ratio] = rasio mode [TimingMode.Scaled] (1 untuk mode lain).
 */
fun lyricSpanFitsAudio(
    lines: List<LyricLine>,
    audioDuration: Double?,
    ratio: Double = 1.0,
): Boolean {
    if (!audioDuration.usableDuration() || audioDuration!! < LYRIC_SPAN_CHECK_MIN_AUDIO_S) return true
    val filled = lines.filter { it.text.trimJs().isNotEmpty() }
    if (filled.size < 3) return true
    val scale = if (ratio.isFinite() && ratio > 0.0) ratio else 1.0
    val first = filled.first().time * scale
    val last = filled.last().time * scale
    if (first > audioDuration) return false
    if (last < audioDuration * LYRIC_SPAN_MIN_FRACTION) return false
    return last <= audioDuration + LYRIC_SPAN_MAX_OVERRUN_S
}

/** Bobot waktu satu baris: lebih panjang = lebih lama. Kana/kanji/Hangul memuat lebih banyak bunyi per huruf. */
internal fun lineWeight(text: String): Double {
    var w = 0.0
    val s = text.trimJs()
    var i = 0
    while (i < s.length) {
        val ch = s[i]
        // Legacy mengiterasi code point: pasangan surrogate dihitung SATU huruf biasa (di luar rentang aksara).
        val pair = ch.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()
        val script = !pair && (ch in '\u3040'..'\u30ff' || ch in '\u3400'..'\u9fff' || ch in '\uac00'..'\ud7af')
        w +=
            when {
                script -> 1.8
                !pair && ch.isJsWhitespace() -> 0.3
                else -> 1.0
            }
        i += if (pair) 2 else 1
    }
    return max(6.0, w)
}

/**
 * Padanan `estimateActive`: baris aktif menurut PROGRES lagu bila tak ada waktu per baris. Waktu tiap baris sebanding
 * dengan panjangnya; intro ~6% dan outro ~8% lagu dilewati. [texts] = teks semua baris (kosong dilewati, tetap
 * dihitung indeksnya). -1 bila durasi tak valid atau semua baris kosong.
 */
fun estimateActive(
    texts: List<String>,
    position: Double,
    duration: Double?,
): Int {
    val total = sanitizeAudioDuration(duration, position) ?: return -1
    val filled = texts.indices.filter { texts[it].trimJs().isNotEmpty() }
    if (filled.isEmpty()) return -1
    val progress = min(1.0, max(0.0, (position / total - 0.06) / 0.86))
    val weights = filled.map { lineWeight(texts[it]) }
    val target = progress * weights.sum()
    var acc = 0.0
    for (k in filled.indices) {
        acc += weights[k]
        if (target < acc) return filled[k]
    }
    return filled.last()
}

/**
 * Baris aktif pada [position] (detik, posisi audio): [estimateActive] pada mode [TimingMode.Estimated], selain itu
 * [findActiveLine] pada waktu lirik + [offset] + [LEAD_S]. -1 = belum ada baris aktif.
 */
fun activeLineIndex(
    lines: List<LyricLine>,
    timing: LyricTiming,
    position: Double,
    offset: Double,
    audioDuration: Double?,
): Int =
    if (timing.mode == TimingMode.Estimated) {
        estimateActive(lines.map { it.text }, position, audioDuration)
    } else {
        findActiveLine(lines, lyricTime(position, timing) + offset + LEAD_S)
    }

/** Penyelarasan waktu lirik per lagu (`utils/lyricOffset.ts`); detik, positif = lirik maju. */
object LyricOffset {
    const val STEP_S: Double = 0.2
    const val MAX_S: Double = 30.0

    /** Kunci penyimpanan sama dengan legacy (`musicverse:lyricsOffset:<judul|artis>`), supaya penyelarasan lama terbaca. */
    fun storageKey(trackKey: String?): String? = if (trackKey.isNullOrEmpty()) null else "musicverse:lyricsOffset:${trackKey.lowercase()}"

    /** Dibulatkan 0,1 (setengah ke atas seperti `Math.round`), dibatasi +-[MAX_S]. Nilai tak hingga/NaN = 0. */
    fun clamp(value: Double): Double {
        if (!value.isFinite()) return 0.0
        val rounded = floor(value * 10 + 0.5) / 10
        return max(-MAX_S, min(MAX_S, rounded))
    }
}
