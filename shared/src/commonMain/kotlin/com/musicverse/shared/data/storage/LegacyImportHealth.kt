package com.musicverse.shared.data.storage

import com.musicverse.shared.core.error.StorageHealth

/**
 * Kondisi data Koleksi dari laporan impor (legacy `mergeHealth(saved.health, recent.health)`): kunci Koleksi dan Baru
 * diputar yang `Recovered` (entri rusak dibuang) atau `Corrupt` (seluruh nilai diabaikan) = [StorageHealth.Recovered];
 * `Missing` bukan masalah. Kunci lain (Playlist saya, unduhan, log) tidak ikut: bar di Pustaka menyebut data Koleksi.
 */
fun libraryHealthOf(reports: List<KeyImportReport>): StorageHealth =
    if (reports.any { it.key in LIBRARY_HEALTH_KEYS && (it.status == KeyImportStatus.Recovered || it.status == KeyImportStatus.Corrupt) }) {
        StorageHealth.Recovered
    } else {
        StorageHealth.Ok
    }

private val LIBRARY_HEALTH_KEYS = setOf(LegacyKeys.LIBRARY, LegacyKeys.RECENT)

/** Kondisi Koleksi dari hasil satu kali impor/gabung; hasil tanpa laporan (penanda sudah ada, tanpa berkas) = Ok. */
fun LegacyImportOutcome.libraryHealth(): StorageHealth =
    when (this) {
        is LegacyImportOutcome.Imported -> libraryHealthOf(reports)
        is LegacyImportOutcome.Merged -> libraryHealthOf(reports)
        LegacyImportOutcome.AlreadyImported, LegacyImportOutcome.NoLegacyFile -> StorageHealth.Ok
    }
