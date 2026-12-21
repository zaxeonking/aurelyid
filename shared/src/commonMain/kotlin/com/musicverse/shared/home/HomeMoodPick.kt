package com.musicverse.shared.home

/**
 * Pemilih kotak "Pilih suasanamu" di Beranda. Bentuk grid tetap ([HOME_MOODS]: lebar/tinggi tiap posisi); yang
 * berubah adalah suasana yang mengisi tiap posisi, menurut jam dan selera ([TasteProfile.keywords]). Posisi pertama
 * (terlebar) diisi suasana paling cocok.
 */
private class MoodRule(
    val id: String,
    val hint: String,
    val hours: Set<Int>,
    val keywords: List<String>,
)

private val MOOD_RULES: List<MoodRule> =
    listOf(
        // Lima suasana bawaan (urutan = pemenang seri).
        MoodRule("santai", "Slow and warm", (14..19).toSet(), listOf("acoustic", "lofi", "jazz", "folk", "indie")),
        MoodRule("fokus", "No distractions", (8..16).toSet(), listOf("lofi", "classical", "jazz")),
        MoodRule(
            "nightdrive",
            "Quiet roads, city lights",
            (21..23).toSet() + (0..3),
            listOf("electro", "dance", "hip hop"),
        ),
        MoodRule(
            "gaspol",
            "Pick up the tempo",
            setOf(6, 7, 8, 16, 17, 18),
            listOf("rock", "metal", "hip hop", "dance"),
        ),
        MoodRule("galau", "For the heartbroken", (22..23).toSet() + (0..2), listOf("indie", "pop", "acoustic")),
        // Tambahan.
        MoodRule("pagi", "Start the day gently", (5..10).toSet(), listOf("acoustic", "folk", "pop")),
        MoodRule("malam", "Late, slow and low", (22..23).toSet() + (0..4), listOf("lofi", "r&b", "jazz")),
        MoodRule("hujan", "Grey skies, warm songs", emptySet(), listOf("indie", "acoustic", "folk")),
        MoodRule("pesta", "Turn it up", (19..23).toSet(), listOf("dance", "koplo", "dangdut", "hip hop", "pop")),
        MoodRule("jalan", "Windows down", setOf(7, 8, 15, 16, 17, 18), listOf("rock", "pop", "folk")),
        MoodRule("nostalgia", "Songs from back then", emptySet(), listOf("pop", "rock")),
        MoodRule("romantis", "For two", (18..22).toSet(), listOf("pop", "r&b", "acoustic", "jazz")),
        MoodRule("tidur", "Wind down", (21..23).toSet() + (0..1), listOf("classical", "lofi", "acoustic")),
    )

private val DEFAULT_IDS = HOME_MOODS.map { it.id }.toSet()
private const val HOUR_FIT = 1.0
private const val TASTE_FIT = 0.9
private const val DEFAULT_PRIOR = 0.15

/** Kotak suasana untuk [hour] (0..23) dan [taste]; selalu sebanyak [HOME_MOODS], tiap posisi mewarisi lebar/tinggi. */
fun personalizedHomeMoods(
    taste: TasteProfile,
    hour: Int,
): List<HomeMood> {
    val h = hour.coerceIn(0, 23)
    val scored =
        MOOD_RULES.mapIndexedNotNull { index, rule ->
            val base = HOME_MOODS.firstOrNull { it.id == rule.id } ?: moodAsHome(rule) ?: return@mapIndexedNotNull null
            val tasteFit = if (taste.isWarm) rule.keywords.maxOfOrNull { taste.keywords[it] ?: 0.0 } ?: 0.0 else 0.0
            val score =
                (if (h in rule.hours) HOUR_FIT else 0.0) + TASTE_FIT * tasteFit +
                    (if (rule.id in DEFAULT_IDS) DEFAULT_PRIOR else 0.0)
            Triple(base, score, index)
        }
    val ranked = scored.sortedWith(compareByDescending<Triple<HomeMood, Double, Int>> { it.second }.thenBy { it.third })
    return HOME_MOODS.mapIndexed { slot, geometry ->
        val pick = ranked[slot].first
        pick.copy(span = geometry.span, tall = geometry.tall)
    }
}

/** Suasana tambahan memakai warna dan bentuk dari [MOODS] (yang tab Jelajah pakai) dengan petunjuk sendiri. */
private fun moodAsHome(rule: MoodRule): HomeMood? =
    moodById(rule.id)?.let { HomeMood(it.id, it.title, rule.hint, 2, false, it.from, it.to, it.shape) }
