package com.musicverse.app.ui.settings

import android.content.Context
import android.provider.Settings
import com.musicverse.shared.theme.ResolvedTheme
import com.musicverse.shared.theme.ThemeState
import com.musicverse.shared.theme.ThemeStorage
import com.musicverse.shared.theme.ThemeStore
import com.musicverse.shared.theme.resolveTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Pesan singkat di bagian Bagikan tema (legacy `notice`). [ok] menentukan warnanya. */
enum class ThemeNotice(val ok: Boolean) {
    Copied(true),
    CopyFailed(false),
    Applied(true),
    InvalidCode(false),
    ClipboardEmpty(false),
    Saved(true),
}

data class ThemeUiState(
    val theme: ThemeState,
    val saved: List<ThemeState>,
    val canSave: Boolean,
    /** Pilihan pengguna untuk "Kurangi gerakan" (tanpa memperhitungkan sistem). */
    val reduceMotionPref: Boolean,
    /** Sistem (Android: "Hapus animasi") sudah meminta gerakan dikurangi; saklar tidak bisa mematikannya. */
    val reduceMotionLocked: Boolean,
    /** "Ikon aplikasi ikut tema" (legacy `appearance.ts`); terpisah dari [theme] supaya kode tema tidak menimpanya. */
    val iconFollowsTheme: Boolean = true,
    val notice: ThemeNotice? = null,
) {
    /** Kondisi efektif yang harus dipatuhi animasi. */
    val reduceMotion: Boolean get() = reduceMotionPref || reduceMotionLocked
}

/** Penyimpanan tema di SharedPreferences (kunci dan format sama dengan legacy, lihat `ThemeStore`). */
class SharedPrefsThemeStorage(context: Context) : ThemeStorage {
    private val prefs = context.applicationContext.getSharedPreferences("mv_theme", Context.MODE_PRIVATE)

    override fun read(key: String): String? = prefs.getString(key, null)

    override fun write(
        key: String,
        value: String,
    ) {
        prefs.edit().putString(key, value).apply()
    }

    /** Nilai tersimpan untuk [keys] (yang ada saja); dipakai Cadangan untuk membawa tema. */
    fun readMany(keys: Set<String>): Map<String, String> =
        keys.mapNotNull { key -> prefs.getString(key, null)?.let { key to it } }.toMap()

    /** Menulis banyak kunci sekaligus (commit sinkron supaya `ThemeStore.reload` langsung membaca nilai baru). */
    fun writeMany(items: Map<String, String>) {
        if (items.isEmpty()) return
        prefs.edit().apply { items.forEach { (k, v) -> putString(k, v) } }.commit()
    }
}

/** Sistem meminta animasi dimatikan (Pengaturan Android > "Hapus animasi" membuat skala durasi animator 0). */
fun systemReducesMotion(context: Context): Boolean =
    runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)

/**
 * Pengaturan > Tema (legacy `ThemeSettingsPage` + `utils/theme.ts`). Logika ada di `ThemeStore` (shared, sudah diuji);
 * kelas ini hanya membungkusnya jadi StateFlow untuk Compose. Mutasi dipanggil dari thread UI.
 */
class ThemeModel(
    private val scope: CoroutineScope,
    private val store: ThemeStore,
    private val systemReducesMotion: () -> Boolean,
) {
    private val stateFlow = MutableStateFlow(snapshot(null))
    val state: StateFlow<ThemeUiState> = stateFlow

    private val coverFlow = MutableStateFlow<String?>(null)

    /** Warna sampul lagu aktif (hex) untuk "Aksen ikut sampul"; null bila tidak ada. Diisi pemutar. */
    val coverAccent: StateFlow<String?> = coverFlow

    private var noticeJob: Job? = null

    private fun snapshot(notice: ThemeNotice?) =
        ThemeUiState(
            theme = store.state,
            saved = store.saved,
            canSave = store.canSave,
            reduceMotionPref = store.reduceMotion,
            reduceMotionLocked = systemReducesMotion(),
            iconFollowsTheme = store.iconFollowsTheme,
            notice = notice,
        )

    private fun publish(notice: ThemeNotice? = null) {
        stateFlow.value = snapshot(notice)
        noticeJob?.cancel()
        if (notice != null) {
            noticeJob =
                scope.launch {
                    delay(NOTICE_MS)
                    stateFlow.update { it.copy(notice = null) }
                }
        }
    }

    /** Popup pemberitahuan ditutup: buang pesan dan batalkan pengatur waktunya. */
    fun dismissNotice() {
        noticeJob?.cancel()
        stateFlow.update { it.copy(notice = null) }
    }

    /** Setelah Pulihkan cadangan menulis kunci tema: baca ulang dari penyimpanan lalu terbitkan (thread UI). */
    fun reload() {
        store.reload()
        publish()
    }

    /** Dipanggil saat layar dibuka: baca ulang pengaturan sistem (bisa berubah selama aplikasi di latar). */
    fun refreshSystem() = publish(stateFlow.value.notice)

    fun update(change: (ThemeState) -> ThemeState) {
        store.update(change)
        publish()
    }

    fun use(theme: ThemeState) = update { theme }

    fun randomize() {
        store.randomize()
        publish()
    }

    fun reset() {
        store.reset()
        publish()
    }

    fun save() {
        store.saveCurrent()
        publish(ThemeNotice.Saved)
    }

    fun deleteSaved(index: Int) {
        store.deleteSaved(index)
        publish()
    }

    fun currentCode(): String = store.currentCode()

    fun reportCopy(ok: Boolean) = publish(if (ok) ThemeNotice.Copied else ThemeNotice.CopyFailed)

    /** [raw] null/kosong = clipboard tidak terbaca. */
    fun applyCode(raw: String?) {
        if (raw.isNullOrBlank()) return publish(ThemeNotice.ClipboardEmpty)
        publish(if (store.applyCode(raw)) ThemeNotice.Applied else ThemeNotice.InvalidCode)
    }

    fun setReduceMotion(on: Boolean) {
        store.setReduceMotion(on)
        publish()
    }

    fun setIconFollowsTheme(on: Boolean) {
        store.setIconFollowsTheme(on)
        publish()
    }

    fun setCoverAccent(hex: String?) {
        coverFlow.value = hex
    }

    /** Tema akhir untuk lapisan UI; [systemLight] = sistem sedang memakai tema terang. */
    fun resolve(systemLight: Boolean): ResolvedTheme = resolveTheme(store.state, systemLight, coverFlow.value)

    private companion object {
        const val NOTICE_MS = 3500L
    }
}
