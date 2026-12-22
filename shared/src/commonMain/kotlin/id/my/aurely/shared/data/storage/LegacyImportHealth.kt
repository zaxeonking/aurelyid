package id.my.aurely.shared.data.storage

import id.my.aurely.shared.core.error.StorageHealth

fun libraryHealthOf(reports: List<KeyImportReport>): StorageHealth =
    if (reports.any { it.key in LIBRARY_HEALTH_KEYS && (it.status == KeyImportStatus.Recovered || it.status == KeyImportStatus.Corrupt) }) {
        StorageHealth.Recovered
    } else {
        StorageHealth.Ok
    }

private val LIBRARY_HEALTH_KEYS = setOf(LegacyKeys.LIBRARY, LegacyKeys.RECENT)

fun LegacyImportOutcome.libraryHealth(): StorageHealth =
    when (this) {
        is LegacyImportOutcome.Imported -> libraryHealthOf(reports)
        is LegacyImportOutcome.Merged -> libraryHealthOf(reports)
        LegacyImportOutcome.AlreadyImported, LegacyImportOutcome.NoLegacyFile -> StorageHealth.Ok
    }
