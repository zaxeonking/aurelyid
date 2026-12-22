package id.my.aurely.shared.data.storage

import id.my.aurely.shared.core.error.MvError
import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome

sealed interface LegacyImportOutcome {
    data object AlreadyImported : LegacyImportOutcome

    data object NoLegacyFile : LegacyImportOutcome

    data class Imported(
        val counts: LegacyImportCounts,
        val reports: List<KeyImportReport>,
    ) : LegacyImportOutcome

    data class Merged(
        val counts: LegacyMergeCounts,
        val reports: List<KeyImportReport>,
    ) : LegacyImportOutcome
}

suspend fun runLegacyImport(
    store: KeyValueStore,
    writer: LegacyImportWriter,
    nowMs: Long,
    parse: (String) -> Outcome<LegacyExport, MvError.BadResponse> = ::parseLegacyDataFile,
    readLegacyFile: suspend () -> String?,
): AppResult<LegacyImportOutcome> {
    if (store.get(LEGACY_IMPORT_MARKER_KEY) != null) return Outcome.Ok(LegacyImportOutcome.AlreadyImported)
    val text = readLegacyFile() ?: return Outcome.Ok(LegacyImportOutcome.NoLegacyFile)

    val export =
        when (val parsed = parse(text)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    val result = importLegacyData(export)
    return when (val written = writer.write(result, nowMs)) {
        is Outcome.Err -> written
        is Outcome.Ok ->
            Outcome.Ok(
                when (val w = written.value) {
                    LegacyImportWrite.AlreadyImported -> LegacyImportOutcome.AlreadyImported
                    is LegacyImportWrite.Written -> LegacyImportOutcome.Imported(w.counts, result.reports)
                },
            )
    }
}

suspend fun runLegacyMerge(
    store: KeyValueStore,
    writer: LegacyImportWriter,
    nowMs: Long,
    parse: (String) -> Outcome<LegacyExport, MvError.BadResponse> = ::parseLegacyDataFile,
    readLegacyFile: suspend () -> String?,
): AppResult<LegacyImportOutcome> {
    if (store.get(LEGACY_IMPORT_MARKER_KEY) == null) return runLegacyImport(store, writer, nowMs, parse, readLegacyFile)
    val text = readLegacyFile() ?: return Outcome.Ok(LegacyImportOutcome.NoLegacyFile)

    val export =
        when (val parsed = parse(text)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    val result = importLegacyData(export)
    return when (val merged = writer.merge(result, nowMs)) {
        is Outcome.Err -> merged
        is Outcome.Ok -> Outcome.Ok(LegacyImportOutcome.Merged(merged.value, result.reports))
    }
}

suspend fun runBackupRestore(
    store: KeyValueStore,
    writer: LegacyImportWriter,
    nowMs: Long,
    backupText: String,
): AppResult<LegacyImportOutcome> {
    val export =
        when (val parsed = parseBackupFile(backupText)) {
            is Outcome.Err -> return parsed
            is Outcome.Ok -> parsed.value
        }
    val result = importLegacyData(export.copy(items = export.items - BACKUP_THEME_KEYS - GUEST_PROFILE_BACKUP_KEY))
    val merged =
        when (val m = writer.merge(result, nowMs)) {
            is Outcome.Err -> return m
            is Outcome.Ok -> m.value
        }
    for ((key, value) in export.items) {
        if (isBackupOverwriteKey(key)) store.set(key, value)
    }
    return Outcome.Ok(LegacyImportOutcome.Merged(merged, result.reports))
}
