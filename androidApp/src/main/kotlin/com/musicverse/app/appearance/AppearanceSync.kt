package com.musicverse.app.appearance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.musicverse.shared.theme.ThemeState
import com.musicverse.shared.theme.splashColorsFor
import com.musicverse.shared.theme.targetIconId
import kotlinx.coroutines.delay

/** Ikon diganti setelah tema "tenang" sebentar: mengganti alias membuat peluncur memuat ulang ikon (legacy `ICON_DEBOUNCE_MS`). */
private const val ICON_DEBOUNCE_MS = 1500L

private class Last<T>(var value: T)

/**
 * Mengirim tampilan yang ikut tema ke sisi native (padanan `pushAppearance` legacy). Pasang sekali di akar.
 *  - Latar jendela: ditulis segera tiap tema berubah; dipakai `MainActivity` sejak frame pertama pembukaan berikutnya.
 *  - Ikon peluncur: [iconFollows] menyala = ikon tema, mati = ikon bawaan. Ganti tema menunggu [ICON_DEBOUNCE_MS] tenang;
 *    menyalakan/mematikan saklar langsung (kecuali pada komposisi pertama, yang mengikuti jeda biasa).
 * [systemLight] hanya berarti untuk tema mode Otomatis.
 */
@Composable
fun AppearanceSync(
    theme: ThemeState,
    iconFollows: Boolean,
    systemLight: Boolean,
    icons: LauncherIcons,
) {
    val context = LocalContext.current
    val splash = remember(theme, systemLight) { splashColorsFor(theme, systemLight) }
    LaunchedEffect(splash.bg) { AppearancePrefs.saveBg(context, splash.bg) }
    // Warna aksen untuk notifikasi (pemutar dan unduhan): dibaca layanan latar yang dibuat tanpa Compose.
    LaunchedEffect(splash.accent) { AppearancePrefs.saveAccent(context, splash.accent) }

    val target = remember(theme, iconFollows) { targetIconId(theme, iconFollows) }
    val lastFollows = remember { Last(iconFollows) }
    LaunchedEffect(target, iconFollows) {
        val toggled = lastFollows.value != iconFollows
        lastFollows.value = iconFollows
        if (!toggled) delay(ICON_DEBOUNCE_MS)
        icons.schedule(target)
    }
}
