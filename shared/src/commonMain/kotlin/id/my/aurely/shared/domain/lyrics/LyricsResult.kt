package id.my.aurely.shared.domain.lyrics

enum class LyricOrigin { Lrclib, Netease, Ovh, YtMusic, LyricsPlus, BetterLyrics, SimpMusic, Kugou, Unison, QqMusic, LrcRed, YtSubtitle, YtAutoCaption, Embedded }

data class LyricAttribution(
    val songUrl: String?,
    val submitterName: String? = null,
    val submitterUrl: String? = null,
)

fun LyricsResult.lacksRequiredCredit(): Boolean =
    this is LyricsResult.Synced && attribution == null && (source == LyricOrigin.Unison || source == LyricOrigin.LrcRed)

fun LyricsResult.isStorable(): Boolean = this !is LyricsResult.None

sealed interface LyricsResult {
    data class Synced(
        val lines: List<LyricLine>,
        val duration: Double?,
        val alternatives: List<LyricVersion>,
        val source: LyricOrigin?,
        val wordSynced: Boolean = false,
        val attribution: LyricAttribution? = null,
    ) : LyricsResult

    data class Plain(
        val lines: List<String>,
        val duration: Double?,
        val source: LyricOrigin?,
    ) : LyricsResult

    data object Instrumental : LyricsResult

    data object None : LyricsResult
}
