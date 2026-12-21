package com.musicverse.shared.navigation

/**
 * Bentuk kerangka berdasarkan lebar jendela dalam dp FISIK (sebelum skala UI K1), padanan breakpoint CSS `lg`
 * (1024 px; legacy tak punya `theme.screens`, 03 §11) + breakpoint tablet 600 dp (panduan responsif: HP 4 kolom, tablet 8 kolom
 * dengan rail samping, web 12 kolom dengan sidebar penuh). Lebar dihitung tanpa pengali skala karena media query legacy
 * juga tidak ikut skala rem.
 */
enum class ShellLayout {
    /** < 600: header HP, bottom nav kaca melayang, mini player kartu di atas dok. */
    BottomBar,

    /**
     * 600..1023 (tablet, HP mendatar, lipat): rail navigasi sempit di kiri (ikon + label kecil), tanpa bottom nav,
     * margin 24 dp, mini player kartu di dasar kolom konten, Antrean tetap sheet. Layout HP TIDAK direntangkan.
     */
    Rail,

    /** >= 1024: sidebar tetap, tanpa header HP dan bottom nav, panel Antrean di kanan. */
    Sidebar,
}

fun shellLayoutFor(widthDp: Float): ShellLayout =
    when {
        widthDp >= ShellMetrics.WIDE_BREAKPOINT_DP -> ShellLayout.Sidebar
        widthDp >= ShellMetrics.RAIL_BREAKPOINT_DP -> ShellLayout.Rail
        else -> ShellLayout.BottomBar
    }

/** Bentuk pemutar ringkas yang tampil (03 §9.6). */
enum class MiniPlayerPresentation {
    /** Belum ada lagu. */
    Hidden,

    /** Kartu penuh (HP: di atas dok; lebar: di dasar kolom konten). */
    Card,

    /** Disc/gelembung (keyboard terbuka, sedang menggulir, atau diperkecil pengguna). */
    Bubble,
}

/**
 * Keputusan tampilan mini player. Gelembung saat keyboard terbuka atau [minimized]; di layout lebar gelembung tidak
 * dipakai kecuali [minimized] (keyboard fisik/layar lebar tidak menggeser tata letak).
 */
fun miniPlayerPresentation(
    layout: ShellLayout,
    hasTrack: Boolean,
    keyboardOpen: Boolean,
    minimized: Boolean,
    scrolling: Boolean = false,
    /** Halaman Pengaturan di HP: pemutar dikunci jadi disc (tidak bisa kartu/penuh) sampai keluar dari Pengaturan. */
    lockedDisc: Boolean = false,
): MiniPlayerPresentation =
    when {
        !hasTrack -> MiniPlayerPresentation.Hidden
        lockedDisc && layout == ShellLayout.BottomBar -> MiniPlayerPresentation.Bubble
        minimized -> MiniPlayerPresentation.Bubble
        keyboardOpen && layout == ShellLayout.BottomBar -> MiniPlayerPresentation.Bubble
        // Selagi halaman digulir kartu menciut jadi disc; berhenti gulir -> kartu lagi (tidak disimpan).
        scrolling && layout == ShellLayout.BottomBar -> MiniPlayerPresentation.Bubble
        else -> MiniPlayerPresentation.Card
    }

/** Ukuran kerangka dari 03 §9.5/§11 (rem dibaca 16 dp). **[K]** kecuali yang bertanda **[?]**. */
object ShellMetrics {
    /** Breakpoint tablet: dari lebar ini bottom nav diganti rail samping (titik patah isi: baris/kartu HP mulai melebar kosong). */
    const val RAIL_BREAKPOINT_DP = 600f

    const val WIDE_BREAKPOINT_DP = 1024f

    /** Lebar rail navigasi tablet. */
    const val RAIL_WIDTH_DP = 80f

    /** Margin tablet (8 kolom). */
    const val GUTTER_MEDIUM_DP = 24f

    /** `spacing.sidebar` 17rem. */
    const val SIDEBAR_WIDTH_DP = 272f

    /** `max-w-6xl` = 72rem. */
    const val CONTENT_MAX_WIDTH_DP = 1152f

    /** Panel Antrean >= `lg`: 26rem. */
    const val QUEUE_PANEL_WIDTH_DP = 416f

    /** `px-4` di HP, `lg:px-8` di layar lebar. */
    const val GUTTER_COMPACT_DP = 16f
    const val GUTTER_WIDE_DP = 32f

    /** `lg:pt-8`. */
    const val WIDE_TOP_PADDING_DP = 32f

    /** `--dock-offset = 4.5rem + --sab`: bagian tetap 72 dp (dok 64 dp + jarak 8 dp). */
    const val DOCK_OFFSET_DP = 72f

    /** Tinggi tombol tab = `h-14`. */
    const val NAV_BUTTON_HEIGHT_DP = 56f

    /** `MobileHeader min-h 3.5rem`. */
    const val MOBILE_HEADER_MIN_HEIGHT_DP = 56f

    /** Padding bawah konten tanpa pemutar: 6rem. */
    const val CONTENT_BOTTOM_IDLE_DP = 96f

    /** Padding bawah konten dengan kartu pemutar: 10rem (kartu tanpa seek bar, +-105 dp; belum diukur di perangkat). */
    const val CONTENT_BOTTOM_WITH_CARD_DP = 160f

    fun contentGutterDp(layout: ShellLayout): Float =
        when (layout) {
            ShellLayout.Sidebar -> GUTTER_WIDE_DP
            ShellLayout.Rail -> GUTTER_MEDIUM_DP
            ShellLayout.BottomBar -> GUTTER_COMPACT_DP
        }

    /**
     * Ruang kosong di bawah isi halaman supaya baris terakhir tidak tertutup dok/pemutar. [dockInsetDp] = inset bilah
     * navigasi sistem. Di layar lebar dan saat keyboard terbuka dok tidak ada (offset 0).
     */
    fun contentBottomPaddingDp(
        layout: ShellLayout,
        presentation: MiniPlayerPresentation,
        keyboardOpen: Boolean,
        dockInsetDp: Float,
    ): Float {
        val dock = if (layout != ShellLayout.BottomBar || keyboardOpen) 0f else DOCK_OFFSET_DP + dockInsetDp
        val base =
            when (presentation) {
                MiniPlayerPresentation.Card -> CONTENT_BOTTOM_WITH_CARD_DP
                else -> CONTENT_BOTTOM_IDLE_DP
            }
        return base + dock
    }
}
