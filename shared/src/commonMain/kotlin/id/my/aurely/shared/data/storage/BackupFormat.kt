package id.my.aurely.shared.data.storage

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.dto.asObjectOrNull
import id.my.aurely.shared.data.dto.numberOrNull
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.dto.stringOrNull
import kotlinx.serialization.json.JsonArray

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
        "aurely:onboarding:v2",
        "aurely:terms-accepted",
        "aurely:prepared-version:v1",
    )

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

val BACKUP_THEME_KEYS: Set<String> =
    setOf(
        "aurely:theme:v2",
        "aurely:theme:v1",
        "aurely:theme:saved:v1",
        "aurely:reduce-motion:v1",
        "aurely:appearance:v1",
    )

fun isBackupMv2Key(key: String): Boolean = key in BACKUP_MV2_KEYS || BACKUP_MV2_PREFIXES.any { key.startsWith(it) }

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

fun isBackupKey(key: String): Boolean =
    key !in BACKUP_EXCLUDED &&
        !key.startsWith("mv:account-sync:playlog-snapshot:") &&
        (
            BACKUP_PREFIXES.any { key.startsWith(it) } || isBackupMv2Key(key)
        )

object BackupFileError {
    const val NOT_JSON = "backup_not_json"
    const val INVALID = "backup_invalid"
    const val EMPTY = "backup_empty"
}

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

fun backupThemeItems(text: String): Map<String, String> =
    ((parseBackupFile(text) as? Outcome.Ok)?.value?.items ?: emptyMap()).filterKeys { it in BACKUP_THEME_KEYS }
