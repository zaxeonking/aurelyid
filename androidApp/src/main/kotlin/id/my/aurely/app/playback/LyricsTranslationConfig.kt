package id.my.aurely.app.playback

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
    val wishes: String = "",
) {
    val usesAi: Boolean
        get() = when (engine) {
            ENGINE_OPENROUTER -> apiKey.isNotBlank()
            ENGINE_CUSTOM -> baseUrl.isNotBlank()
            else -> false
        }

    val effectiveModel: String
        get() = model.ifBlank { if (engine == ENGINE_OPENROUTER) OPENROUTER_DEFAULT_MODEL else "" }

    val chatUrl: String
        get() {
            val raw = when (engine) {
                ENGINE_OPENROUTER -> baseUrl.ifBlank { OPENROUTER_BASE_URL }
                else -> baseUrl
            }.trim().trimEnd('/')
            return if (raw.endsWith("/chat/completions")) raw else "$raw/chat/completions"
        }

    val cacheSalt: String get() = "$engine|${effectiveModel}|${wishes.trim()}"
}
