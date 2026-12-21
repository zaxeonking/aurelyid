package com.musicverse.shared.data.remote

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.lyrics.YtMusicLyricsHit
import com.musicverse.shared.domain.lyrics.YtMusicLyricsSource
import com.musicverse.shared.domain.lyrics.YtVideoHit
import com.musicverse.shared.domain.source.ManualPinLookup
import com.musicverse.shared.domain.source.toWanted
import com.musicverse.shared.domain.track.Track
import kotlin.coroutines.cancellation.CancellationException

/**
 * Lirik YouTube Music (`plugins/ytLyrics.ts` `fetchYtMusicLyrics`), disambung ke [YoutubeApi] (9.5c):
 *  1. video: pilihan manual pengguna bila berasal dari YouTube Music/YouTube ([PIN_PLUGIN_IDS]), kalau tidak hasil
 *     pencarian "Songs" `searchQuery` yang dipilih `pick` (pencocokan judul/artis/durasi ada di `LyricsFetcher`);
 *  2. `next` -> `browseId` tab lirik;
 *  3. `browse` -> lirik bertanda waktu (LRC) dan biasa.
 *
 * TIDAK PERNAH melempar kecuali pembatalan: galat jaringan/parse = `null` ("tidak ada"), jadi rantai sumber lirik
 * berlanjut ke sumber lain, sama dengan legacy. Batas waktu keseluruhan (7 dtk) dipegang `LyricsFetcher`.
 */
class YoutubeMusicLyricsSource(
    private val api: YoutubeApi,
    private val pins: ManualPinLookup,
) : YtMusicLyricsSource {
    override suspend fun find(
        track: Track,
        searchQuery: String,
        pick: (List<YtVideoHit>) -> YtVideoHit?,
    ): YtMusicLyricsHit? =
        try {
            findOrThrow(track, searchQuery, pick)
        } catch (c: CancellationException) {
            throw c
        } catch (ignored: Exception) {
            null
        }

    private suspend fun findOrThrow(
        track: Track,
        searchQuery: String,
        pick: (List<YtVideoHit>) -> YtVideoHit?,
    ): YtMusicLyricsHit? {
        val video = pinnedVideo(track) ?: searchedVideo(searchQuery, pick) ?: return null
        val browseId = (api.lyricsBrowseId(video.id) as? Outcome.Ok)?.value ?: return null
        val text = (api.lyricsText(browseId) as? Outcome.Ok)?.value ?: return null
        if (text.synced == null && text.plain == null) return null
        return YtMusicLyricsHit(
            title = video.title,
            artist = video.artist,
            durationSeconds = video.durationSeconds,
            synced = text.synced,
            plain = text.plain,
        )
    }

    private suspend fun pinnedVideo(track: Track): YtVideoHit? {
        val pick = pins.pinFor(track.toWanted()) ?: return null
        if (pick.pluginId !in PIN_PLUGIN_IDS) return null
        val hit = pick.hit
        return YtVideoHit(hit.id, hit.title, hit.artist, hit.durationSeconds)
    }

    private suspend fun searchedVideo(
        searchQuery: String,
        pick: (List<YtVideoHit>) -> YtVideoHit?,
    ): YtVideoHit? {
        if (searchQuery.isBlank()) return null
        val hits = (api.searchSongs(searchQuery) as? Outcome.Ok)?.value ?: return null
        return pick(hits.map { YtVideoHit(it.id, it.title, it.artist, it.durationSec?.toDouble()) })
    }

    private companion object {
        val PIN_PLUGIN_IDS = setOf("ytmusic", "ytvideo")
    }
}
