package com.musicverse.shared.data.storage

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome

/** Hasil satu kali menjalankan impor otomatis (D10-3 a). */
sealed interface LegacyImportOutcome {
    /** Penanda impor sudah ada: tidak membaca berkas, tidak menulis. */
    data object AlreadyImported : LegacyImportOutcome

    /** Berkas cermin legacy tidak ada (pengguna baru): tidak ada yang ditulis, penanda TIDAK dibuat. */
    data object NoLegacyFile : LegacyImportOutcome

    /** Berhasil. [reports] = status per kunci (tanpa isi data), untuk log/UI. */
    data class Imported(
        val counts: LegacyImportCounts,
        val reports: List<KeyImportReport>,
    ) : LegacyImportOutcome

    /** Penggabungan (D10-5) berhasil: hanya yang baru ditambah, tanpa duplikat. */
    data class Merged(
        val counts: LegacyMergeCounts,
        val reports: List<KeyImportReport>,
    ) : LegacyImportOutcome
}

/**
 * Impor otomatis sekali saat peluncuran (D10-3 a): penanda ada -> selesai; berkas tidak ada -> selesai tanpa
 * penanda; berkas ada -> parse, ubah ke domain, tulis dalam satu transaksi, buat penanda.
 *
 * Berkas rusak = `Err(BadResponse)` dan TIDAK ada penanda, jadi peluncuran berikutnya mencoba lagi (berkas legacy
 * tidak pernah dihapus atau diubah). [readLegacyFile] mengembalikan isi berkas atau null bila tidak ada; membaca
 * dari penyimpanan = urusan platform (Android: `getExternalFilesDir(null)/data/musicverse-data.json` **[I]**).
 */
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

/**
 * Impor ulang manual (tombol di Pengaturan, D10-3/D10-5): GABUNG, bukan ganti. Berkas tidak ada = `NoLegacyFile`;
 * berkas rusak = `Err`. Bila impor pertama belum pernah jalan (penanda tidak ada), melakukan impor penuh seperti
 * [runLegacyImport]. Selain itu menambah hanya data yang belum ada ([LegacyImportWriter.merge]); idempoten.
 */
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

/**
 * Pulihkan dari berkas cadangan ([parseBackupFile]; teks dari [BackupExporter] atau berkas `.json` di folder `backup` legacy).
 * SELALU GABUNG tanpa duplikat, bukan ganti (legacy `applyBackup` mengganti semua data; keputusan D10-5 berlaku, lihat
 * `10-storage.md` S31).
 *
 * Sengaja TIDAK memakai [runLegacyMerge]: bila penanda impor pertama belum ada, fungsi itu jatuh ke impor penuh
 * ([LegacyImportWriter.write]) yang memakai INSERT biasa dan menabrak baris yang sudah ada (mis. Baru diputar atau
 * playlist yang sudah dibuat di aplikasi baru), sehingga pemulihan gagal dengan `SQLiteConstraintException`. Cadangan
 * tidak membawa sesi/preferensi pemutar (lihat [isBackupKey]), jadi penggabungan sudah cukup, dan juga benar untuk
 * basis data kosong.
 */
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
    // Kunci tema hidup di SharedPreferences (diterapkan platform lewat [backupThemeItems]), bukan di `kv`.
    val result = importLegacyData(export.copy(items = export.items - BACKUP_THEME_KEYS - GUEST_PROFILE_BACKUP_KEY))
    val merged =
        when (val m = writer.merge(result, nowMs)) {
            is Outcome.Err -> return m
            is Outcome.Ok -> m.value
        }
    // Pengaturan di cadangan MENIMPA nilai perangkat (penggabung hanya mengisi kunci yang belum ada).
    for ((key, value) in export.items) {
        if (isBackupOverwriteKey(key)) store.set(key, value)
    }
    return Outcome.Ok(LegacyImportOutcome.Merged(merged, result.reports))
}
