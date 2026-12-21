package com.musicverse.shared.domain.lyrics.embedded

import com.musicverse.shared.domain.lyrics.LyricCandidate
import com.musicverse.shared.domain.lyrics.LyricOrigin
import com.musicverse.shared.domain.lyrics.LyricsResult
import com.musicverse.shared.domain.lyrics.toLyricsResult
import com.musicverse.shared.domain.track.Track

/**
 * Lirik yang dibawa berkas lagu LOKAL di tag-nya (lihat [EmbeddedLyrics]). Implementasi platform membuka berkas milik
 * [track] (Android: id MediaStore dari `local:<id>`) dan mengembalikan teks mentah, atau `null` bila lagu tidak punya
 * lirik, berkasnya tak bisa dibuka (izin dicabut, berkas dihapus), atau bukan lagu lokal. Boleh memblokir I/O: pemanggil
 * ([com.musicverse.shared.domain.lyrics.LyricsLoader]) tidak mengatur dispatcher, jadi implementasi memindahkannya
 * sendiri. Tidak boleh melempar kecuali pembatalan.
 */
fun interface EmbeddedLyricsSource {
    suspend fun read(track: Track): String?
}

/** Tanpa pembaca tag (bawaan; tes, dan platform yang belum punya). */
object NoEmbeddedLyrics : EmbeddedLyricsSource {
    override suspend fun read(track: Track): String? = null
}

private val STAMP = Regex("""\[\d{1,3}:\d{2}([.:]\d{1,3})?\]""")

/**
 * Teks mentah dari tag -> hasil lirik. Bertanda waktu (LRC / eLRC) = [LyricsResult.Synced], kalau tidak = [LyricsResult.Plain]
 * per baris. Durasi `null`: lirik di berkas dianggap pas dengan audionya (berkas yang sama). `null` bila teksnya kosong.
 */
fun embeddedLyricsResult(raw: String): LyricsResult? {
    if (raw.isBlank()) return null
    val synced = STAMP.containsMatchIn(raw)
    val result =
        toLyricsResult(
            LyricCandidate(
                trackName = "",
                artistName = "",
                durationSeconds = null,
                instrumental = false,
                plainLyrics = raw,
                syncedLyrics = if (synced) raw else null,
                origin = LyricOrigin.Embedded,
            ),
        )
    return when (result) {
        is LyricsResult.Synced ->
            result.copy(wordSynced = result.lines.any { it.words.isNotEmpty() })
        is LyricsResult.Plain -> result
        else -> null
    }
}
