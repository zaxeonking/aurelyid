package com.musicverse.shared.theme

import kotlin.random.Random

/** Penyimpanan teks sederhana (kunci -> nilai). Android: SharedPreferences. Sinkron, dipanggil dari thread UI. */
interface ThemeStorage {
    fun read(key: String): String?

    fun write(
        key: String,
        value: String,
    )
}

private const val KEY_THEME = "musicverse:theme:v2"
private const val KEY_THEME_V1 = "musicverse:theme:v1"
private const val KEY_SAVED = "musicverse:theme:saved:v1"
private const val KEY_MOTION = "musicverse:reduce-motion:v1"

/** Pilihan "Ikon ikut tema": terpisah dari `ThemeState` supaya kode tema yang dibagikan tidak menimpanya (legacy `appearance.ts`). */
private const val KEY_ICON = "musicverse:appearance:v1"

/**
 * Keadaan tema + tema tersimpan + pilihan "Kurangi gerakan" dan "Ikon ikut tema", dengan kunci dan format yang sama dengan legacy
 * (`utils/theme.ts`, `utils/motion.ts`). Murni: tidak tahu Android. Mutasi dari thread UI.
 */
class ThemeStore(
    private val storage: ThemeStorage,
    private val random: Random = Random.Default,
) {
    var state: ThemeState = load()
        private set

    var saved: List<ThemeState> = loadSaved()
        private set

    var reduceMotion: Boolean = loadMotion()
        private set

    var iconFollowsTheme: Boolean = loadIcon()
        private set

    /** Baca ulang semua dari penyimpanan (dipanggil setelah Pulihkan cadangan menulis kunci tema). */
    fun reload() {
        state = load()
        saved = loadSaved()
        reduceMotion = loadMotion()
        iconFollowsTheme = loadIcon()
    }

    private fun load(): ThemeState {
        for (key in listOf(KEY_THEME, KEY_THEME_V1)) {
            val raw = MiniJson.parse(storage.read(key) ?: continue) as? Map<*, *> ?: continue
            return ThemeState.fromRaw(raw.entries.associate { it.key.toString() to it.value })
        }
        return ThemeState.Default
    }

    private fun loadSaved(): List<ThemeState> {
        val text = storage.read(KEY_SAVED) ?: return emptyList()
        return (MiniJson.parse(text) as? List<*>)
            .orEmpty()
            .mapNotNull { (it as? String)?.let(::decodeTheme) }
            .take(MAX_SAVED_THEMES)
    }

    private fun loadMotion(): Boolean {
        val text = storage.read(KEY_MOTION) ?: return false
        return (MiniJson.parse(text) as? Map<*, *>)?.get("on") == true
    }

    private fun loadIcon(): Boolean {
        // Belum pernah diatur = menyala (bawaan aplikasi); data rusak tetap dianggap mati.
        val text = storage.read(KEY_ICON) ?: return true
        return (MiniJson.parse(text) as? Map<*, *>)?.get("icon") == true
    }

    /** Ubah tema lewat [change]; hasilnya dinormalkan lalu disimpan. */
    fun update(change: (ThemeState) -> ThemeState): ThemeState {
        state = change(state).normalized()
        storage.write(KEY_THEME, MiniJson.stringify(state.toRaw()))
        return state
    }

    fun randomize(): ThemeState = update { it.withRandomColors(random) }

    /** Kembali ke bawaan; warna kustom yang pernah diatur dipertahankan (seperti legacy). */
    fun reset(): ThemeState = update { ThemeState.Default.copy(customAccent = it.customAccent, customBgDark = it.customBgDark, customBgLight = it.customBgLight) }

    fun currentCode(): String = encodeTheme(state)

    /** Pakai tema dari kode; false bila kode tidak sah. */
    fun applyCode(raw: String): Boolean {
        val parsed = decodeTheme(raw) ?: return false
        update { parsed }
        return true
    }

    /** Tombol Simpan dinonaktifkan bila daftar penuh dan tema aktif belum ada di dalamnya. */
    val canSave: Boolean
        get() = saved.size < MAX_SAVED_THEMES || saved.any { encodeTheme(it) == encodeTheme(state) }

    /** Simpan tema aktif; tema yang persis sama dipindah ke depan, tidak digandakan. */
    fun saveCurrent(): List<ThemeState> {
        val code = encodeTheme(state)
        saved = (listOf(state) + saved.filter { encodeTheme(it) != code }).take(MAX_SAVED_THEMES)
        writeSaved()
        return saved
    }

    fun deleteSaved(index: Int): List<ThemeState> {
        saved = saved.filterIndexed { i, _ -> i != index }
        writeSaved()
        return saved
    }

    private fun writeSaved() {
        storage.write(KEY_SAVED, MiniJson.stringify(saved.map(::encodeTheme)))
    }

    fun setReduceMotion(on: Boolean) {
        reduceMotion = on
        storage.write(KEY_MOTION, MiniJson.stringify(mapOf("on" to on)))
    }

    fun setIconFollowsTheme(on: Boolean) {
        iconFollowsTheme = on
        storage.write(KEY_ICON, MiniJson.stringify(mapOf("icon" to on)))
    }
}
