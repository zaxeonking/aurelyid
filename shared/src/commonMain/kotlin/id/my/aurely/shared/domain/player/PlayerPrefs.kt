package id.my.aurely.shared.domain.player

val CROSSFADE_OPTIONS_S: List<Int> = listOf(0, 3, 5, 8, 12)

const val DEFAULT_CROSSFADE_S: Int = 0

data class PlayerPrefs(
    val shuffle: Boolean = true,
    val repeat: RepeatMode = RepeatMode.Off,
    val crossfadeSeconds: Int = DEFAULT_CROSSFADE_S,
)

fun sanitizeCrossfadeSeconds(seconds: Int): Int = if (seconds in CROSSFADE_OPTIONS_S) seconds else 0
