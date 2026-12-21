package com.musicverse.shared.playerui

import com.musicverse.shared.domain.lyrics.LyricAttribution
import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.LyricOffset
import com.musicverse.shared.domain.lyrics.LyricOrigin
import com.musicverse.shared.domain.lyrics.LyricTiming
import com.musicverse.shared.domain.lyrics.TimingMode
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

/*
 * Layar lirik (PAR-LYR-*), port `LyricsPanel.tsx`. Sorotan dan waktu sudah di `domain/lyrics` (Fase 17); di sini
 * keputusan tampilan yang bisa dites: keadaan baris, jangkar gulir, sisi duet, label penyelarasan, tahan-untuk-selaraskan,
 * loncat ke baris, rentang isi karaoke, dan teks catatan/kredit.
 */

/** Baris isi terlama dianggap sepanjang ini bila baris berikutnya jauh (jeda instrumental). */
const val LYRIC_FILL_MAX_S: Double = 7.0

/** Tahan baris = "baris ini yang sedang dinyanyikan": dikurangi waktu tahan (0,45) + reaksi. */
const val LYRIC_CALIBRATE_LAG_S: Double = 0.75

enum class LyricRowState { Active, Past, Next }

/** Vokal latar menempel pada baris induknya (baris utama sebelumnya): ia ikut menyala dan jadi jangkar gulir. */
fun lyricParentIndex(
    lines: List<LyricLine>,
    active: Int,
): Int {
    if (active < 0 || active >= lines.size || !lines[active].background) return -1
    for (i in active - 1 downTo 0) if (!lines[i].background) return i
    return -1
}

fun lyricAnchorIndex(
    lines: List<LyricLine>,
    active: Int,
): Int {
    val parent = lyricParentIndex(lines, active)
    return if (parent >= 0) parent else active
}

fun lyricRowState(
    index: Int,
    active: Int,
    parent: Int,
): LyricRowState =
    when {
        index == active || index == parent -> LyricRowState.Active
        index < active -> LyricRowState.Past
        else -> LyricRowState.Next
    }

enum class LyricSide { Center, Left, Right }

/** Duet: bila >= 2 penyanyi berbeda, penyanyi pertama rata kiri dan yang lain rata kanan; selain itu tengah. */
fun lyricSides(lines: List<LyricLine>): List<LyricSide> {
    // Baris tanpa tanda penyanyi dihitung sebagai suara utama (aturan Mochy).
    val lead = lines.filter { !it.background }.map { it.agent ?: "v1" }
    if (lead.distinct().size < 2) return lines.map { LyricSide.Center }
    val main = lead.first()
    return lines.map { if ((it.agent ?: "v1") != main) LyricSide.Right else LyricSide.Left }
}

/** Isi karaoke: [start]..[end] (waktu lirik) hanya untuk baris aktif/induknya yang bertanda waktu. */
data class LyricFillSpan(
    val start: Double,
    val end: Double,
)

fun lyricFillSpan(
    lines: List<LyricLine>,
    index: Int,
): LyricFillSpan {
    val start = lines[index].time
    return LyricFillSpan(start, lines.getOrNull(index + 1)?.time ?: (start + LYRIC_FILL_MAX_S))
}

/** Sapuan per kata hanya bila ada waktu kata ASLI dan waktu lirik persis cocok dengan audio (tidak menebak). */
fun lyricSweepAllowed(
    line: LyricLine,
    timing: LyricTiming,
): Boolean = timing.mode == TimingMode.Exact && line.words.isNotEmpty() && line.text.isNotEmpty()

fun lyricRomanSweepAllowed(
    line: LyricLine,
    timing: LyricTiming,
): Boolean = timing.mode == TimingMode.Exact && line.transliterationWords.isNotEmpty() && !line.transliteration.isNullOrEmpty()

/** Label penyelarasan: nol = "Pas"; selain itu tanda + detik satu desimal. */
data class OffsetLabel(
    val zero: Boolean,
    val positive: Boolean,
    val tenths: Int,
)

fun offsetLabel(offset: Double): OffsetLabel {
    val tenths = floor(abs(offset) * 10 + 0.5).toInt()
    return OffsetLabel(zero = tenths == 0, positive = offset > 0, tenths = tenths)
}

/** Teks "1,5" (koma desimal Indonesia) dari persepuluhan. */
fun tenthsText(tenths: Int): String = "${tenths / 10},${tenths % 10}"

fun nudgeOffset(
    offset: Double,
    deltaSteps: Int,
): Double = LyricOffset.clamp(offset + deltaSteps * LyricOffset.STEP_S)

/** Tahan baris: null pada mode perkiraan (tak ada waktu baris yang bisa dipercaya) atau baris tanpa waktu. */
fun calibratedOffset(
    timing: LyricTiming,
    lineTime: Double?,
    currentLyricTime: Double,
): Double? {
    if (timing.mode == TimingMode.Estimated || lineTime == null) return null
    return LyricOffset.clamp(lineTime + LYRIC_CALIBRATE_LAG_S - currentLyricTime)
}

/** Ketuk baris = loncat; waktu lirik dikembalikan ke waktu audio. Null bila tak bisa di-seek atau mode perkiraan. */
fun lyricSeekSeconds(
    lineTime: Double,
    offset: Double,
    timing: LyricTiming,
    seekable: Boolean,
): Double? {
    if (!seekable || timing.mode == TimingMode.Estimated) return null
    return max(0.0, (lineTime - offset) * (if (timing.mode == TimingMode.Scaled) timing.ratio else 1.0))
}

/** Catatan di atas daftar. */
sealed interface LyricHeader {
    /** Mode perkiraan: hanya catatan (tanpa kontrol selaras). */
    data class Estimated(
        val audioSeconds: Int,
        val lyricSeconds: Int,
    ) : LyricHeader

    data class Scaled(
        val showControls: Boolean = true,
    ) : LyricHeader

    data object Hint : LyricHeader

    /** Lirik biasa tanpa waktu. */
    data object PlainEstimate : LyricHeader
}

private fun Double?.roundedSeconds(): Int = if (this == null || !isFinite()) 0 else floor(this + 0.5).toInt()

fun lyricHeader(
    timing: LyricTiming,
    audioDuration: Double?,
    lyricsDuration: Double?,
): LyricHeader =
    when (timing.mode) {
        TimingMode.Estimated -> LyricHeader.Estimated(audioDuration.roundedSeconds(), lyricsDuration.roundedSeconds())
        TimingMode.Scaled -> LyricHeader.Scaled()
        TimingMode.Exact -> LyricHeader.Hint
    }

/** Kontrol selaras tampil kecuali pada mode perkiraan. */
fun showOffsetControls(timing: LyricTiming): Boolean = timing.mode != TimingMode.Estimated

/** Kredit di ujung daftar: null = teks bawaan "LRCLIB / NetEase" (hasil cache lama tanpa sumber). */
data class LyricCredit(
    val origin: LyricOrigin,
    val perWord: Boolean,
    val attribution: LyricAttribution? = null,
)

fun lyricCredit(
    origin: LyricOrigin?,
    wordSynced: Boolean,
    attribution: LyricAttribution? = null,
): LyricCredit? = origin?.let { LyricCredit(it, wordSynced, attribution) }

/** Teks yang dipakai baris: baris kosong tampil "♪". */
fun lyricDisplayText(text: String): String = text.ifEmpty { "♪" }

/** Pita sumber di sudut: ada pilihan tersimpan = aksen. */
fun sourceChipHighlighted(pinned: Boolean): Boolean = pinned
