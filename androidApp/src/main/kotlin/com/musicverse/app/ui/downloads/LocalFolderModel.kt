package com.musicverse.app.ui.downloads

import com.musicverse.shared.domain.download.LocalMediaState
import com.musicverse.shared.domain.download.LocalScanStatus
import com.musicverse.shared.domain.download.local.LocalMusicLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Penghubung folder "Lokal" di layar Unduhan (Fase 24.4; legacy `LocalFolder.tsx`, PAR-LOC-01..04). Logika pemindaian dan
 * izin ada di [LocalMusicLibrary]; keputusan tampilan murni ada di `shared/downloads/DownloadsLogic.kt`
 * (`localSummaryOf`, `localBodyOf`, `localMoreOf`, `localRescanEnabled`). Kelas ini hanya menjalankannya di scope
 * aplikasi dan mengingat apakah dialog izin sudah ditampilkan lalu masih ditolak (PAR-LOC-02: teks "Buka pengaturan").
 */
class LocalFolderModel(
    private val scope: CoroutineScope,
    private val library: LocalMusicLibrary,
    /** Membuka halaman info aplikasi (`openAppSettings`); false bila tak ada yang bisa membukanya. */
    private val openSettings: () -> Boolean,
) {
    val state: StateFlow<LocalMediaState> get() = library.state

    private val deniedAfterAsk = MutableStateFlow(false)

    /** true = dialog izin sudah tampil dan izin masih ditolak: tampilkan petunjuk pengaturan, bukan tombol "Izinkan". */
    val deniedAfterAskState: StateFlow<Boolean> get() = deniedAfterAsk

    /** Halaman Unduhan terbuka: pindai, dan minta izin otomatis hanya pertama kali (`onScreenOpened`). */
    fun onScreenOpened() {
        scope.launch { library.onScreenOpened() }
    }

    /** Aplikasi kembali aktif (mis. dari pengaturan setelah izin diberikan). */
    fun onAppResumed() {
        scope.launch {
            library.onAppResumed()
            if (library.state.value.status != LocalScanStatus.Denied) deniedAfterAsk.value = false
        }
    }

    /** Tombol "Pindai ulang lagu di HP": boleh memunculkan dialog izin. */
    fun rescan() = requestScan()

    /** Tombol "Izinkan akses": sama dengan pindai ulang; bila setelah dialog masih ditolak, ingat untuk petunjuk pengaturan. */
    fun requestAccess() = requestScan()

    private fun requestScan() {
        scope.launch {
            library.refresh(ask = true)
            deniedAfterAsk.value = library.state.value.status == LocalScanStatus.Denied
        }
    }

    fun openAppSettings(): Boolean = openSettings()

    /** Lokasi sampul lagu lokal (diambil terpisah dan berbagi batas paralel di [LocalMusicLibrary]). */
    suspend fun coverOf(id: String): String? = library.coverOf(id)
}
