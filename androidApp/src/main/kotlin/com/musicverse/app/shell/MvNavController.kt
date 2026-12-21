package com.musicverse.app.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import com.musicverse.app.session.SessionSnapshotStore
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.NavFeatures
import com.musicverse.shared.navigation.NavState
import com.musicverse.shared.navigation.Overlay
import com.musicverse.shared.navigation.TopLevelTab

/**
 * Pembungkus Compose untuk [NavState] (logika murni di `shared/navigation`, dites di JVM). Semua perubahan lewat
 * metode di sini; [state] dibaca dari komposisi. Disimpan lewat [rememberMvNavController] sebagai teks
 * (`NavState.encode`), jadi bertahan di rotasi dan proses yang dimatikan sistem.
 */
@Stable
class MvNavController(
    initial: NavState,
    val features: NavFeatures,
) {
    var state: NavState by mutableStateOf(initial)
        private set

    /** Naik tiap tab yang sedang terbuka di akarnya diketuk lagi; halaman memakainya untuk gulir ke atas. */
    var reselectTick: Int by mutableIntStateOf(0)
        private set

    val top: AppRoute get() = state.top

    fun navigate(route: AppRoute) {
        state = state.navigate(route, features)
    }

    fun selectTab(tab: TopLevelTab) {
        val atRoot = state.top == features.resolve(tab.root) && state.selectedTab == tab && state.overlays.isEmpty()
        state = state.selectTab(tab, features)
        if (atRoot) reselectTick++
    }

    /** Tautan dalam / ketukan notifikasi: tumpukan baru dengan induk, lapisan ditutup. */
    fun openLink(route: AppRoute) {
        state = state.openLink(route, features)
    }

    /** Tombol Kembali sistem. `false` = tak ada yang dimundurkan (biarkan sistem menutup aplikasi). */
    fun back(): Boolean {
        val next = state.back() ?: return false
        state = next
        return true
    }

    /** Tombol kembali di halaman (`.back-glass`): ke induk logis. */
    fun up() {
        state = state.up(features)
    }

    fun openOverlay(overlay: Overlay) {
        state = state.openOverlay(overlay)
    }

    fun closeOverlay(overlay: Overlay) {
        state = state.closeOverlay(overlay)
    }
}

/**
 * Urutan pemulihan: (1) pulihan sistem (rotasi / proses dimatikan sistem) -> (2) catatan di HP ([snapshot], bertahan
 * walau app ditutup/di-swipe dan setelah pembaruan) -> (3) Beranda. Tiap perubahan navigasi dicatat ke [snapshot].
 * Lapisan (pemutar penuh/antrean) TIDAK dipulihkan dari catatan HP: pemutar belum tentu sudah siap saat start dingin.
 */
@Composable
fun rememberMvNavController(
    features: NavFeatures = NavFeatures.Android,
    snapshot: SessionSnapshotStore? = null,
): MvNavController {
    val nav =
        rememberSaveable(
            features,
            saver =
                Saver<MvNavController, String>(
                    save = { it.state.encode() },
                    restore = { MvNavController(NavState.decode(it, features) ?: NavState(), features) },
                ),
        ) {
            val fromDisk = snapshot?.navText()?.let { NavState.decode(it, features) }?.copy(overlays = emptyList())
            MvNavController(fromDisk ?: NavState(), features)
        }
    if (snapshot != null) {
        LaunchedEffect(nav, snapshot) {
            snapshotFlow { nav.state }.collect { snapshot.putNav(it.encode()) }
        }
    }
    return nav
}
