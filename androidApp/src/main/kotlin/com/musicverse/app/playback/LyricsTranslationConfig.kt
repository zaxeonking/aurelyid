package com.musicverse.app.playback

/**
 * Pilihan mesin terjemahan lirik. [ENGINE_GOOGLE] tidak butuh akun; mesin AI ([ENGINE_OPENROUTER], [ENGINE_CUSTOM])
 * memakai endpoint chat-completions yang kompatibel dengan OpenAI dan kunci milik pengguna sendiri.
 */
const val ENGINE_GOOGLE = "google"
const val ENGINE_OPENROUTER = "openrouter"
const val ENGINE_CUSTOM = "custom"

const val OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1"
const val OPENROUTER_DEFAULT_MODEL = "openrouter/auto"
const val OPENROUTER_KEY_PAGE = "https://openrouter.ai/keys"

data class LyricsTranslationConfig(
    val engine: String = ENGINE_GOOGLE,
    val apiKey: String = "",
    val model: String = "",
    val baseUrl: String = "",
    /** Permintaan bebas pengguna untuk AI, mis. "bahasa santai, tetap bisa dinyanyikan". */
    val wishes: String = "",
) {
    /**
     * AI hanya dipakai bila sudah bisa dipanggil. Tanpa kunci (OpenRouter) atau tanpa alamat server (Custom),
     * terjemahan jatuh ke Google Translate supaya tombol Translate selalu berfungsi.
     */
    val usesAi: Boolean
        get() = when (engine) {
            ENGINE_OPENROUTER -> apiKey.isNotBlank()
            ENGINE_CUSTOM -> baseUrl.isNotBlank()
            else -> false
        }

    val effectiveModel: String
        get() = model.ifBlank { if (engine == ENGINE_OPENROUTER) OPENROUTER_DEFAULT_MODEL else "" }

    /** Alamat lengkap `.../chat/completions`; alamat dasar (`.../v1`) dilengkapi otomatis. */
    val chatUrl: String
        get() {
            val raw = when (engine) {
                ENGINE_OPENROUTER -> baseUrl.ifBlank { OPENROUTER_BASE_URL }
                else -> baseUrl
            }.trim().trimEnd('/')
            return if (raw.endsWith("/chat/completions")) raw else "$raw/chat/completions"
        }

    /** Bagian dari kunci cache: hasil AI berbeda menurut model dan permintaan pengguna. */
    val cacheSalt: String get() = "$engine|${effectiveModel}|${wishes.trim()}"
}
