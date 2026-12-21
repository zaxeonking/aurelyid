package com.musicverse.shared.domain.lyrics

/** Provider lirik per kata. Urutan dalam [LyricProviderPrefs.order] = urutan dicoba. */
enum class WordProviderId(
    /** Id legacy (disimpan di `musicverse:lyricProviders`). */
    val id: String,
) {
    LyricsPlus("lyricsplus"),
    BetterLyrics("betterlyrics"),

    /** Dari daftar provider Mochy: rich sync per kata (cadangan LRC). */
    SimpMusic("simpmusic"),

    /** Dari daftar provider Mochy: KRC Kugou per kata. */
    Kugou("kugou"),

    /** Komunitas Better Lyrics (https://unison.betterlyrics.org), TTML/LRC bertanda waktu. */
    Unison("unison"),

    /** QQ Music (LRC per baris). */
    QqMusic("qqmusic"),

    /** lrc.red (per kata, dicari lewat ISRC). */
    LrcRed("lrcred"),

    /** Subtitle YouTube yang diunggah, hanya untuk lagu yang berasal dari YouTube. */
    YtSubtitle("ytsubtitle"),

    /** Teks otomatis YouTube: pilihan terakhir, sering salah dengar. */
    YtAutoCaption("ytauto"),
    ;

    companion object {
        fun fromId(id: String?): WordProviderId? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Sumber lirik yang diutamakan untuk lagu tanpa pilihan manual (`LyricPriority`):
 * [YtMusic] = lirik YouTube Music, tidak ditimpa provider kata; [Word] = per kata (LyricsPlus / BetterLyrics / SimpMusic / Kugou) bila
 * lebih lengkap (BAWAAN; legacy memakai [YtMusic]); [Lrclib] = LRCLIB/NetEase dulu, YouTube Music hanya cadangan.
 */
enum class LyricPriority(
    /** Id legacy (disimpan di `musicverse:lyricProviders`). */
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

/**
 * Sumber yang dipilih pengguna untuk SATU lagu (`LyricSourceId`): hanya sumber itu yang dipakai.
 *
 * [Word] = semua provider kata sekaligus (pilihan lama, tetap terbaca agar pin tersimpan tidak hilang). Setiap provider
 * kata juga bisa dipilih sendiri ([wordProvider] terisi); id-nya sama dengan [WordProviderId.id].
 */
enum class LyricSourceId(
    /** Id legacy (disimpan di `mv:lyricSource:v1`, dan ikut kunci cache lirik). */
    val id: String,
    /** Bukan null = pilihan ini hanya menjalankan provider kata itu. */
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

/**
 * Preferensi provider lirik (`LyricProviderPrefs`). [wordSync] = saklar utama (false = tanpa provider kata);
 * [disabled] = provider yang dimatikan satu per satu.
 *
 * Mode "cari di semua sumber dulu" ([bestMatch]): SEMUA sumber aktif ([activeSources]) dicari bersamaan, lalu dipilih
 * satu hasil (lihat [LyricPicker]): bila [wordFirst], yang per kata menang; lalu yang waktunya cocok dengan lagu; sisanya menurut [sourceOrder] (urutan prioritas pengguna). [priority] hanya dipakai saat [bestMatch] mati.
 * Bawaan data class = mode lama (bestMatch mati) agar data dan tes lama tidak berubah; bawaan aplikasi
 * ([LyricPrefsEdit.AppDefault]) menyalakannya.
 */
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
    /** Sumber per baris (YT Music, LRCLIB, NetEase, ovh) yang dimatikan; provider kata memakai [disabled]. */
    val legacyDisabled: List<LyricOrigin> = emptyList(),
) {
    /** Provider yang benar-benar dicoba: urutan tersimpan tanpa yang dimatikan; kosong bila saklar utama mati. */
    fun activeWordProviders(): List<WordProviderId> = if (wordSync) order.filter { it !in disabled } else emptyList()

    /** Sumber yang ikut dicari di mode [bestMatch], menurut [sourceOrder]. */
    fun activeSources(): List<LyricOrigin> =
        LyricSourceOrder.normalize(sourceOrder).filter { origin ->
            val word = LyricSourceOrder.wordProviderOf(origin)
            if (word != null) wordSync && word !in disabled else origin !in legacyDisabled
        }

    /**
     * Tanda pengaturan yang memengaruhi hasil lirik (`providerSignature`): cache persisten dengan tanda berbeda
     * dianggap basi. Format sama dengan legacy: `lyricsplus,betterlyrics+ytmusic` atau `off+ytmusic`. Mode
     * [bestMatch] menambah akhiran `+best:` (w = per kata dulu, o = menurut urutan) dan urutan sumber aktif.
     */
    fun signature(): String {
        val base = "${activeWordProviders().joinToString(",") { it.id }.ifEmpty { "off" }}+${priority.id}"
        if (!bestMatch) return base
        return "$base+best2:${if (wordFirst) "w" else "o"}:${activeSources().joinToString(",") { LyricSourceOrder.idOf(it) }}"
    }
}

/** Hasil provider kata (`WordLyricsHit`). [wordSynced] = setidaknya satu baris punya waktu kata asli. */
data class WordLyricsHit(
    val provider: WordProviderId,
    val lines: List<LyricLine>,
    val wordSynced: Boolean,
    val attribution: LyricAttribution? = null,
)

/**
 * Hasil provider kata menang atas sumber lama hanya bila benar-benar lebih baik DAN tidak melawan sumber yang
 * diutamakan pengguna (`shouldPreferWord`). Teks lirik antar-sumber bisa berbeda (versi/edit lain), jadi sumber yang
 * diutamakan tidak ditimpa.
 */
fun shouldPreferWord(
    word: WordLyricsHit,
    legacy: LyricsResult?,
    priority: LyricPriority = LyricPriority.YtMusic,
): Boolean {
    if (legacy == null) return true
    // Teks otomatis hanya dipakai bila sumber lain benar-benar tidak punya apa-apa.
    if (word.provider == WordProviderId.YtAutoCaption) return legacy is LyricsResult.None
    // LRCLIB menandai instrumental: jangan dibantah oleh hasil kata yang meragukan.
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
    // Hasil per baris dari provider kata tidak menambah apa-apa; per kata menang bila cukup lengkap.
    if (legacy is LyricsResult.Synced) return word.wordSynced && word.lines.size >= legacy.lines.size * 0.6
    // Sumber lama hanya lirik polos / tidak ada: lirik berwaktu dari provider kata lebih baik.
    return true
}

/** Kunci pilihan sumber per lagu (`lyricPinKey`): judul + artis, huruf kecil (sama dengan offset lirik per lagu). */
fun lyricPinKey(
    title: String,
    artists: String?,
): String = "$title|${artists ?: ""}".lowercase()
