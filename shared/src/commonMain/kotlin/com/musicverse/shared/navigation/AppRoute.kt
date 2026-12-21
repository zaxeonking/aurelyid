package com.musicverse.shared.navigation

import com.musicverse.shared.core.text.encodeUriComponent

/** Nilai `?view=` pada `/search` (legacy `SearchPage`, 01 §3.1). */
enum class SearchView(
    val key: String,
) {
    All("all"),
    Mood("mood"),
    Genre("genre"),
    Playlist("playlist"),
    Album("album"),
    ;

    companion object {
        fun fromKey(key: String?): SearchView? = entries.firstOrNull { it.key == key }
    }
}

/** Sub-halaman `/settings/<kunci>` (01 §3.1). */
enum class SettingsSection(
    val key: String,
) {
    Downloads("downloads"),
    Playback("playback"),
    Playlist("playlist"),
    Accounts("accounts"),
    /** Halaman profil akun MusicVerse (foto, username, sign out); dibuka langsung dari kartu akun di laci menu. */
    Profile("profile"),
    Equalizer("equalizer"),

    /** Editor grafik Equalizer (`/settings/equalizer-graph`): rute sendiri; kembali ke [Equalizer]. */
    EqualizerGraph("equalizer-graph"),
    Backup("backup"),
    Theme("theme"),
    Update("update"),
    Privacy("privacy"),
    Terms("terms"),
    ;

    companion object {
        fun fromKey(key: String?): SettingsSection? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Tujuan navigasi (Fase 20). Padanan rute `src/App.tsx` legacy; [path] memakai bentuk yang sama dengan legacy supaya
 * tautan dalam, simpan-pulih state, dan dokumen lama tetap saling cocok. HANYA data: tampilan ada di `androidApp`.
 */
sealed interface AppRoute {
    /** `/` */
    data object Home : AppRoute

    /** `/search`, atau `/search?view=<view>&id=<id>`. [id] hanya bermakna bila [view] ada. */
    data class Search(
        val view: SearchView? = null,
        val id: String? = null,
    ) : AppRoute

    /** `/library` */
    data object Library : AppRoute

    /** `/downloads` (hanya perangkat yang punya unduhan; lihat [NavFeatures]). */
    data object Downloads : AppRoute

    /** `/settings` atau `/settings/<section>`. */
    data class Settings(
        val section: SettingsSection? = null,
    ) : AppRoute

    /** `/history` */
    data object History : AppRoute

    /** `/history/recap` */
    data object Recap : AppRoute

    /** `/browse` ("Artis & Album") */
    data object Browse : AppRoute

    /** `/together`: halaman Dengar bareng (Listen Together); dibuka dari tombol filter di Beranda. */
    data object Together : AppRoute

    /** `/podcasts`: podcast tersimpan (playlist buatan yang ditandai podcast), terpisah dari daftar Playlist di Pustaka. */
    data object Podcasts : AppRoute

    /** `/remote/<spotify|ytmusic>`: playlist di akun Spotify / YouTube Music pengguna (lihat isi, lalu tambah ke Pustaka). */
    data class RemoteLibrary(
        val provider: com.musicverse.shared.sync.SyncProvider,
    ) : AppRoute

    /** `/my/<id>`, termasuk `my-liked`. */
    data class MyPlaylist(
        val id: String,
    ) : AppRoute

    /**
     * `/p/<kode>`: layar "Impor dari tautan" untuk playlist yang dibagikan orang lain. Rute hanya MEMBUKA layar
     * pratinjau; menyimpan ke Pustaka tetap butuh ketukan pengguna (tautan tidak pernah memicu impor sendiri).
     * [code] sudah lolos `isValidShareCode` (huruf kecil).
     */
    data class ImportShare(
        val code: String,
    ) : AppRoute
}

/** Bentuk jalur legacy: `/search?view=mood&id=abc`. Id disandikan seperti `encodeURIComponent`. */
val AppRoute.path: String
    get() =
        when (this) {
            AppRoute.Home -> "/"
            is AppRoute.Search ->
                if (view == null) {
                    "/search"
                } else {
                    "/search?view=${view.key}" + if (id.isNullOrEmpty()) "" else "&id=${encodeUriComponent(id)}"
                }
            AppRoute.Library -> "/library"
            AppRoute.Downloads -> "/downloads"
            is AppRoute.Settings -> if (section == null) "/settings" else "/settings/${section.key}"
            AppRoute.History -> "/history"
            AppRoute.Recap -> "/history/recap"
            AppRoute.Browse -> "/browse"
            AppRoute.Together -> "/together"
            AppRoute.Podcasts -> "/podcasts"
            is AppRoute.RemoteLibrary -> "/remote/${provider.key}"
            is AppRoute.MyPlaylist -> "/my/${encodeUriComponent(id)}"
            is AppRoute.ImportShare -> "/p/$code"
        }

/** Kemampuan platform yang menentukan rute mana yang ada (PAR-GEN-08: legacy menyembunyikan di web). */
data class NavFeatures(
    /** Tab dan halaman Unduhan (legacy: hanya APK). */
    val downloads: Boolean = true,
    /** Pusat Pengaturan (legacy: hanya APK). */
    val settings: Boolean = true,
) {
    /**
     * Rute yang tidak tersedia dialihkan seperti legacy: `/downloads` -> `/library` (E1 di `02`),
     * `/settings...` -> `/`.
     */
    fun resolve(route: AppRoute): AppRoute =
        when {
            route is AppRoute.Downloads && !downloads -> AppRoute.Library
            route is AppRoute.Settings && !settings -> AppRoute.Home
            else -> route
        }

    companion object {
        val Android = NavFeatures(downloads = true, settings = true)
    }
}

/**
 * Induk logis suatu rute, untuk tombol "kembali" halaman dalam dan tautan dalam. Dari 03 §9.9: Riwayat kembali ke
 * Pustaka, Rangkuman ke Riwayat, sub-pengaturan ke Pengaturan, detail playlist ke Pustaka ("Koleksi"). Detail
 * pencarian -> pencarian. `/browse` -> Pustaka: **[?]** (tombolnya ada di halaman Pustaka; kembali tidak terbaca).
 * Beranda, Pustaka, Unduhan, `/search` polos, dan `/settings` polos memakai induk tab (Beranda / null).
 */
fun parentOf(route: AppRoute): AppRoute? =
    when (route) {
        AppRoute.Home -> null
        is AppRoute.Search -> if (route.view == null) AppRoute.Home else AppRoute.Search()
        AppRoute.Library -> AppRoute.Home
        AppRoute.Downloads -> AppRoute.Home
        is AppRoute.Settings ->
            when (route.section) {
                null -> AppRoute.Home
                SettingsSection.EqualizerGraph -> AppRoute.Settings(SettingsSection.Equalizer)
                else -> AppRoute.Settings()
            }
        AppRoute.History -> AppRoute.Library
        AppRoute.Recap -> AppRoute.History
        AppRoute.Browse -> AppRoute.Library
        AppRoute.Together -> AppRoute.Home
        AppRoute.Podcasts -> AppRoute.Library
        is AppRoute.RemoteLibrary -> AppRoute.Library
        is AppRoute.MyPlaylist -> AppRoute.Library
        is AppRoute.ImportShare -> AppRoute.Library
    }

/** Rantai dari Beranda ke [route] (tanpa Beranda, termasuk [route]); dasar tumpukan tautan dalam. */
internal fun ancestryOf(route: AppRoute): List<AppRoute> {
    val chain = ArrayDeque<AppRoute>()
    var current: AppRoute? = route
    while (current != null && current != AppRoute.Home) {
        chain.addFirst(current)
        current = parentOf(current)
    }
    return chain.toList()
}
