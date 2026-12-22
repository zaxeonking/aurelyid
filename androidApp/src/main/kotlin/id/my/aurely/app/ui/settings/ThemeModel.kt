package id.my.aurely.app.ui.settings

import android.content.Context
import android.provider.Settings
import id.my.aurely.shared.theme.ResolvedTheme
import id.my.aurely.shared.theme.ThemeState
import id.my.aurely.shared.theme.ThemeStorage
import id.my.aurely.shared.theme.ThemeStore
import id.my.aurely.shared.theme.resolveTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
    val reduceMotionPref: Boolean,
    val reduceMotionLocked: Boolean,
    val iconFollowsTheme: Boolean = true,
    val notice: ThemeNotice? = null,
) {
    val reduceMotion: Boolean get() = reduceMotionPref || reduceMotionLocked
}

class SharedPrefsThemeStorage(context: Context) : ThemeStorage {
    private val prefs = context.applicationContext.getSharedPreferences("mv_theme", Context.MODE_PRIVATE)

    override fun read(key: String): String? = prefs.getString(key, null)

    override fun write(
        key: String,
        value: String,
    ) {
        prefs.edit().putString(key, value).apply()
    }

    fun readMany(keys: Set<String>): Map<String, String> =
        keys.mapNotNull { key -> prefs.getString(key, null)?.let { key to it } }.toMap()

    fun writeMany(items: Map<String, String>) {
        if (items.isEmpty()) return
        prefs.edit().apply { items.forEach { (k, v) -> putString(k, v) } }.commit()
    }
}

fun systemReducesMotion(context: Context): Boolean =
    runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)

class ThemeModel(
    private val scope: CoroutineScope,
    private val store: ThemeStore,
    private val systemReducesMotion: () -> Boolean,
) {
    private val stateFlow = MutableStateFlow(snapshot(null))
    val state: StateFlow<ThemeUiState> = stateFlow

    private val coverFlow = MutableStateFlow<String?>(null)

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

    fun dismissNotice() {
        noticeJob?.cancel()
        stateFlow.update { it.copy(notice = null) }
    }

    fun reload() {
        store.reload()
        publish()
    }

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

    fun resolve(systemLight: Boolean): ResolvedTheme = resolveTheme(store.state, systemLight, coverFlow.value)

    private companion object {
        const val NOTICE_MS = 3500L
    }
}
