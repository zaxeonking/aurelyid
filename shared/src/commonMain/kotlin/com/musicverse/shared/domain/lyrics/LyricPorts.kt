package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Masukan pencarian lirik yang sudah DITURUNKAN dari lagu (`lookupContext` legacy): [baseTitle] = judul tanpa awalan
 * "Artis - ", [title] = judul bersih tanpa "(feat. ...)"/"[Remastered]", [primaryArtist] = artis utama (kosong =
 * pencarian tanpa artis), [artists] = seluruh teks artis, [album] kosong = `null`.
 */
data class LyricsLookup(
    val baseTitle: String,
    val title: String,
    val artists: String,
    val primaryArtist: String,
    val album: String?,
    val durationSeconds: Double?,
)

/** Masukan provider kata (`WordLyricsQuery`). [isrc] mentah; klien menormalkannya. */
data class WordQuery(
    val title: String,
    val artist: String,
    val album: String?,
    val isrc: String?,
    val durationSeconds: Double?,
    /** Id video YouTube bila lagunya berasal dari YouTube; dipakai subtitle/teks otomatis. */
    val videoId: String? = null,
)

/** Baris berwaktu beserta kredit yang wajib ditampilkan bersamanya. */
data class AttributedLines(
    val lines: List<LyricLine>,
    val attribution: LyricAttribution? = null,
)

/**
 * Sumber rekaman lirik lama: LRCLIB, NetEase, lyrics.ovh. Implementasi mengembalikan kandidat MENTAH (pencocokan dan
 * pemeringkatan dilakukan [LyricsFetcher]). Galat per sumber dikembalikan sebagai `Err`; pembatalan = exception
 * `CancellationException` (tidak dibungkus).
 */
interface LyricRecordSource {
    suspend fun lrclib(lookup: LyricsLookup): AppResult<List<LyricCandidate>>

    suspend fun netease(lookup: LyricsLookup): AppResult<List<LyricCandidate>>

    suspend fun ovh(lookup: LyricsLookup): AppResult<List<LyricCandidate>>
}

/** Video hasil pencarian YouTube Music untuk dicocokkan (`{ id, title, artist, durationSec }` legacy). */
data class YtVideoHit(
    val id: String,
    val title: String,
    val artist: String,
    val durationSeconds: Double?,
)

/** Lirik dari tab lirik YouTube Music (`YtMusicLyrics` legacy). [synced] teks LRC, [plain] teks biasa. */
data class YtMusicLyricsHit(
    val title: String,
    val artist: String,
    val durationSeconds: Double?,
    val synced: String?,
    val plain: String?,
)

/**
 * Lirik YouTube Music. Implementasi (Fase 18: pencarian video + pilihan manual + `YoutubeApi.lyricsText`) memilih
 * video lewat [pick] dari hasil pencarian [searchQuery], atau memakai video yang dipin pengguna untuk [track].
 * Mengembalikan `null` bila tidak ada; TIDAK PERNAH melempar kecuali pembatalan (legacy `fetchYtMusicLyrics`).
 */
fun interface YtMusicLyricsSource {
    suspend fun find(
        track: Track,
        searchQuery: String,
        pick: (List<YtVideoHit>) -> YtVideoHit?,
    ): YtMusicLyricsHit?
}

/**
 * Provider lirik per kata, tingkat mentah. [lyricsPlus] sudah dipetakan ke baris (`mapLyricsPlus`, mirror dicoba oleh
 * klien); [binimumTtml] dan [betterLyricsTtml] mengembalikan teks TTML (diparse [LyricsFetcher]). `Ok(null)` = tidak
 * ada; `Err` dianggap tidak ada (legacy menelan semua galat provider kata).
 */
interface WordLyricRemote {
    suspend fun binimumTtml(query: WordQuery): AppResult<String?>

    suspend fun lyricsPlus(query: WordQuery): AppResult<List<LyricLine>?>

    suspend fun betterLyricsTtml(query: WordQuery): AppResult<String?>

    /** SimpMusic (daftar provider Mochy), sudah dipetakan ke baris. Bawaan `Ok(null)` = tidak ada. */
    suspend fun simpMusic(query: WordQuery): AppResult<List<LyricLine>?> = Outcome.Ok(null)

    /** Kugou (daftar provider Mochy, KRC per kata), sudah dipetakan ke baris. Bawaan `Ok(null)` = tidak ada. */
    suspend fun kugou(query: WordQuery): AppResult<List<LyricLine>?> = Outcome.Ok(null)

    /** Unison (komunitas Better Lyrics), sudah dipetakan ke baris berwaktu. Lirik polos = `Ok(null)`. */
    suspend fun unison(query: WordQuery): AppResult<AttributedLines?> = Outcome.Ok(null)

    /** lrc.red (TTML). */
    suspend fun lrcRed(query: WordQuery): AppResult<AttributedLines?> = Outcome.Ok(null)

    /** Subtitle YouTube; [auto] = teks otomatis (ASR). */
    suspend fun youtubeCaptions(
        videoId: String,
        auto: Boolean,
    ): AppResult<List<LyricLine>?> = Outcome.Ok(null)

    /** QQ Music (LRC per baris). Lirik polos = `Ok(null)`. */
    suspend fun qqMusic(query: WordQuery): AppResult<List<LyricLine>?> = Outcome.Ok(null)
}

/**
 * ISRC lagu untuk Binimum (`resolveIsrc` legacy): ISRC milik lagu bila valid, kalau tidak dicari (Deezer, Fase 18).
 * `null` = tidak diketahui. Tidak boleh melempar kecuali pembatalan.
 */
fun interface IsrcResolver {
    suspend fun resolve(track: Track): String?
}

/**
 * Preferensi lirik. Legacy membacanya sinkron dari `localStorage`; penyimpanan sebenarnya (di atas `KeyValueStore`)
 * = irisan 17.5, jadi di sini hanya antarmuka.
 */
interface LyricSettings {
    suspend fun providerPrefs(): LyricProviderPrefs

    /** Perubahan preferensi provider / pilihan sumber (legacy: `onProviderPrefsChange`, `subscribeLyricSourcePins`). */
    val changes: Flow<LyricSettingsChange> get() = emptyFlow()

    /** Sumber yang dipilih pengguna untuk [track] (`getLyricSourcePin`), `null` = otomatis. */
    suspend fun sourcePin(track: Track): LyricSourceId?
}

/** Jenis perubahan pengaturan lirik. */
enum class LyricSettingsChange {
    /** Preferensi provider/prioritas disimpan: cache sesi harus dikosongkan. */
    Prefs,

    /** Pilihan sumber per lagu berubah: kunci cache berubah, lirik dicari ulang. */
    Pins,
}

/** Preferensi bawaan, tanpa pin; untuk tes dan sampai 17.5 selesai. */
object DefaultLyricSettings : LyricSettings {
    override suspend fun providerPrefs(): LyricProviderPrefs = LyricProviderPrefs()

    override suspend fun sourcePin(track: Track): LyricSourceId? = null
}

/** Pemilihan sumber pada satu panggilan (`options.source` legacy: `undefined` / `null` / id). */
sealed interface LyricSourceSelection {
    /** Pakai pilihan tersimpan untuk lagu ini bila ada (legacy: `source` tidak diberikan). */
    data object Saved : LyricSourceSelection

    /** Otomatis: abaikan pilihan tersimpan (legacy: `source: null`). */
    data object Auto : LyricSourceSelection

    /** Hanya sumber ini (legacy: `source: id`). */
    data class Only(
        val id: LyricSourceId,
    ) : LyricSourceSelection
}
