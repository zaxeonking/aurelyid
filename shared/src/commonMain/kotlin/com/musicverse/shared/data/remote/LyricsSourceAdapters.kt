package com.musicverse.shared.data.remote

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.map
import com.musicverse.shared.data.dto.normalizeIsrc
import com.musicverse.shared.data.mapper.mapLyricsPlus
import com.musicverse.shared.data.mapper.toCandidate
import com.musicverse.shared.domain.lyrics.AttributedLines
import com.musicverse.shared.domain.lyrics.IsrcResolver
import com.musicverse.shared.domain.lyrics.LyricCandidate
import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.LyricRecordSource
import com.musicverse.shared.domain.lyrics.LyricsLookup
import com.musicverse.shared.domain.lyrics.WordLyricRemote
import com.musicverse.shared.domain.lyrics.WordQuery
import com.musicverse.shared.domain.lyrics.matchesTrack
import com.musicverse.shared.domain.track.Track

/**
 * Penyambung [LyricsApi] (9.4) ke port domain (17.4). Pencocokan judul/artis NetEase memakai [matchesTrack] dengan
 * artis utama, seperti `neteaseRecords` legacy.
 */
class LyricsApiRecordSource(
    private val api: LyricsApi,
) : LyricRecordSource {
    override suspend fun lrclib(lookup: LyricsLookup): AppResult<List<LyricCandidate>> =
        api.lrclibRecords(lookup.toQuery()).map { rows -> rows.map { it.toCandidate() } }

    override suspend fun netease(lookup: LyricsLookup): AppResult<List<LyricCandidate>> =
        api
            .neteaseRecords(lookup.title, lookup.primaryArtist) { song ->
                matchesTrack(song.name, song.artist, lookup.title, lookup.primaryArtist)
            }.map { rows -> rows.map { it.toCandidate() } }

    override suspend fun ovh(lookup: LyricsLookup): AppResult<List<LyricCandidate>> =
        api.ovhRecords(lookup.title, lookup.primaryArtist).map { rows -> rows.map { it.toCandidate() } }
}

private fun LyricsLookup.toQuery(): LyricsQuery =
    LyricsQuery(
        baseTitle = baseTitle,
        title = title,
        artists = artists,
        primaryArtist = primaryArtist,
        album = album,
        durationSeconds = durationSeconds,
    )

/**
 * Penyambung [WordLyricsApi] (9.5b) ke port domain: LyricsPlus dipetakan ke baris di sini; TTML diparse orkestrator.
 */
class WordLyricsApiRemote(
    private val api: WordLyricsApi,
    /** Provider dari daftar Mochy (SimpMusic, Kugou); `null` = tidak tersedia (hasil `Ok(null)`). */
    private val mochy: MochyLyricsApi? = null,
    /** Unison dan QQ Music; `null` = tidak tersedia. */
    private val extra: ExtraLyricsApi? = null,
    private val lrcRedApi: LrcRedApi? = null,
    private val captions: YoutubeCaptionsApi? = null,
) : WordLyricRemote {
    override suspend fun binimumTtml(query: WordQuery): AppResult<String?> = api.binimumTtml(query.toApi())

    override suspend fun lyricsPlus(query: WordQuery): AppResult<List<LyricLine>?> =
        api.lyricsPlusLines(query.toApi()).map { rows -> rows?.let { mapLyricsPlus(it) } }

    override suspend fun betterLyricsTtml(query: WordQuery): AppResult<String?> = api.betterLyricsTtml(query.toApi())

    override suspend fun simpMusic(query: WordQuery): AppResult<List<LyricLine>?> =
        mochy?.simpMusicLines(query.toApi()) ?: Outcome.Ok(null)

    override suspend fun kugou(query: WordQuery): AppResult<List<LyricLine>?> =
        mochy?.kugouLines(query.toApi()) ?: Outcome.Ok(null)

    override suspend fun unison(query: WordQuery): AppResult<AttributedLines?> =
        extra?.unisonLines(query.toApi()) ?: Outcome.Ok(null)

    override suspend fun lrcRed(query: WordQuery): AppResult<AttributedLines?> =
        lrcRedApi?.lines(query.toApi()) ?: Outcome.Ok(null)

    override suspend fun youtubeCaptions(
        videoId: String,
        auto: Boolean,
    ): AppResult<List<LyricLine>?> = captions?.lines(videoId, auto) ?: Outcome.Ok(null)

    override suspend fun qqMusic(query: WordQuery): AppResult<List<LyricLine>?> =
        extra?.qqMusicLines(query.toApi()) ?: Outcome.Ok(null)
}

private fun WordQuery.toApi(): WordLyricsQuery =
    WordLyricsQuery(
        title = title,
        artist = artist,
        album = album,
        isrc = isrc,
        durationSeconds = durationSeconds,
    )

/**
 * ISRC milik lagu bila valid (`resolveIsrc` bagian pertama). Pencarian lewat Deezer untuk lagu tanpa ISRC (`dz-<id>`,
 * `findDeezerTrackId` + `pickDeezerTrackId`) belum dibawa: itu Fase 18 (butuh `deezerMatch.ts`). Sementara, Binimum
 * hanya dicari per metadata bila ISRC tidak ada.
 */
class TrackIsrcResolver : IsrcResolver {
    override suspend fun resolve(track: Track): String? = normalizeIsrc(track.isrc)
}
