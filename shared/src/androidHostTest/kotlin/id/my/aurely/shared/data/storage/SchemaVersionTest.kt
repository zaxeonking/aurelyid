package id.my.aurely.shared.data.storage

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import id.my.aurely.shared.db.AurelyDb
import kotlin.test.Test
import kotlin.test.assertEquals

class SchemaVersionTest {
    @Test
    fun versiSkemaDuaKarenaAdaMigrasiSatuSqm() {
        assertEquals(2L, AurelyDb.Schema.version)
    }

    @Test
    fun skemaBaruMembuatTabelRemoteLink() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        AurelyDb.Schema.create(driver)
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
