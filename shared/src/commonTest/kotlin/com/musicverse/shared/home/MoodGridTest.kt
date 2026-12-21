package com.musicverse.shared.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MoodGridTest {
    private fun m(
        id: String,
        span: Int,
        tall: Boolean = false,
    ) = HomeMood(id, id, "", span, tall, 0, 0, MoodShape.Dots)

    private fun List<MoodCell>.at(id: String) = first { it.mood.id == id }.let { listOf(it.row, it.column, it.columnSpan, it.rowSpan) }

    @Test
    fun defaultCatalogFillsExactlyThreeRows() {
        val cells = placeMoodGrid(HOME_MOODS)
        assertEquals(HOME_MOODS.size, cells.size)
        assertEquals(listOf(0, 0, 4, 1), cells.at("santai"))
        assertEquals(listOf(0, 4, 2, 2), cells.at("fokus"))
        assertEquals(listOf(1, 0, 2, 1), cells.at("nightdrive"))
        assertEquals(listOf(1, 2, 2, 1), cells.at("gaspol"))
        // Kotak 6 lebar tidak muat di sisa baris 2 (kolom 4-5 milik kotak tinggi): turun ke baris 3.
        assertEquals(listOf(2, 0, 6, 1), cells.at("galau"))
    }

    @Test
    fun noTwoCellsOverlap() {
        val cells = placeMoodGrid(HOME_MOODS)
        val used = HashSet<Pair<Int, Int>>()
        for (cell in cells) {
            for (r in cell.row until cell.row + cell.rowSpan) {
                for (c in cell.column until cell.column + cell.columnSpan) {
                    assertTrue(used.add(r to c), "tumpang tindih di $r,$c")
                }
            }
        }
    }

    @Test
    fun cursorNeverMovesBackwardSoEarlierGapsStayEmpty() {
        // 4 lebar lalu 3 lebar: 3 tidak muat di sisa 2 kolom -> baris berikutnya; sisa 2 kolom baris 1 tetap kosong,
        // dan kotak 2 lebar sesudahnya TIDAK mengisinya (CSS tanpa `dense`).
        val cells = placeMoodGrid(listOf(m("a", 4), m("b", 3), m("c", 2)))
        assertEquals(listOf(0, 0, 4, 1), cells.at("a"))
        assertEquals(listOf(1, 0, 3, 1), cells.at("b"))
        assertEquals(listOf(1, 3, 2, 1), cells.at("c"))
    }

    @Test
    fun itemsThatDoNotFitTheFixedRowsAreDropped() {
        val cells = placeMoodGrid(listOf(m("a", 6), m("b", 6), m("c", 6), m("d", 6)))
        assertEquals(listOf("a", "b", "c"), cells.map { it.mood.id })
    }

    @Test
    fun tallItemNeedsTwoFreeRows() {
        val cells = placeMoodGrid(listOf(m("a", 6), m("b", 6), m("t", 2, tall = true)), rows = 3)
        assertEquals(0, cells.count { it.mood.id == "t" })
    }
}
