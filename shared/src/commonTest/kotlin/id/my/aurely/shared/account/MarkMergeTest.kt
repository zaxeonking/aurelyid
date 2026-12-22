package id.my.aurely.shared.account

import id.my.aurely.shared.account.sync.mergeMarks
import kotlin.test.Test
import kotlin.test.assertEquals

class MarkMergeTest {
    @Test
    fun syncPertamaMenggabungkanDuaPerangkat() =
        assertEquals(setOf("a", "b"), mergeMarks(setOf("a"), setOf("b"), emptySet()))

    @Test
    fun lepasTandaIkutTersinkron() {
        assertEquals(setOf("b"), mergeMarks(setOf("b"), setOf("a", "b"), setOf("a", "b")))
        assertEquals(setOf("b"), mergeMarks(setOf("a", "b"), setOf("b"), setOf("a", "b")))
    }

    @Test
    fun cloudTanpaNilaiTidakMenghapus() =
        assertEquals(setOf("a"), mergeMarks(setOf("a"), null, setOf("a")))
}
