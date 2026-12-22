package id.my.aurely.shared.domain.lyrics

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.domain.track.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

data class LyricsLookup(
    val baseTitle: String,
    val title: String,
    val artists: String,
    val primaryArtist: String,
    val album: String?,
    val durationSeconds: Double?,
)

data class WordQuery(
    val title: String,
    val artist: String,
    val album: String?,
    val isrc: String?,
    val durationSeconds: Double?,
    val videoId: String? = null,
)

data class AttributedLines(
    val lines: List<LyricLine>,
    val attribution: LyricAttribution? = null,
)

interface LyricRecordSource {
    suspend fun lrclib(lookup: LyricsLookup): AppResult<List<LyricCandidate>>

    suspend fun netease(lookup: LyricsLookup): AppResult<List<LyricCandidate>>

    suspend fun ovh(lookup: LyricsLookup): AppResult<List<LyricCandidate>>
}

data class YtVideoHit(
    val id: String,
    val title: String,
    val artist: String,
    val durationSeconds: Double?,
)

data class YtMusicLyricsHit(
    val title: String,
    val artist: String,
    val durationSeconds: Double?,
    val synced: String?,
    val plain: String?,
)

fun interface YtMusicLyricsSource {
    suspend fun find(
        track: Track,
        searchQuery: String,
        pick: (List<YtVideoHit>) -> YtVideoHit?,
    ): YtMusicLyricsHit?
}

interface WordLyricRemote {
    suspend fun binimumTtml(query: WordQuery): AppResult<String?>

    suspend fun lyricsPlus(query: WordQuery): AppResult<List<LyricLine>?>

    suspend fun betterLyricsTtml(query: WordQuery): AppResult<String?>

    suspend fun simpMusic(query: WordQuery): AppResult<List<LyricLine>?> = Outcome.Ok(null)

    suspend fun kugou(query: WordQuery): AppResult<List<LyricLine>?> = Outcome.Ok(null)

    suspend fun unison(query: WordQuery): AppResult<AttributedLines?> = Outcome.Ok(null)

    suspend fun lrcRed(query: WordQuery): AppResult<AttributedLines?> = Outcome.Ok(null)

    suspend fun youtubeCaptions(
        videoId: String,
        auto: Boolean,
    ): AppResult<List<LyricLine>?> = Outcome.Ok(null)

    suspend fun qqMusic(query: WordQuery): AppResult<List<LyricLine>?> = Outcome.Ok(null)
}

fun interface IsrcResolver {
    suspend fun resolve(track: Track): String?
}

interface LyricSettings {
    suspend fun providerPrefs(): LyricProviderPrefs

    val changes: Flow<LyricSettingsChange> get() = emptyFlow()

    suspend fun sourcePin(track: Track): LyricSourceId?
}

enum class LyricSettingsChange {
    Prefs,

    Pins,
}

object DefaultLyricSettings : LyricSettings {
    override suspend fun providerPrefs(): LyricProviderPrefs = LyricProviderPrefs()

    override suspend fun sourcePin(track: Track): LyricSourceId? = null
}

sealed interface LyricSourceSelection {
    data object Saved : LyricSourceSelection

    data object Auto : LyricSourceSelection

    data class Only(
        val id: LyricSourceId,
    ) : LyricSourceSelection
}
