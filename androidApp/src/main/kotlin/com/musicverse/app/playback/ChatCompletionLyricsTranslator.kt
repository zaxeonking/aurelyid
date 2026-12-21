package com.musicverse.app.playback

import android.content.Context
import android.util.Log
import com.musicverse.shared.domain.lyrics.LyricLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/** Gagal dari mesin AI dengan pesan yang layak ditampilkan di sheet. */
class LyricsTranslationException(message: String) : Exception(message)

/**
 * Penerjemah lirik lewat endpoint chat-completions yang kompatibel dengan OpenAI (OpenRouter atau server sendiri).
 * Baris dikirim berkelompok sebagai larik JSON dan harus kembali sebagai larik JSON berpanjang sama, sehingga waktu
 * dan urutan baris tidak berubah. Hasil disimpan di SharedPreferences privat supaya pemakaian ulang tidak
 * memakai token lagi.
 */
internal class ChatCompletionLyricsTranslator(context: Context) {
    private val cache = context.applicationContext.getSharedPreferences("lyrics_ai_translation_cache", Context.MODE_PRIVATE)

    suspend fun translateLines(
        lines: List<LyricLine>,
        config: LyricsTranslationConfig,
        targetLanguage: String,
        sourceLanguage: String,
        mode: String,
        onProgress: (completed: Int, total: Int) -> Unit,
    ): List<LyricLine> = withContext(Dispatchers.IO) {
        val output = lines.toMutableList()
        val eligible = lines.indices.filter { lines[it].text.isNotBlank() }
        var completed = 0
        onProgress(0, eligible.size)

        val pending = ArrayList<Int>()
        for (index in eligible) {
            val hit = cache.getString(key(config, sourceLanguage, targetLanguage, mode, lines[index].text), null)
            if (!hit.isNullOrBlank()) {
                output[index] = lines[index].copy(translation = hit)
                completed++
            } else {
                pending += index
            }
        }
        onProgress(completed, eligible.size)

        var firstError: String? = null
        var anyGood = pending.isEmpty()
        for (chunk in pending.chunked(CHUNK_LINES)) {
            currentCoroutineContext().ensureActive()
            val texts = chunk.map { lines[it].text.replace('\n', ' ') }
            val result = try {
                request(config, texts, targetLanguage, sourceLanguage, mode)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: LyricsTranslationException) {
                firstError = firstError ?: error.message
                null
            } catch (error: Exception) {
                Log.d(TAG, "AI lyrics translation failed", error)
                firstError = firstError ?: (error.message ?: "network error")
                null
            }
            if (result != null) {
                anyGood = true
                val fresh = cache.edit()
                for ((pos, index) in chunk.withIndex()) {
                    val value = result[pos].trim()
                    if (value.isBlank()) continue
                    output[index] = lines[index].copy(translation = value)
                    fresh.putString(key(config, sourceLanguage, targetLanguage, mode, lines[index].text), value)
                }
                if (cache.all.size + chunk.size > MAX_CACHE_ENTRIES) cache.edit().clear().apply()
                fresh.apply()
            }
            completed += chunk.size
            onProgress(completed.coerceAtMost(eligible.size), eligible.size)
        }
        // Semua kelompok gagal: lempar galat agar sheet menampilkan alasannya, bukan hasil kosong yang diam-diam.
        if (!anyGood) throw LyricsTranslationException(firstError ?: "no response")
        output
    }

    fun clearCache() {
        cache.edit().clear().apply()
    }

    private fun request(
        config: LyricsTranslationConfig,
        texts: List<String>,
        targetLanguage: String,
        sourceLanguage: String,
        mode: String,
    ): List<String> {
        val body = JSONObject()
            .put("model", config.effectiveModel)
            .put("temperature", 0.3)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt(config, targetLanguage, sourceLanguage, mode)))
                    .put(JSONObject().put("role", "user").put("content", JSONArray(texts).toString())),
            )
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(config.chatUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 90_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                if (config.apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer ${config.apiKey}")
                if (config.engine == ENGINE_OPENROUTER) setRequestProperty("X-Title", "MusicVerse")
            }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw LyricsTranslationException(errorMessage(code, text))
            val content = JSONObject(text).optJSONArray("choices")?.optJSONObject(0)
                ?.optJSONObject("message")?.optString("content").orEmpty()
            return parseArray(content, texts.size)
                ?: throw LyricsTranslationException("The AI did not return the lyrics in the expected format.")
        } finally {
            connection?.disconnect()
        }
    }

    private fun systemPrompt(config: LyricsTranslationConfig, target: String, source: String, mode: String): String {
        val targetName = languageName(target)
        val from = if (source == "auto" || source.isBlank()) "" else " The lyrics are in ${languageName(source)}."
        val task = when (mode) {
            "pronunciation" ->
                "Write how each line sounds, using the letters of the $targetName writing system. Do not translate the meaning."
            "romanization" ->
                "Romanise each line into Latin letters. Do not translate the meaning."
            else -> "Translate each line into $targetName, keeping the meaning and feeling of the song."
        }
        val wishes = config.wishes.trim().takeIf { it.isNotEmpty() }?.let { " The listener also asks: $it" }.orEmpty()
        return "You process song lyrics line by line.$from $task$wishes " +
            "The user message is a JSON array of strings. Reply with ONLY a JSON array of strings of exactly the same " +
            "length and order, one output per input line, with no commentary and no code fences."
    }

    private companion object {
        const val TAG = "MvLyricsAiTranslate"
        const val CHUNK_LINES = 40
        const val MAX_CACHE_ENTRIES = 3_000

        fun languageName(code: String): String =
            Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }

        fun key(config: LyricsTranslationConfig, source: String, target: String, mode: String, text: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("${config.cacheSalt}|$source|$target|$mode|$text".toByteArray(Charsets.UTF_8))
            return "ai_" + digest.joinToString("") { "%02x".format(it) }
        }

        /** Mengambil larik JSON dari balasan (model kadang membungkusnya dengan teks atau kode). */
        fun parseArray(content: String, expected: Int): List<String>? {
            val start = content.indexOf('[')
            val end = content.lastIndexOf(']')
            if (start < 0 || end <= start) return null
            val array = runCatching { JSONArray(content.substring(start, end + 1)) }.getOrNull() ?: return null
            if (array.length() != expected) return null
            return List(expected) { array.optString(it, "") }
        }

        fun errorMessage(code: Int, body: String): String {
            val detail = runCatching {
                val error = JSONObject(body).opt("error")
                when (error) {
                    is JSONObject -> error.optString("message")
                    is String -> error
                    else -> ""
                }
            }.getOrDefault("")
            return when {
                code == 401 || code == 403 -> "The API key was rejected ($code)."
                code == 429 -> "Too many requests, try again in a moment."
                detail.isNotBlank() -> detail.take(160)
                else -> "The server answered with error $code."
            }
        }
    }
}
