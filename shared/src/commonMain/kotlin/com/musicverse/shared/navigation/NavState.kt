package com.musicverse.shared.navigation

/**
 * Tab tingkat atas (bottom nav / sidebar). Legacy `config/navigation.ts`: Beranda, Jelajah, Pustaka, Unduhan
 * (Unduhan hanya APK). Nama tampilan = sumber daya di `androidApp` (K5 belum diputuskan pemilik).
 */
enum class TopLevelTab(
    val root: AppRoute,
) {
    Home(AppRoute.Home),
    Explore(AppRoute.Search()),
    Library(AppRoute.Library),
    Downloads(AppRoute.Downloads),
}

/** Tab pemilik rute; `null` = bukan akar tab (Pengaturan, Riwayat, dst.). */
fun tabOf(route: AppRoute): TopLevelTab? =
    when (route) {
        AppRoute.Home -> TopLevelTab.Home
        is AppRoute.Search -> TopLevelTab.Explore
        AppRoute.Library -> TopLevelTab.Library
        AppRoute.Downloads -> TopLevelTab.Downloads
        AppRoute.Browse -> TopLevelTab.Explore
        is AppRoute.MyPlaylist -> TopLevelTab.Library
        is AppRoute.ImportShare -> TopLevelTab.Library
        is AppRoute.RemoteLibrary -> TopLevelTab.Library
        AppRoute.History, AppRoute.Recap, AppRoute.Podcasts -> TopLevelTab.Library
        is AppRoute.Settings -> null
        AppRoute.Together -> null
    }

/** Tab yang tampil di bilah navigasi untuk [features] ini. */
fun visibleTabs(features: NavFeatures): List<TopLevelTab> =
    TopLevelTab.entries.filter { it != TopLevelTab.Downloads || features.downloads }

/**
 * Lapisan layar penuh di atas halaman. Legacy menyimpannya sebagai entri riwayat (`PlayerUiContext`, 01 §3.1),
 * sehingga tombol Kembali menutup lapisan lebih dulu; modelnya sama di sini. Urutan di [NavState.overlays] = urutan
 * buka (yang terakhir = paling atas).
 */
enum class Overlay { FullPlayer, Queue }

/**
 * State navigasi, tak dapat diubah. Satu tumpukan linear (seperti riwayat peramban legacy), bukan tumpukan per tab:
 *
 * - [stack] tak pernah kosong dan selalu diawali [AppRoute.Home].
 * - Pindah tab ([selectTab]) MENGGANTI tumpukan menjadi `[Home, akar-tab]` (tidak menumpuk), jadi Kembali dari akar
 *   tab selalu ke Beranda, lalu keluar. Pulihan gulir/isi per tab menjadi urusan layar (Fase 21+).
 * - Penyorotan tab ([selectedTab]) = tab pemilik rute teratas yang punya tab, jadi Pengaturan yang dibuka dari Pustaka
 *   tetap menyorot Pustaka (menutup keanehan legacy 03 §13.14 secara deterministik).
 * - Setiap navigasi menutup semua [overlays].
 */
data class NavState(
    val stack: List<AppRoute> = listOf(AppRoute.Home),
    val overlays: List<Overlay> = emptyList(),
) {
    init {
        require(stack.isNotEmpty() && stack.first() == AppRoute.Home) { "stack must start with Home" }
    }

    val top: AppRoute get() = stack.last()

    val selectedTab: TopLevelTab
        get() = stack.asReversed().firstNotNullOfOrNull { tabOf(it) } ?: TopLevelTab.Home

    /** True bila Kembali punya sesuatu untuk ditutup/dimundurkan (untuk `BackHandler.enabled`). */
    val canGoBack: Boolean get() = overlays.isNotEmpty() || stack.size > 1

    /** Ke [route]. Akar tab = [selectTab]; lainnya didorong ke tumpukan (tidak dobel bila sudah di atas). */
    fun navigate(
        route: AppRoute,
        features: NavFeatures = NavFeatures.Android,
    ): NavState {
        val target = features.resolve(route)
        val tab = tabOf(target)
        if (tab != null && target == tab.root) return selectTab(tab, features)
        val closed = copy(overlays = emptyList())
        if (closed.top == target) return closed
        return closed.copy(stack = (closed.stack + target).capped())
    }

    /** Ketuk tab di bilah. Selalu menjadi `[Home, akar]` dan menutup lapisan (ketuk ulang = kembali ke akar). */
    fun selectTab(
        tab: TopLevelTab,
        features: NavFeatures = NavFeatures.Android,
    ): NavState {
        val root = features.resolve(tab.root)
        val stack = if (root == AppRoute.Home) listOf(AppRoute.Home) else listOf(AppRoute.Home, root)
        return NavState(stack = stack)
    }

    /**
     * Buka dari luar (tautan dalam, notifikasi): tumpukan baru `[Home, ...induk, route]` supaya Kembali masuk akal
     * ("/settings/theme" -> Pengaturan -> Beranda). Mengganti riwayat; lapisan ditutup.
     */
    fun openLink(
        route: AppRoute,
        features: NavFeatures = NavFeatures.Android,
    ): NavState {
        val target = features.resolve(route)
        return NavState(stack = listOf(AppRoute.Home) + ancestryOf(target))
    }

    /**
     * Mundur satu langkah: tutup lapisan teratas, atau lepas rute teratas. `null` = tidak ada yang bisa dimundurkan
     * (tumpukan hanya Beranda); pemanggil membiarkan sistem menutup aplikasi.
     */
    fun back(): NavState? =
        when {
            overlays.isNotEmpty() -> copy(overlays = overlays.dropLast(1))
            stack.size > 1 -> copy(stack = stack.dropLast(1))
            else -> null
        }

    /**
     * Tombol "kembali" di halaman (`.back-glass`): SAMA dengan [back], yaitu ke tempat terakhir yang dikunjungi (lapisan
     * ditutup dulu, lalu rute teratas dilepas). Dulu tombol ini melompat ke [parentOf] bila induk tidak tepat di bawahnya
     * (mis. Pustaka > Podcast > satu podcast > Kembali langsung ke Pustaka); sekarang mengikuti riwayat sungguhan.
     * Tumpukan tautan dalam sudah memuat induknya ([openLink]), jadi mundur tetap masuk akal. [features] dipertahankan
     * demi pemanggil lama.
     */
    @Suppress("UNUSED_PARAMETER")
    fun up(features: NavFeatures = NavFeatures.Android): NavState = back() ?: this

    /** Buka lapisan; lapisan yang sama sudah di atas = tidak berubah, yang sudah ada di bawah dipindah ke atas. */
    fun openOverlay(overlay: Overlay): NavState =
        if (overlays.lastOrNull() == overlay) this else copy(overlays = overlays.filter { it != overlay } + overlay)

    /** Tutup satu lapisan tertentu (mis. tombol turun di pemutar penuh); tak ada = tidak berubah. */
    fun closeOverlay(overlay: Overlay): NavState = copy(overlays = overlays.filter { it != overlay })

    /** Dengan mengutamakan [features]: buang rute yang tak tersedia (setelah pemulihan di perangkat lain). */
    fun sanitized(features: NavFeatures): NavState {
        val cleaned = stack.map { features.resolve(it) }.fold(listOf<AppRoute>()) { acc, r ->
            if (acc.lastOrNull() == r) acc else acc + r
        }
        return copy(stack = cleaned.ensureHome())
    }

    /** Teks ringkas untuk `rememberSaveable`/pemulihan proses. Lihat [decode]. */
    fun encode(): String =
        buildString {
            append(SAVE_TAG)
            append('\n')
            append("o:").append(overlays.joinToString(",") { it.name })
            for (route in stack) append("\nr:").append(route.path)
        }

    companion object {
        /** Batas kedalaman: tumpukan tak tumbuh tanpa batas dan teks tersimpan tetap kecil. */
        const val MAX_STACK = 40
        private const val SAVE_TAG = "mvnav1"

        /**
         * Kebalikan [encode]. `null` bila teks rusak/versi lain (pemanggil memakai `NavState()`). Rute tak dikenal
         * dibuang, bukan menggagalkan semuanya; hasil selalu lolos `init`.
         */
        fun decode(
            text: String,
            features: NavFeatures = NavFeatures.Android,
        ): NavState? {
            val lines = text.split('\n')
            if (lines.firstOrNull() != SAVE_TAG) return null
            var overlays = emptyList<Overlay>()
            val routes = ArrayList<AppRoute>()
            for (line in lines.drop(1)) {
                when {
                    line.startsWith("o:") ->
                        overlays =
                            line.removePrefix("o:").split(',').mapNotNull { name ->
                                Overlay.entries.firstOrNull { it.name == name }
                            }.distinct()
                    line.startsWith("r:") -> RouteCodec.parse(line.removePrefix("r:"))?.let { routes.add(it) }
                    line.isEmpty() -> Unit
                    else -> return null
                }
            }
            return NavState(stack = routes.ensureHome().capped(), overlays = overlays).sanitized(features)
        }
    }
}

/** Batasi kedalaman dengan mempertahankan Beranda di dasar (yang lama di tengah dibuang). */
private fun List<AppRoute>.capped(): List<AppRoute> =
    if (size <= NavState.MAX_STACK) this else listOf(first()) + takeLast(NavState.MAX_STACK - 1)

private fun List<AppRoute>.ensureHome(): List<AppRoute> =
    when {
        isEmpty() -> listOf(AppRoute.Home)
        first() == AppRoute.Home -> this
        else -> listOf(AppRoute.Home) + this
    }
