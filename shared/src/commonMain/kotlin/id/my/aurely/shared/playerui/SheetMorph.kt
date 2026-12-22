package id.my.aurely.shared.playerui

data class MorphBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

data class MorphRadii(
    val topStart: Float,
    val topEnd: Float,
    val bottomEnd: Float,
    val bottomStart: Float,
)

data class SheetMorph(
    val box: MorphBox,
    val radii: MorphRadii,
    val bgAlpha: Float,
)

const val SHEET_MORPH_BG_OPAQUE_AT: Float = 0.06f

const val SHEET_HANDOFF_AT: Float = 0.002f

const val SHEET_GHOST_GONE_AT: Float = 0.3f

fun sheetMorph(
    p: Float,
    mini: MorphBox?,
    miniRadii: MorphRadii,
    width: Float,
    height: Float,
    travel: Float,
    density: Float,
): SheetMorph {
    val t = clamp01(p)
    if (mini == null) {
        val r = fullSheetRadius(t) * density
        return SheetMorph(
            box = MorphBox(0f, sheetOffsetY(t, travel), width, height),
            radii = MorphRadii(r, r, 0f, 0f),
            bgAlpha = sheetBgAlpha(t, false),
        )
    }
    fun lerp(
        a: Float,
        b: Float,
    ) = a + (b - a) * t
    return SheetMorph(
        box = MorphBox(lerp(mini.left, 0f), lerp(mini.top, 0f), lerp(mini.right, width), lerp(mini.bottom, height)),
        radii =
            MorphRadii(
                lerp(miniRadii.topStart, 0f),
                lerp(miniRadii.topEnd, 0f),
                lerp(miniRadii.bottomEnd, 0f),
                lerp(miniRadii.bottomStart, 0f),
            ),
        bgAlpha = sheetBgAlpha(t, true),
    )
}

private fun smooth01(x: Float): Float {
    val c = clamp01(x)
    return c * c * (3f - 2f * c)
}

fun sheetBgAlpha(
    p: Float,
    hasMiniCard: Boolean,
): Float = if (hasMiniCard) smooth01(p / SHEET_MORPH_BG_OPAQUE_AT) else fullBgAlpha(p)

fun sheetSurfaceBlend(p: Float): Float = smooth01(p / 0.7f)

fun sheetEdgeAlpha(p: Float): Float = 1f - smooth01((p - 0.7f) / 0.3f)

fun sheetGhostAlpha(p: Float): Float = 1f - smooth01(p / SHEET_GHOST_GONE_AT)
