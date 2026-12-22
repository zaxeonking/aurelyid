package id.my.aurely.shared.data.storage

import id.my.aurely.shared.core.error.StorageHealth
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.dto.parseJsonText
import id.my.aurely.shared.data.stored.StoredRead
import id.my.aurely.shared.data.stored.readDownloads
import id.my.aurely.shared.data.stored.readPlayLog
import id.my.aurely.shared.data.stored.readPlayerPrefs
import id.my.aurely.shared.data.stored.readPlayerSession
import id.my.aurely.shared.data.stored.readRecentPlays
import id.my.aurely.shared.data.stored.readSavedPlaylists
import id.my.aurely.shared.data.stored.readSavedPositionAt
import id.my.aurely.shared.data.stored.readUserPlaylists
import id.my.aurely.shared.domain.download.Download
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.history.RecentPlay
import id.my.aurely.shared.domain.player.PlayerPrefs
import id.my.aurely.shared.domain.player.SavedSession
import id.my.aurely.shared.domain.playlist.SavedPlaylist
import id.my.aurely.shared.domain.playlist.UserPlaylist
import kotlinx.serialization.json.JsonElement

enum class KeyImportStatus {
    Imported,

    Recovered,

    Missing,

    Corrupt,
}

data class KeyImportReport(
    val key: String,
    val status: KeyImportStatus,
    val count: Int,
)

data class LegacyImportResult(
    val savedPlaylists: List<SavedPlaylist>,
    val recentPlays: List<RecentPlay>,
    val userPlaylists: List<UserPlaylist>,
    val playLog: List<PlayLogEntry>,
    val downloadsIndex: List<Download>,
    val playerPrefs: PlayerPrefs,
    val session: SavedSession?,

    val sessionPositionSavedAtMs: Long,
    val settings: Map<String, String>,
    val flags: Map<String, String>,
    val derived: Map<String, String>,
    val reports: List<KeyImportReport>,
    val droppedCache: Int,
    val droppedDiagnostic: Int,
    val droppedForeign: Int,
) {
    val isEmpty: Boolean
        get() =
            savedPlaylists.isEmpty() && recentPlays.isEmpty() && userPlaylists.isEmpty() && playLog.isEmpty() &&
                session == null && settings.isEmpty()
}

private const val NOT_JSON = "legacy_value_not_json"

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
