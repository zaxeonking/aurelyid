package id.my.aurely.shared.home

data class FallbackCover(
    val from: Long,
    val to: Long,
    val shape: MoodShape?,
)

private val PALETTES: List<Pair<Long, Long>> =
    listOf(
        0xFF762F43L to 0xFF24121A,
        0xFFff9a3cL to 0xFF8a2f12L,
        0xFF4f7cffL to 0xFF10204fL,
        0xFFff4d6dL to 0xFF4a0f22L,
        0xFFe8c547L to 0xFF5c4a08L,
        0xFF9b5de5L to 0xFF2a0f4fL,
        0xFF00c2b8L to 0xFF063f3cL,
        0xFFf15bb5L to 0xFF4f0c37L,
    )

private val SHAPES = listOf(MoodShape.Rings, MoodShape.Bars, MoodShape.Sun, MoodShape.Dots)

fun fallbackCover(seed: String): FallbackCover {
    val h = hashOf(seed)
    val (from, to) = PALETTES[(h % PALETTES.size).toInt()]
    val index = (h.toInt() shr 3) % SHAPES.size
    return FallbackCover(from, to, if (index < 0) null else SHAPES[index])
}
