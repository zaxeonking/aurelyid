package com.musicverse.shared.domain.lyrics

/**
 * Daftar SEMUA sumber lirik dalam satu urutan prioritas (mode "cari di semua sumber dulu"): provider per kata
 * ([WordProviderId]) dan sumber per baris (YouTube Music, LRCLIB, NetEase, lyrics.ovh). Memakai [LyricOrigin] sebagai
 * id karena itulah yang melekat pada hasil lirik.
 */
object LyricSourceOrder {
    /** Urutan bawaan: provider per kata dulu (sama dengan urutan provider kata lama), lalu sumber per baris. */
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

    /** Sumber per baris yang bisa dimatikan satu per satu lewat [LyricProviderPrefs.legacyDisabled]. */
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

    /** Id yang disimpan di `musicverse:lyricProviders` (kunci `sourceOrder` / `legacyDisabled`). */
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

    /** Embedded sengaja tak bisa dibaca dari pengaturan: ia bukan sumber yang diatur pengguna (urutan, saklar). */
    fun fromId(id: String?): LyricOrigin? =
        LyricOrigin.entries.firstOrNull { it != LyricOrigin.Embedded && idOf(it) == id }

    /** Urutan tersimpan tanpa duplikat; sumber yang belum tersimpan (mis. sumber baru) ditaruh di akhir. */
    fun normalize(order: List<LyricOrigin>): List<LyricOrigin> = order.distinct() + Default.filter { it !in order }

    /**
     * Urutan awal dari preferensi lama: provider kata menurut `order` lama, lalu sumber per baris pada posisi bawaan.
     * Dipakai saat data lama belum punya `sourceOrder`.
     */
    fun fromLegacy(wordOrder: List<WordProviderId>): List<LyricOrigin> =
        normalize(wordOrder.map { originOf(it) } + Default.filter { !isWordProvider(it) })
}
