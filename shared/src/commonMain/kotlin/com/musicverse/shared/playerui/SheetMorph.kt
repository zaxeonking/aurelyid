package com.musicverse.shared.playerui

/*
 * Morph kotak pemutar penuh <-> kartu mini player. Kotak lapisan penuh diklip ke persegi panjang yang
 * berinterpolasi dari kartu mini (progres 0: posisi, ukuran, dan sudut daun sama persis) ke layar penuh (progres 1).
 * Murni (satuan piksel); Compose hanya membaca angkanya di fase gambar.
 */

/** Kotak di koordinat lapisan (px). */
data class MorphBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/** Radius sudut (px) searah jarum jam dari kiri-atas. */
data class MorphRadii(
    val topStart: Float,
    val topEnd: Float,
    val bottomEnd: Float,
    val bottomStart: Float,
)

data class SheetMorph(
    val box: MorphBox,
    val radii: MorphRadii,
    /** Kepekatan latar pemutar penuh di dalam [box]. */
    val bgAlpha: Float,
)

/** Progres tempat latar sudah pekat penuh pada morph kartu; di bawahnya kartu mini asli tembus (serah-terima halus). */
const val SHEET_MORPH_BG_OPAQUE_AT: Float = 0.06f

/**
 * Progres tempat kartu mini ASLI menyerahkan tampilan ke lapisan morph (legacy `visibility: hidden` saat p > 0,002,
 * sama dengan aturan sampul). Di bawah angka ini hanya kartu asli yang terlihat; di atasnya hanya lapisan morph
 * (kotak + isi) yang terlihat. Tidak pernah keduanya sekaligus, jadi tidak ada kotak dan isi ganda.
 */
const val SHEET_HANDOFF_AT: Float = 0.002f

/** Progres tempat isi kartu mini di puncak kotak sudah hilang. */
const val SHEET_GHOST_GONE_AT: Float = 0.3f

/**
 * Bentuk lapisan untuk progres [p] (0 = kartu mini, 1 = layar penuh). [mini] = kartu mini di koordinat lapisan, `null`
 * bila mini bukan kartu (disc/belum terukur): jatuh ke perilaku lama (lapisan penuh meluncur dari bawah sejauh
 * [travel], sudut atas [FULL_SHEET_RADIUS] * [density]).
 */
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

/** Kepekatan latar: morph kartu = naik halus sampai [SHEET_MORPH_BG_OPAQUE_AT]; tanpa kartu = [fullBgAlpha] lama. */
fun sheetBgAlpha(
    p: Float,
    hasMiniCard: Boolean,
): Float = if (hasMiniCard) smooth01(p / SHEET_MORPH_BG_OPAQUE_AT) else fullBgAlpha(p)

/** 0 = warna kartu mini, 1 = latar pemutar penuh. */
fun sheetSurfaceBlend(p: Float): Float = smooth01(p / 0.7f)

/** Kepekatan garis tepi kotak: utuh sampai 70% perjalanan, hilang saat penuh. */
fun sheetEdgeAlpha(p: Float): Float = 1f - smooth01((p - 0.7f) / 0.3f)

/** Kepekatan isi kartu mini yang terbawa naik. */
fun sheetGhostAlpha(p: Float): Float = 1f - smooth01(p / SHEET_GHOST_GONE_AT)
