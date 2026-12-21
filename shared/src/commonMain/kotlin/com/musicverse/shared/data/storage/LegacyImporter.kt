package com.musicverse.shared.data.storage

import com.musicverse.shared.core.error.StorageHealth
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.data.dto.parseJsonText
import com.musicverse.shared.data.stored.StoredRead
import com.musicverse.shared.data.stored.readDownloads
import com.musicverse.shared.data.stored.readPlayLog
import com.musicverse.shared.data.stored.readPlayerPrefs
import com.musicverse.shared.data.stored.readPlayerSession
import com.musicverse.shared.data.stored.readRecentPlays
import com.musicverse.shared.data.stored.readSavedPlaylists
import com.musicverse.shared.data.stored.readSavedPositionAt
import com.musicverse.shared.data.stored.readUserPlaylists
import com.musicverse.shared.domain.download.Download
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.RecentPlay
import com.musicverse.shared.domain.player.PlayerPrefs
import com.musicverse.shared.domain.player.SavedSession
import com.musicverse.shared.domain.playlist.SavedPlaylist
import com.musicverse.shared.domain.playlist.UserPlaylist
import kotlinx.serialization.json.JsonElement

/** Hasil impor satu kunci. */
enum class KeyImportStatus {
    /** Dibaca penuh. */
    Imported,

    /** Dibaca, tetapi ada entri rusak yang dibuang atau pembungkusnya tidak valid. */
    Recovered,

    /** Kunci tidak ada di berkas (pengguna belum pernah memakai fitur itu). */
    Missing,

    /** Nilai ada tetapi bukan JSON atau tidak konsisten (mis. sesi pemutar). Data kunci itu tidak dibawa. */
    Corrupt,
}

data class KeyImportReport(
    val key: String,
    val status: KeyImportStatus,
    /** Jumlah entri yang berhasil dibawa (0 untuk kunci tunggal yang gagal). */
    val count: Int,
)

/**
 * Hasil membaca berkas cermin legacy. Murni data: tidak menulis apa pun (penulisan = mesin penyimpanan,
 * `10-storage.md`).
 * [settings], [flags], dan [derived] adalah teks mentah dengan kunci LEGACY (belum ada tipe domain untuknya).
 */
data class LegacyImportResult(
    val savedPlaylists: List<SavedPlaylist>,
    val recentPlays: List<RecentPlay>,
    /** Belum memuat "Lagu Disukai" bila tidak ada: `ensureLiked` dipanggil pemakai (kontrak `05`). */
    val userPlaylists: List<UserPlaylist>,
    val playLog: List<PlayLogEntry>,
    /** Hanya untuk rekonsiliasi dengan isi folder unduhan di Fase 16; bukan sumber kebenaran. */
    val downloadsIndex: List<Download>,
    val playerPrefs: PlayerPrefs,
    val session: SavedSession?,

    /** Epoch ms posisi tersimpan terakhir ditulis (`position.at`); 0 = tidak diketahui. */
    val sessionPositionSavedAtMs: Long,
    val settings: Map<String, String>,
    val flags: Map<String, String>,
    val derived: Map<String, String>,
    val reports: List<KeyImportReport>,
    val droppedCache: Int,
    val droppedDiagnostic: Int,
    val droppedForeign: Int,
) {
    /** `true` bila tidak ada satu pun data pengguna yang terbawa (berkas kosong atau semuanya rusak). */
    val isEmpty: Boolean
        get() =
            savedPlaylists.isEmpty() && recentPlays.isEmpty() && userPlaylists.isEmpty() && playLog.isEmpty() &&
                session == null && settings.isEmpty()
}

private const val NOT_JSON = "legacy_value_not_json"

/**
 * Mengubah isi berkas cermin menjadi data domain + laporan per kunci. Aturan:
 *
 * - Data dianggap tidak tepercaya: tiap kunci dibaca terpisah, satu kunci rusak tidak memblokir yang lain
 *   (R3 di `01-current-state.md`, perilaku `StorageHealth: recovered` legacy).
 * - Pembaca `data/stored` yang menentukan entri mana yang dibuang; di sini hanya JSON-nya diparse.
 * - Kunci tak dikenal berawalan MusicVerse dibawa sebagai pengaturan mentah; kunci asing, cache, dan log diagnosis
 *   dibuang (dihitung di hasil).
 * - Fungsi ini murni dan idempoten: mengimpor berkas yang sama dua kali menghasilkan hasil yang sama.
 */
fun importLegacyData(export: LegacyExport): LegacyImportResult {
    val reports = ArrayList<KeyImportReport>()

    fun parsed(key: String): JsonElement? {
        val raw = export.items[key] ?: return null
        return (parseJsonText(raw, NOT_JSON) as? Outcome.Ok)?.value
    }

    fun <T> structured(
        key: String,
        read: (JsonElement) -> StoredRead<T>,
    ): List<T> {
        if (key !in export.items) {
            reports.add(KeyImportReport(key, KeyImportStatus.Missing, 0))
            return emptyList()
        }
        val element = parsed(key)
        if (element == null) {
            reports.add(KeyImportReport(key, KeyImportStatus.Corrupt, 0))
            return emptyList()
        }
        val result = read(element)
        val status = if (result.health == StorageHealth.Ok) KeyImportStatus.Imported else KeyImportStatus.Recovered
        reports.add(KeyImportReport(key, status, result.items.size))
        return result.items
    }

    val saved = structured(LegacyKeys.LIBRARY) { readSavedPlaylists(it) }
    val recent = structured(LegacyKeys.RECENT) { readRecentPlays(it) }
    val mine = structured(LegacyKeys.MY_PLAYLISTS) { readUserPlaylists(it) }
    val downloads = structured(LegacyKeys.DOWNLOADS) { readDownloads(it) }

    // Log pemutaran: pembacanya tidak melaporkan health (legacy tidak memeriksa versi).
    val playLog = structured(LegacyKeys.PLAY_LOG) { StoredRead(readPlayLog(it), StorageHealth.Ok) }

    val prefsElement = parsed(LegacyKeys.PLAYER_PREFS)
    val prefs = readPlayerPrefs(prefsElement)
    reports.add(
        KeyImportReport(
            LegacyKeys.PLAYER_PREFS,
            when {
                LegacyKeys.PLAYER_PREFS !in export.items -> KeyImportStatus.Missing
                prefsElement == null -> KeyImportStatus.Corrupt
                else -> KeyImportStatus.Imported
            },
            if (prefsElement == null) 0 else 1,
        ),
    )

    // Sesi: satu lagu rusak menolak SELURUH sesi (indeks bergeser = memutar lagu yang salah), jadi Corrupt.
    val session = readPlayerSession(parsed(LegacyKeys.PLAYER_QUEUE), parsed(LegacyKeys.PLAYER_POSITION))
    reports.add(
        KeyImportReport(
            LegacyKeys.PLAYER_QUEUE,
            when {
                LegacyKeys.PLAYER_QUEUE !in export.items -> KeyImportStatus.Missing
                session == null -> KeyImportStatus.Corrupt
                else -> KeyImportStatus.Imported
            },
            session?.queue?.size ?: 0,
        ),
    )

    val settings = LinkedHashMap<String, String>()
    val flags = LinkedHashMap<String, String>()
    val derived = LinkedHashMap<String, String>()
    var cache = 0
    var diagnostic = 0
    var foreign = 0
    for ((key, value) in export.items) {
        when (classifyLegacyKey(key)) {
            LegacyKeyClass.Setting -> settings[key] = value
            LegacyKeyClass.Flag -> flags[key] = value
            LegacyKeyClass.Derived -> if (key != LegacyKeys.DOWNLOADS) derived[key] = value
            LegacyKeyClass.Cache -> cache++
            LegacyKeyClass.Diagnostic -> diagnostic++
            LegacyKeyClass.Foreign -> foreign++
            LegacyKeyClass.Structured -> Unit
        }
    }

    return LegacyImportResult(
        savedPlaylists = saved,
        recentPlays = recent,
        userPlaylists = mine,
        playLog = playLog,
        downloadsIndex = downloads,
        playerPrefs = prefs,
        session = session,
        sessionPositionSavedAtMs = readSavedPositionAt(parsed(LegacyKeys.PLAYER_POSITION)).toLong(),
        settings = settings,
        flags = flags,
        derived = derived,
        reports = reports,
        droppedCache = cache,
        droppedDiagnostic = diagnostic,
        droppedForeign = foreign,
    )
}

/**
 * Menulis teks mentah ([LegacyImportResult.settings], [LegacyImportResult.flags], [LegacyImportResult.derived]) ke
 * [store] dengan kunci legacy yang sama. Berhenti pada galat tulis pertama; mengembalikan jumlah kunci tertulis.
 * Idempoten (menimpa nilai yang sama).
 */
suspend fun LegacyImportResult.writeRawTo(store: KeyValueStore): AppResult<Int> {
    var written = 0
    for (group in listOf(settings, flags, derived)) {
        for ((key, value) in group) {
            when (val result = store.set(key, value)) {
                is Outcome.Err -> return result
                is Outcome.Ok -> written++
            }
        }
    }
    return Outcome.Ok(written)
}
