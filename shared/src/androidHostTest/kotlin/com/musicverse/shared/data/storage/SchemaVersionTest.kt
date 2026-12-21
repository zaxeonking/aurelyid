package com.musicverse.shared.data.storage

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.musicverse.shared.db.MusicVerseDb
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `1.sqm` (tabel `remote_link`) hanya dianggap bila diletakkan di tempat yang benar. Bila berkas salah tempat,
 * SQLDelight mengabaikannya diam-diam: versi skema tetap 1 dan instalasi lama jatuh saat membuka tautan sinkron.
 * Tes ini menggagalkan build dalam kasus itu.
 */
class SchemaVersionTest {
    @Test
    fun versiSkemaDuaKarenaAdaMigrasiSatuSqm() {
        assertEquals(2L, MusicVerseDb.Schema.version)
    }

    @Test
    fun skemaBaruMembuatTabelRemoteLink() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        MusicVerseDb.Schema.create(driver)
        val count =
            driver
                .executeQuery(
                    null,
                    "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'remote_link'",
                    { cursor ->
                        cursor.next()
                        QueryResult.Value(cursor.getLong(0))
                    },
                    0,
                ).value
        assertEquals(1L, count)
        driver.close()
    }
}
