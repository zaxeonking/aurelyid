package id.my.aurely.shared.theme

const val ICON_DEFAULT_ID: String = "amoled"

val LauncherIconIds: List<String> = ThemePresets.map { it.id }.filter { it != "verse" }

data class SplashColors(
    val bg: String,
    val accent: String,
    val ink: String,
)

private fun hex6(rgb: Int): String = "#" + (rgb and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')

fun splashColorsFor(
    state: ThemeState,
    systemLight: Boolean,
): SplashColors {
    val mode = resolveMode(state, systemLight)
    val base = resolveColors(state, mode)
    val tokens = deriveTokens(base.accent, base.bg, mode)
    return SplashColors(bg = tokens.bgHex.uppercase(), accent = hex6(tokens.accent), ink = hex6(tokens.ink))
}

fun iconIdFor(state: ThemeState): String {
    if (!state.isCustom) return if (ThemePresets.any { it.id == state.preset }) state.preset else ICON_DEFAULT_ID
    val target = hexToRgb(state.customAccent)
    var best = ICON_DEFAULT_ID
    var bestDist = Double.POSITIVE_INFINITY
    for (p in ThemePresets) {
        val c = hexToRgb(p.accent)
        val d = 2 * sq(c.r - target.r) + 4 * sq(c.g - target.g) + 3 * sq(c.b - target.b)
        if (d < bestDist) {
            bestDist = d
            best = p.id
        }
    }
    return best
}

private fun sq(v: Double): Double = v * v

fun targetIconId(
    state: ThemeState,
    follows: Boolean,
): String = if (follows) iconIdFor(state) else ICON_DEFAULT_ID
