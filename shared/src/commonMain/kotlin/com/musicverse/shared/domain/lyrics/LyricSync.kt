package com.musicverse.shared.domain.lyrics

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow

/**
 * Satu keadaan sorotan lirik (`useLyricTiming`): [version] yang dipakai (dikunci), [timing] (mode + rasio) dan
 * [activeLine] (-1 = belum ada). Semuanya turunan posisi audio, durasi audio, dan penyelarasan: tanpa status
 * tersembunyi selain kunci versi.
 */
data class LyricFrame(
    val version: LyricVersion,
    val timing: LyricTiming,
    val activeLine: Int,
)

/**
 * Menurunkan [LyricFrame] dari aliran posisi/durasi/penyelarasan. Versi dipilih SATU KALI ketika durasi audio sudah
 * valid lalu dikunci (ganti versi di tengah lagu membuat lirik loncat); aliran baru untuk hasil baru = kunci baru.
 * Hanya mengeluarkan nilai bila baris aktif, versi, atau mode/rasio berubah, jadi pemanggil boleh memasok posisi
 * sesering apa pun (per frame) tanpa membanjiri UI. Penyampling frame (`requestAnimationFrame` legacy) = tugas
 * pemasok posisi di lapisan pemutar; legacy membedakan jam langsung vs `timeupdate`, di sini cukup satu aliran.
 *
 * [position] dan [audioDuration] dalam detik; [offset] penyelarasan manual (positif = lirik maju, lihat [LyricOffset]).
 */
fun lyricSyncFlow(
    result: LyricsResult.Synced,
    position: Flow<Double>,
    audioDuration: Flow<Double?>,
    offset: Flow<Double>,
): Flow<LyricFrame> {
    val primary = LyricVersion(result.lines, result.duration)
    return flow {
        var picked: LyricVersion? = null
        var last: LyricFrame? = null
        combine(position, audioDuration, offset) { p, d, o -> Triple(p, d, o) }.collect { (p, rawDuration, o) ->
            // Durasi yang lebih pendek dari posisi (basi / salah) dibuang: jika dipakai, progres > 100% dan baris aktif
            // langsung loncat ke baris terakhir lalu tersangkut di sana.
            val d = sanitizeAudioDuration(rawDuration, p)
            if (picked == null) picked = pickVersion(primary, result.alternatives, d)
            // Waktu rusak (semua nol / berdempetan) membuat baris aktif langsung loncat ke akhir: cari versi lain dulu.
            val chosen = picked ?: primary
            val version = chosen.takeIf { hasUsableTimes(it.lines) } ?: result.alternatives.firstOrNull { hasUsableTimes(it.lines) } ?: chosen
            var timing = if (hasUsableTimes(version.lines)) timingFor(d, version.duration) else LyricTiming(TimingMode.Estimated, 1.0)
            // Waktu yang rentangnya tidak cocok dengan lagu (satuan salah, lirik versi lain) tidak dipercaya: tebak dari progres.
            if (timing.mode != TimingMode.Estimated && !lyricSpanFitsAudio(version.lines, d, if (timing.mode == TimingMode.Scaled) timing.ratio else 1.0)) {
                timing = LyricTiming(TimingMode.Estimated, 1.0)
            }
            val frame = LyricFrame(version, timing, activeLineIndex(version.lines, timing, p, o, d))
            val before = last
            val changed =
                before == null || before.version !== frame.version || before.timing != frame.timing ||
                    before.activeLine != frame.activeLine
            if (changed) {
                last = frame
                emit(frame)
            }
        }
    }
}

/** false bila stempel waktunya tidak masuk akal: rata-rata < 0,5 detik per baris, atau lebih dari separuh baris berwaktu sama. */
internal fun hasUsableTimes(lines: List<LyricLine>): Boolean {
    if (lines.size < 5) return true
    if (lines.last().time - lines.first().time < lines.size * 0.5) return false
    return lines.groupingBy { it.time }.eachCount().values.max() <= lines.size / 2
}
