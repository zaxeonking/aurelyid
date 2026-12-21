package com.musicverse.shared.data.storage

import com.musicverse.shared.core.error.StorageHealth
import kotlin.test.Test
import kotlin.test.assertEquals

class LegacyImportHealthTest {
    private fun r(
        key: String,
        status: KeyImportStatus,
    ) = KeyImportReport(key, status, 0)

    @Test
    fun cleanAndMissingAreOk() {
        assertEquals(StorageHealth.Ok, libraryHealthOf(emptyList()))
        assertEquals(
            StorageHealth.Ok,
            libraryHealthOf(listOf(r(LegacyKeys.LIBRARY, KeyImportStatus.Imported), r(LegacyKeys.RECENT, KeyImportStatus.Missing))),
        )
    }

    @Test
    fun recoveredOrCorruptLibraryKeysAreRecovered() {
        assertEquals(StorageHealth.Recovered, libraryHealthOf(listOf(r(LegacyKeys.LIBRARY, KeyImportStatus.Recovered))))
        assertEquals(StorageHealth.Recovered, libraryHealthOf(listOf(r(LegacyKeys.RECENT, KeyImportStatus.Corrupt))))
    }

    @Test
    fun otherKeysDoNotCount() {
        assertEquals(
            StorageHealth.Ok,
            libraryHealthOf(listOf(r(LegacyKeys.MY_PLAYLISTS, KeyImportStatus.Recovered), r(LegacyKeys.DOWNLOADS, KeyImportStatus.Corrupt))),
        )
    }

    @Test
    fun outcomesWithoutReportsAreOk() {
        assertEquals(StorageHealth.Ok, LegacyImportOutcome.AlreadyImported.libraryHealth())
        assertEquals(StorageHealth.Ok, LegacyImportOutcome.NoLegacyFile.libraryHealth())
    }
}
