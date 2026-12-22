package id.my.aurely.shared.domain.lyrics

object LyricSourceOrder {
    val Default: List<LyricOrigin> =
        listOf(
            LyricOrigin.LyricsPlus,
            LyricOrigin.BetterLyrics,
            LyricOrigin.LrcRed,
            LyricOrigin.SimpMusic,
            LyricOrigin.Kugou,
            LyricOrigin.Unison,
            LyricOrigin.QqMusic,
            LyricOrigin.YtMusic,
            LyricOrigin.Lrclib,
            LyricOrigin.Netease,
            LyricOrigin.Ovh,
            LyricOrigin.YtSubtitle,
            LyricOrigin.YtAutoCaption,
        )

    val RecordOrigins: List<LyricOrigin> = listOf(LyricOrigin.Lrclib, LyricOrigin.Netease, LyricOrigin.Ovh)

    fun wordProviderOf(origin: LyricOrigin): WordProviderId? =
        when (origin) {
            LyricOrigin.LyricsPlus -> WordProviderId.LyricsPlus
            LyricOrigin.BetterLyrics -> WordProviderId.BetterLyrics
            LyricOrigin.SimpMusic -> WordProviderId.SimpMusic
            LyricOrigin.Kugou -> WordProviderId.Kugou
            LyricOrigin.Unison -> WordProviderId.Unison
            LyricOrigin.QqMusic -> WordProviderId.QqMusic
            LyricOrigin.LrcRed -> WordProviderId.LrcRed
            LyricOrigin.YtSubtitle -> WordProviderId.YtSubtitle
            LyricOrigin.YtAutoCaption -> WordProviderId.YtAutoCaption
            else -> null
        }

    fun originOf(provider: WordProviderId): LyricOrigin =
        when (provider) {
            WordProviderId.LyricsPlus -> LyricOrigin.LyricsPlus
            WordProviderId.BetterLyrics -> LyricOrigin.BetterLyrics
            WordProviderId.SimpMusic -> LyricOrigin.SimpMusic
            WordProviderId.Kugou -> LyricOrigin.Kugou
            WordProviderId.Unison -> LyricOrigin.Unison
            WordProviderId.QqMusic -> LyricOrigin.QqMusic
            WordProviderId.LrcRed -> LyricOrigin.LrcRed
            WordProviderId.YtSubtitle -> LyricOrigin.YtSubtitle
            WordProviderId.YtAutoCaption -> LyricOrigin.YtAutoCaption
        }

    fun isWordProvider(origin: LyricOrigin): Boolean = wordProviderOf(origin) != null

    fun idOf(origin: LyricOrigin): String =
        when (origin) {
            LyricOrigin.Lrclib -> "lrclib"
            LyricOrigin.Netease -> "netease"
            LyricOrigin.Ovh -> "ovh"
            LyricOrigin.YtMusic -> "ytmusic"
            LyricOrigin.LyricsPlus -> "lyricsplus"
            LyricOrigin.BetterLyrics -> "betterlyrics"
            LyricOrigin.SimpMusic -> "simpmusic"
            LyricOrigin.Kugou -> "kugou"
            LyricOrigin.Unison -> "unison"
            LyricOrigin.QqMusic -> "qqmusic"
            LyricOrigin.LrcRed -> "lrcred"
            LyricOrigin.YtSubtitle -> "ytsubtitle"
            LyricOrigin.YtAutoCaption -> "ytauto"
            LyricOrigin.Embedded -> "embedded"
        }

    fun fromId(id: String?): LyricOrigin? =
        LyricOrigin.entries.firstOrNull { it != LyricOrigin.Embedded && idOf(it) == id }

    fun normalize(order: List<LyricOrigin>): List<LyricOrigin> = order.distinct() + Default.filter { it !in order }

    fun fromLegacy(wordOrder: List<WordProviderId>): List<LyricOrigin> =
        normalize(wordOrder.map { originOf(it) } + Default.filter { !isWordProvider(it) })
}
