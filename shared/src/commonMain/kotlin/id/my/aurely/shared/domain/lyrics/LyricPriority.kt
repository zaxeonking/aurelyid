package id.my.aurely.shared.domain.lyrics

enum class WordProviderId(
    val id: String,
) {
    LyricsPlus("lyricsplus"),
    BetterLyrics("betterlyrics"),

    SimpMusic("simpmusic"),

    Kugou("kugou"),

    Unison("unison"),

    QqMusic("qqmusic"),

    LrcRed("lrcred"),

    YtSubtitle("ytsubtitle"),

    YtAutoCaption("ytauto"),
    ;

    companion object {
        fun fromId(id: String?): WordProviderId? = entries.firstOrNull { it.id == id }
    }
}

enum class LyricPriority(
    val id: String,
) {
    YtMusic("ytmusic"),
    Word("word"),
    Lrclib("lrclib"),
    ;

    companion object {
        fun fromId(id: String?): LyricPriority? = entries.firstOrNull { it.id == id }
    }
}

enum class LyricSourceId(
    val id: String,
    val wordProvider: WordProviderId? = null,
) {
    YtMusic("ytmusic"),
    Word("word"),
    Lrclib("lrclib"),
    Netease("netease"),
    Ovh("ovh"),
    LyricsPlus("lyricsplus", WordProviderId.LyricsPlus),
    BetterLyrics("betterlyrics", WordProviderId.BetterLyrics),
    SimpMusic("simpmusic", WordProviderId.SimpMusic),
    Kugou("kugou", WordProviderId.Kugou),
    Unison("unison", WordProviderId.Unison),
    QqMusic("qqmusic", WordProviderId.QqMusic),
    LrcRed("lrcred", WordProviderId.LrcRed),
    YtSubtitle("ytsubtitle", WordProviderId.YtSubtitle),
    YtAutoCaption("ytauto", WordProviderId.YtAutoCaption),
    ;

    companion object {
        fun fromId(id: String?): LyricSourceId? = entries.firstOrNull { it.id == id }
    }
}

data class LyricProviderPrefs(
    val priority: LyricPriority = LyricPriority.Word,
    val wordSync: Boolean = true,
    val order: List<WordProviderId> =
        listOf(WordProviderId.LyricsPlus, WordProviderId.BetterLyrics, WordProviderId.SimpMusic, WordProviderId.Kugou,
            WordProviderId.Unison, WordProviderId.QqMusic, WordProviderId.LrcRed, WordProviderId.YtSubtitle, WordProviderId.YtAutoCaption),
    val disabled: List<WordProviderId> = emptyList(),
    val bestMatch: Boolean = false,
    val wordFirst: Boolean = true,
    val sourceOrder: List<LyricOrigin> = LyricSourceOrder.Default,
    val legacyDisabled: List<LyricOrigin> = emptyList(),
) {
    fun activeWordProviders(): List<WordProviderId> = if (wordSync) order.filter { it !in disabled } else emptyList()

    fun activeSources(): List<LyricOrigin> =
        LyricSourceOrder.normalize(sourceOrder).filter { origin ->
            val word = LyricSourceOrder.wordProviderOf(origin)
            if (word != null) wordSync && word !in disabled else origin !in legacyDisabled
        }

    fun signature(): String {
        val base = "${activeWordProviders().joinToString(",") { it.id }.ifEmpty { "off" }}+${priority.id}"
        if (!bestMatch) return base
        return "$base+best2:${if (wordFirst) "w" else "o"}:${activeSources().joinToString(",") { LyricSourceOrder.idOf(it) }}"
    }
}

data class WordLyricsHit(
    val provider: WordProviderId,
    val lines: List<LyricLine>,
    val wordSynced: Boolean,
    val attribution: LyricAttribution? = null,
)

fun shouldPreferWord(
    word: WordLyricsHit,
    legacy: LyricsResult?,
    priority: LyricPriority = LyricPriority.YtMusic,
): Boolean {
    if (legacy == null) return true
    if (word.provider == WordProviderId.YtAutoCaption) return legacy is LyricsResult.None
    if (legacy is LyricsResult.Instrumental) return false
    val source =
        when (legacy) {
            is LyricsResult.Synced -> legacy.source
            is LyricsResult.Plain -> legacy.source
            else -> null
        }
    if (legacy is LyricsResult.Synced || legacy is LyricsResult.Plain) {
        if (priority == LyricPriority.YtMusic && source == LyricOrigin.YtMusic) return false
        if (priority == LyricPriority.Lrclib && (source == LyricOrigin.Lrclib || source == LyricOrigin.Netease)) {
            return false
        }
    }
    if (legacy is LyricsResult.Synced) return word.wordSynced && word.lines.size >= legacy.lines.size * 0.6
    return true
}

fun lyricPinKey(
    title: String,
    artists: String?,
): String = "$title|${artists ?: ""}".lowercase()
