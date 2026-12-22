package id.my.aurely.shared.data.storage

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.numberOrNull
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.dto.stringOrNull
import kotlinx.serialization.json.JsonArray

/**
 * Berkas cadangan (`backup.ts` legacy): `{ app: "aurely", version: 1, exportedAt, items: { kunci: nilaiTeks } }`.
 * Hanya kunci berawalan `aurely:` atau `mv:` yang ikut, kecuali indeks/antrean unduhan (diturunkan dari isi
 * perangkat) serta penanda `update-dismissed` dan `apk-promo`. Sesi/prefs pemutar (`aurely.player.*`, titik) TIDAK
 * ikut, sama seperti legacy.
 *
 * Aplikasi baru menulis wadah yang SAMA dengan nilai berformat legacy (jadi cadangan baru bisa dibaca aplikasi lama,
 * jalan mundur), ditambah `schema: 2` sebagai penanda versi (legacy mengabaikan field tak dikenal). D10-6.
 */
const val BACKUP_APP = "aurely"
const val BACKUP_VERSION = 1
const val BACKUP_SCHEMA = 2

private val BACKUP_PREFIXES = listOf("aurely:", "mv:")
private val BACKUP_EXCLUDED =
    setOf(
        LegacyKeys.DOWNLOADS,
        LegacyKeys.DOWNLOAD_QUEUE,
        "aurely:update-dismissed:v1",
        "aurely:apk-promo:v1",
        "aurely:onboarding:v2", // posisi onboarding perangkat ini
        "aurely:terms-accepted", // persetujuan diberikan per perangkat
        "aurely:prepared-version:v1", // penanda versionCode perangkat ini; tidak boleh pindah antar-perangkat
    )

/**
 * Kunci `mv2:` yang AMAN ikut cadangan: pengaturan/data pengguna murni (6.1.1). Sisanya tetap TIDAK ikut dengan alasan:
 * - rahasia: `mv2:scrobble:config:v1` (API secret/session key/token) dan `mv2:shareReceipts:v1` (token kelola tautan);
 * - menunjuk berkas lokal yang tidak ikut: `mv2:custom-font:v1`;
 * - penanda/cache/antrean perangkat: `legacy-*`, `downloads-import`, `scrobble:pending`, `quickpicks`, `podcastEpisodes`,
 *   `lyric-index*`, `local-audio-asked`, `discovery-auto-done`, `speed-dial-links-refresh`, `cast-device`.
 */
/** Nama dan foto profil Guest di berkas cadangan (JSON `name`, `photo` base64, `mime`). Diterapkan platform, bukan disimpan ke `kv`. */
const val GUEST_PROFILE_BACKUP_KEY = "mv2:guest-profile-backup:v1"

private val BACKUP_MV2_KEYS =
    setOf(
        GUEST_PROFILE_BACKUP_KEY,
        "mv2:speed:v1",
        "mv2:sponsorblock:v1",
        "mv2:skip-silence:v1",
        "mv2:speed-dial:v1",
        "mv2:speed-dial-surprise:v1",
        "mv2:speed-dial-links:v1",
        "mv2:dislikes:v1",
        "mv2:discovery-auto:v1",
        "mv2:playtime:v1",
        "mv2:sleep-log:v1",
    )
private val BACKUP_MV2_PREFIXES = listOf("mv2:pod-bookmarks:v1:")

/** Kunci TEMA (disimpan di SharedPreferences `mv_theme`, bukan `kv`): ikut cadangan lewat jalur ekstra platform. */
val BACKUP_THEME_KEYS: Set<String> =
    setOf(
        "aurely:theme:v2",
        "aurely:theme:v1",
        "aurely:theme:saved:v1",
        "aurely:reduce-motion:v1",
        "aurely:appearance:v1",
    )

/** true = kunci `mv2:` yang aman ikut cadangan (dipakai juga oleh klasifikasi impor supaya tidak dibuang sebagai asing). */
fun isBackupMv2Key(key: String): Boolean = key in BACKUP_MV2_KEYS || BACKUP_MV2_PREFIXES.any { key.startsWith(it) }

/**
 * Kunci PENGATURAN yang MENIMPA nilai di perangkat saat pulihkan (maksud pengguna: pengaturan di cadangan menjadi
 * pengaturan aktif). Kunci lain tetap "yang sudah ada menang" (data seperti riwayat/penanda jangan sampai tertimpa).
 * Kunci tema ([BACKUP_THEME_KEYS]) ditangani terpisah (SharedPreferences).
 */
private val BACKUP_OVERWRITE_KEYS =
    setOf(
        "aurely:download-settings:v1",
        "aurely:engine:v1",
        "aurely:eq:v1",
        "aurely:eq:presets:v1",
        "aurely:boost:v1",
        "aurely:notification-extras:v1",
        "aurely:lyricProviders",
        "aurely:miniPlayerMode",
        "aurely:radio:v1",
        "aurely:smart-shuffle:v1",
        "aurely:library-prefs:v1",
        "aurely:playlist-prefs:v1",
        "mv:lyricSource:v1",
        "mv2:speed:v1",
        "mv2:sponsorblock:v1",
        "mv2:skip-silence:v1",
        "mv2:speed-dial:v1",
        "mv2:speed-dial-surprise:v1",
        "mv2:discovery-auto:v1",
    )

fun isBackupOverwriteKey(key: String): Boolean = key in BACKUP_OVERWRITE_KEYS

/** Padanan `included` legacy ditambah daftar `mv2:` yang aman ([BACKUP_MV2_KEYS]). */
fun isBackupKey(key: String): Boolean =
    key !in BACKUP_EXCLUDED &&
        (
            BACKUP_PREFIXES.any { key.startsWith(it) } || isBackupMv2Key(key)
        )

object BackupFileError {
    const val NOT_JSON = "backup_not_json"
    const val INVALID = "backup_invalid"
    const val EMPTY = "backup_empty"
}

/**
 * Padanan `parseBackup`: `app` harus "aurely", `version` 1, `items` objek; nilai bukan string dan kunci di luar
 * [isBackupKey] dibuang; tanpa satu pun kunci sisa = galat. [LegacyExport.savedAtMs] = `exportedAt` (0 bila bukan
 * angka).
 */
fun parseBackupFile(text: String): Outcome<LegacyExport, MvError.BadResponse> {
    fun bad(code: String) = Outcome.Err(MvError.BadResponse(code))

    val element =
        when (val parsed = parseJsonText(text, BackupFileError.NOT_JSON)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    val obj = element.asObjectOrNull() ?: return bad(BackupFileError.INVALID)
    if (obj["app"].stringOrNull() != BACKUP_APP || obj["version"].numberOrNull() != BACKUP_VERSION.toDouble()) {
        return bad(BackupFileError.INVALID)
    }
    val rawItems = obj["items"].asObjectOrNull() ?: return bad(BackupFileError.INVALID)
    val items = LinkedHashMap<String, String>()
    var dropped = 0
    for ((key, value) in rawItems) {
        val content = value.stringOrNull()
        if (content != null && isBackupKey(key)) items[key] = content else dropped++
    }
    if (items.isEmpty()) return bad(BackupFileError.EMPTY)
    return Outcome.Ok(LegacyExport((obj["exportedAt"].numberOrNull() ?: 0.0).toLong(), items, dropped))
}

/** Ringkasan isi cadangan untuk dialog konfirmasi (padanan `summarize`). */
data class BackupSummary(
    val keys: Int,
    val savedPlaylists: Int,
    val myPlaylists: Int,
    val recent: Int,
    val plays: Int,
)

fun summarizeBackup(export: LegacyExport): BackupSummary {
    fun count(
        key: String,
        field: String,
    ): Int {
        val raw = export.items[key] ?: return 0
        val element = (parseJsonText(raw) as? Outcome.Ok)?.value
        return (element.asObjectOrNull()?.get(field) as? JsonArray)?.size ?: 0
    }
    return BackupSummary(
        keys = export.items.size,
        savedPlaylists = count(LegacyKeys.LIBRARY, "playlists"),
        myPlaylists = count(LegacyKeys.MY_PLAYLISTS, "playlists"),
        recent = count(LegacyKeys.RECENT, "items"),
        plays = count(LegacyKeys.PLAY_LOG, "items"),
    )
}

/** Isi tema (kunci [BACKUP_THEME_KEYS]) dari teks cadangan; kosong bila bukan cadangan sah / tanpa tema. */
fun backupThemeItems(text: String): Map<String, String> =
    ((parseBackupFile(text) as? Outcome.Ok)?.value?.items ?: emptyMap()).filterKeys { it in BACKUP_THEME_KEYS }
