package com.musicverse.shared.home

/** Jumlah kolom grid "Jelajah suasana" (legacy `grid-cols-6`) dan baris tetapnya (`grid-rows-[repeat(3,...)]`). */
const val MOOD_GRID_COLUMNS = 6
const val MOOD_GRID_ROWS = 3

/** Posisi satu kotak suasana; baris/kolom berbasis 0. */
data class MoodCell(
    val mood: HomeMood,
    val row: Int,
    val column: Int,
    val columnSpan: Int,
    val rowSpan: Int,
)

/**
 * Penempatan otomatis CSS grid (aliran baris, tanpa `dense`) untuk [moods], karena Compose tidak punya grid:
 * kursor maju baris demi baris; tiap kotak ditaruh di sel kosong pertama pada/setelah kursor yang muat
 * ([HomeMood.span] lebar, 2 baris bila [HomeMood.tall]); kursor TIDAK pernah mundur, jadi sel kosong di belakang
 * tidak diisi kotak berikutnya (sama dengan perilaku CSS bawaan). Kotak yang tidak muat di [rows] baris dibuang
 * (legacy: akan membuat baris implisit setinggi otomatis; katalog bawaan muat persis 3 baris).
 */
fun placeMoodGrid(
    moods: List<HomeMood>,
    columns: Int = MOOD_GRID_COLUMNS,
    rows: Int = MOOD_GRID_ROWS,
): List<MoodCell> {
    val taken = Array(rows) { BooleanArray(columns) }
    val out = ArrayList<MoodCell>()
    var cursorRow = 0
    var cursorCol = 0
    for (mood in moods) {
        val width = mood.span.coerceIn(1, columns)
        val height = if (mood.tall) 2 else 1
        var placed = false
        var r = cursorRow
        var c = cursorCol
        while (r + height <= rows && !placed) {
            if (c + width <= columns && fits(taken, r, c, width, height)) {
                mark(taken, r, c, width, height)
                out += MoodCell(mood, r, c, width, height)
                cursorRow = r
                cursorCol = c + width
                placed = true
            } else {
                c += 1
                if (c + width > columns) {
                    r += 1
                    c = 0
                }
            }
        }
    }
    return out
}

private fun fits(
    taken: Array<BooleanArray>,
    row: Int,
    col: Int,
    width: Int,
    height: Int,
): Boolean {
    for (r in row until row + height) for (c in col until col + width) if (taken[r][c]) return false
    return true
}

private fun mark(
    taken: Array<BooleanArray>,
    row: Int,
    col: Int,
    width: Int,
    height: Int,
) {
    for (r in row until row + height) for (c in col until col + width) taken[r][c] = true
}
