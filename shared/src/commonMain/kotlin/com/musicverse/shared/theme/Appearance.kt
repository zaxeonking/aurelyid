package com.musicverse.shared.theme

/**
 * Tampilan di luar layar aplikasi yang ikut tema (padanan `native/appearance.ts` legacy):
 *  1. Layar pembuka (splash): latar, batang logo, dan nama memakai warna tema.
 *  2. Latar jendela native, supaya tema terang tidak diawali kedipan gelap.
 *  3. Ikon peluncur (opsional): satu ikon per tema siap pakai; tema Kustom memakai tema siap pakai yang aksennya
 *     paling dekat.
 * Aksen dinamis (ikut sampul lagu) sengaja diabaikan di sini: splash dan ikon tidak boleh berubah tiap ganti lagu.
 * Murni (tanpa Android) supaya bisa diuji.
 */

/** Ikon bawaan APK (varian "amoled" = hitam + logo putih, sejak 20 Des 2026; dulu "hijau") dan ikon saat "Ikon ikut tema" mati. Harus sama dengan alias manifest yang `enabled` bawaan. */
const val ICON_DEFAULT_ID: String = "amoled"

/**
 * Id ikon peluncur = `native/android/icon-presets.json` legacy: 15 id, SEMUA preset kecuali `verse` (keputusan pemilik
 * K3 / D25-6: `verse` tanpa varian, jadi memilihnya tidak mengubah ikon). Daftar yang sama dipakai alias manifest
 * (`MvIcon_<id>`) dan res (`ic_launcher_<id>`).
 */
val LauncherIconIds: List<String> = ThemePresets.map { it.id }.filter { it != "verse" }

/** Warna layar pembuka, semuanya `#RRGGBB` huruf besar. */
data class SplashColors(
    val bg: String,
    val accent: String,
    val ink: String,
)

private fun hex6(rgb: Int): String = "#" + (rgb and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')

/** Warna splash untuk tema ini (aksen sudah disesuaikan kontrasnya dengan latar, sama seperti di aplikasi). */
fun splashColorsFor(
    state: ThemeState,
    systemLight: Boolean,
): SplashColors {
    val mode = resolveMode(state, systemLight)
    val base = resolveColors(state, mode)
    val tokens = deriveTokens(base.accent, base.bg, mode)
    return SplashColors(bg = tokens.bgHex.uppercase(), accent = hex6(tokens.accent), ink = hex6(tokens.ink))
}

/**
 * Id ikon untuk tema ini: preset sendiri, atau preset dengan aksen terdekat untuk tema Kustom. Sama dengan legacy,
 * hasilnya bisa `verse` (bukan id ikon); pemanggil mengabaikan id yang tidak ada di [LauncherIconIds], sehingga ikon
 * tidak berubah.
 */
fun iconIdFor(state: ThemeState): String {
    if (!state.isCustom) return if (ThemePresets.any { it.id == state.preset }) state.preset else ICON_DEFAULT_ID
    val target = hexToRgb(state.customAccent)
    var best = ICON_DEFAULT_ID
    var bestDist = Double.POSITIVE_INFINITY
    for (p in ThemePresets) {
        val c = hexToRgb(p.accent)
        // Jarak berbobot (mata lebih peka pada hijau), sama dengan legacy.
        val d = 2 * sq(c.r - target.r) + 4 * sq(c.g - target.g) + 3 * sq(c.b - target.b)
        if (d < bestDist) {
            bestDist = d
            best = p.id
        }
    }
    return best
}

private fun sq(v: Double): Double = v * v

/** Ikon yang harus aktif: ikon tema bila [follows], selain itu ikon bawaan. */
fun targetIconId(
    state: ThemeState,
    follows: Boolean,
): String = if (follows) iconIdFor(state) else ICON_DEFAULT_ID
