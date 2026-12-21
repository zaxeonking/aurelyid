package com.musicverse.app.playback

import android.content.Context
import android.util.Log
import com.musicverse.shared.domain.lyrics.LyricLine
import com.musicverse.shared.domain.lyrics.modules.LyricsTranslationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger
import android.icu.text.Transliterator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Independently authored adapter for Google's consumer Translate endpoint.
 * This does not include or derive from Mochy source code. The endpoint is unofficial
 * and may change or throttle requests without notice.
 */
class GoogleEndpointLyricsTranslationEngine(context: Context) : LyricsTranslationEngine {
    private val preferences = context.applicationContext.getSharedPreferences(
        "lyrics_google_translation_cache", Context.MODE_PRIVATE,
    )
    private val aiTranslator = ChatCompletionLyricsTranslator(context)

    override suspend fun translate(text: String, targetLanguage: String): String? = withContext(Dispatchers.IO) {
        requestTranslation(text, targetLanguage)?.second
    }

    /** Translates or transliterates timed lyric lines, preserving their exact order and timing. */
    suspend fun translateLines(
        lines: List<LyricLine>,
        targetLanguage: String,
        sourceLanguage: String = "auto",
        mode: String = "meaning",
        config: LyricsTranslationConfig = LyricsTranslationConfig(engine = ENGINE_GOOGLE),
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): List<LyricLine> = withContext(Dispatchers.IO) {
        if (lines.isEmpty() || targetLanguage.isBlank()) return@withContext lines
        // Mesin AI dipakai hanya bila sudah lengkap (kunci/alamat); selain itu Google, sama seperti sebelumnya.
        if (config.usesAi) {
            return@withContext aiTranslator.translateLines(lines, config, targetLanguage, sourceLanguage, mode, onProgress)
        }
        val output = lines.toMutableList()
        val eligible = lines.indices.filter { lines[it].text.isNotBlank() }
        var completed = 0
        onProgress(0, eligible.size)

        if (mode == "meaning") {
            translateMeaning(lines, eligible, targetLanguage, sourceLanguage, output, onProgress)
            return@withContext output
        }

        for (index in eligible) {
            currentCoroutineContext().ensureActive()
            val line = lines[index]
            val key = cacheKey(sourceLanguage, targetLanguage, mode, line.text)
            val cached = preferences.getString(key, null)
            val value = cached?.takeIf(String::isNotBlank) ?: when (mode) {
                "romanization" -> transliterate(line.text, "Any-Latin; Latin-ASCII")
                "pronunciation" -> pronunciation(line.text, targetLanguage)
                else -> requestTranslation(line.text, targetLanguage, sourceLanguage)?.second
            }
            if (!value.isNullOrBlank()) {
                output[index] = line.copy(translation = value)
                if (cached.isNullOrBlank()) saveCachedTranslation(key, value)
            }
            completed++
            onProgress(completed, eligible.size)
            // Small pacing gap for the unofficial Google endpoint; local modes do not need it.
            if (mode == "meaning") delay(90)
        }
        output
    }

    /**
     * Mode "meaning": satu permintaan HTTP per ~30 baris (bukan satu per baris + jeda), beberapa permintaan berjalan
     * paralel, dan cache ditulis sekali per kelompok. Tiap baris diberi penanda bernomor `[[n]]` sehingga hasil dipetakan
     * lewat nomor, bukan lewat posisi: baris yang penandanya rusak diminta ulang satu per satu, sisanya tetap terpakai.
     */
    private suspend fun translateMeaning(
        lines: List<LyricLine>,
        eligible: List<Int>,
        targetLanguage: String,
        sourceLanguage: String,
        output: MutableList<LyricLine>,
        onProgress: (completed: Int, total: Int) -> Unit,
    ) {
        val total = eligible.size
        val done = AtomicInteger(0)
        val pending = ArrayList<Int>()
        for (index in eligible) {
            val cached = preferences.getString(cacheKey(sourceLanguage, targetLanguage, "meaning", lines[index].text), null)
                ?.takeIf(String::isNotBlank)
            if (cached != null) {
                output[index] = lines[index].copy(translation = cached)
                onProgress(done.incrementAndGet(), total)
            } else {
                pending += index
            }
        }
        if (pending.isEmpty()) return

        val batches = ArrayList<List<Int>>()
        var current = ArrayList<Int>()
        var weight = 0
        for (index in pending) {
            // Dihitung dari panjang setelah di-encode URL (huruf non-Latin bisa 9x lebih panjang).
            val w = URLEncoder.encode(lines[index].text, Charsets.UTF_8.name()).length + MARKER_WEIGHT
            if (current.isNotEmpty() && (weight + w > BATCH_ENCODED_CHARS || current.size >= BATCH_LINES)) {
                batches += current
                current = ArrayList()
                weight = 0
            }
            current += index
            weight += w
        }
        if (current.isNotEmpty()) batches += current

        val gate = Semaphore(MAX_PARALLEL_REQUESTS)
        coroutineScope {
            batches.map { batch ->
                async {
                    gate.withPermit {
                        currentCoroutineContext().ensureActive()
                        val grouped = requestBatch(batch.map { lines[it].text }, targetLanguage, sourceLanguage)
                        val fresh = HashMap<String, String>()
                        for ((pos, index) in batch.withIndex()) {
                            val value = grouped[pos]
                                ?: requestTranslation(lines[index].text, targetLanguage, sourceLanguage)?.second
                            if (!value.isNullOrBlank()) {
                                output[index] = lines[index].copy(translation = value)
                                fresh[cacheKey(sourceLanguage, targetLanguage, "meaning", lines[index].text)] = value
                            }
                            onProgress(done.incrementAndGet(), total)
                        }
                        saveCachedTranslations(fresh)
                    }
                }
            }.awaitAll()
        }
    }

    /** Menerjemahkan beberapa baris sekaligus; hasil: nomor-baris-dalam-kelompok -> terjemahan (yang gagal dibaca tidak ada). */
    private suspend fun requestBatch(texts: List<String>, targetLanguage: String, sourceLanguage: String): Map<Int, String> {
        if (texts.size < 2) return emptyMap()
        val payload = texts.withIndex().joinToString("\n") { (i, t) -> "[[$i]] ${t.replace('\n', ' ')}" }
        val translated = requestTranslation(payload, targetLanguage, sourceLanguage)?.second ?: return emptyMap()
        val marks = MARKER.findAll(translated).toList()
        val result = HashMap<Int, String>()
        for ((n, mark) in marks.withIndex()) {
            val index = mark.groupValues[1].toIntOrNull() ?: continue
            if (index !in texts.indices || index in result) continue
            val end = if (n + 1 < marks.size) marks[n + 1].range.first else translated.length
            val value = translated.substring(mark.range.last + 1, end).trim()
            if (value.isNotBlank()) result[index] = value
        }
        return result
    }

    private fun saveCachedTranslations(entries: Map<String, String>) {
        if (entries.isEmpty()) return
        val editor = preferences.edit()
        if (preferences.all.size + entries.size > MAX_CACHE_ENTRIES) editor.clear()
        entries.forEach { (k, v) -> editor.putString(k, v) }
        editor.apply()
    }

    /** Converts the original lyric to Latin script; ICU transliteration works offline on-device. */
    private fun transliterate(text: String, rule: String): String = runCatching {
        Transliterator.getInstance(rule).transliterate(text)
    }.getOrDefault(text)

    /** Writes the lyric phonetically in the selected language's script, without changing its meaning. */
    private fun pronunciation(text: String, targetLanguage: String): String {
        val rule = when (targetLanguage.lowercase()) {
            "ja" -> "Any-Hiragana"
            "ko" -> "Any-Hangul"
            "zh" -> "Any-Han"
            else -> "Any-Latin"
        }
        return transliterate(text, rule)
    }

    private suspend fun requestTranslation(text: String, targetLanguage: String, sourceLanguage: String = "auto"): Pair<String, String>? =
        withContext(Dispatchers.IO) {
            if (text.isBlank() || text.length > MAX_LINE_LENGTH) return@withContext null
            var connection: HttpURLConnection? = null
            try {
                val query = URLEncoder.encode(text, Charsets.UTF_8.name())
                val url = URL(
                    "$ENDPOINT?client=gtx&sl=${URLEncoder.encode(sourceLanguage, Charsets.UTF_8.name())}&tl=${URLEncoder.encode(targetLanguage, Charsets.UTF_8.name())}" +
                        "&dt=t&q=$query",
                )
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "MusicVerse/1.0 Android")
                }
                if (connection.responseCode !in 200..299) return@withContext null
                val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val root = JSONArray(body)
                val detectedLanguage = root.optString(2).lowercase()
                val segments = root.optJSONArray(0) ?: return@withContext null
                val translated = buildString {
                    for (index in 0 until segments.length()) {
                        val segment = segments.optJSONArray(index) ?: continue
                        append(segment.optString(0))
                    }
                }.trim()
                if (detectedLanguage.isBlank() || translated.isBlank()) null
                else detectedLanguage to translated
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.d(TAG, "Lyrics translation request failed", error)
                null
            } finally {
                connection?.disconnect()
            }
        }

    /** Hapus seluruh cache lokal terjemahan. */
    fun clearCache() {
        preferences.edit().clear().apply()
        aiTranslator.clearCache()
    }

    private fun saveCachedTranslation(key: String, value: String) {
        if (preferences.all.size >= MAX_CACHE_ENTRIES && !preferences.contains(key)) {
            // Keep app-private cache bounded; clearing it is preferable to unbounded growth.
            preferences.edit().clear().putString(key, value).apply()
        } else {
            preferences.edit().putString(key, value).apply()
        }
    }

    private fun cacheKey(source: String, target: String, mode: String, text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$source|$target|$mode|$text".toByteArray(Charsets.UTF_8))
        return "line_" + digest.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val ENDPOINT = "https://translate.googleapis.com/translate_a/single"
        const val MAX_LINE_LENGTH = 4_000
        const val BATCH_ENCODED_CHARS = 5_500
        const val BATCH_LINES = 30
        const val MARKER_WEIGHT = 12
        const val MAX_PARALLEL_REQUESTS = 3
        val MARKER = Regex("""\[\s*\[\s*(\d+)\s*]\s*]""")
        const val MAX_CACHE_ENTRIES = 2_000
        const val TAG = "MvLyricsTranslate"
    }
}
