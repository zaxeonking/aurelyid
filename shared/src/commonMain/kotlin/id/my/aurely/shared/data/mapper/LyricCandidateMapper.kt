package id.my.aurely.shared.data.mapper

import id.my.aurely.shared.data.dto.LyricsRecordDto
import id.my.aurely.shared.data.dto.LyricsSource
import id.my.aurely.shared.domain.lyrics.LyricCandidate
import id.my.aurely.shared.domain.lyrics.LyricOrigin

/** Rekaman mentah sumber lama -> kandidat domain (domain tidak mengimpor DTO, D17-12). */
fun LyricsRecordDto.toCandidate(): LyricCandidate =
    LyricCandidate(
        trackName = trackName,
        artistName = artistName,
        durationSeconds = durationSeconds,
        instrumental = instrumental,
        plainLyrics = plainLyrics,
        syncedLyrics = syncedLyrics,
        origin =
            when (source) {
                LyricsSource.Lrclib -> LyricOrigin.Lrclib
                LyricsSource.Netease -> LyricOrigin.Netease
                LyricsSource.Ovh -> LyricOrigin.Ovh
            },
    )
