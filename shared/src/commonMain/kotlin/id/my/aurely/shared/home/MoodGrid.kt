package id.my.aurely.shared.home

const val MOOD_GRID_COLUMNS = 6
const val MOOD_GRID_ROWS = 3

data class MoodCell(
    val mood: HomeMood,
    val row: Int,
    val column: Int,
    val columnSpan: Int,
    val rowSpan: Int,
)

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
