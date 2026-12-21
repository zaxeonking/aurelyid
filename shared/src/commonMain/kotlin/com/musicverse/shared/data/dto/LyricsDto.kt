package com.musicverse.shared.data.dto

import com.musicverse.shared.core.text.trimJs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** Asal rekaman lirik mentah (`LrclibRecord.source` di `lyricsApi.ts`). YouTube Music menyusul di 9.5c. */
enum class LyricsSource { Lrclib, Netease, Ovh }

/**
 * Satu rekaman lirik mentah (`LrclibRecord`): bentuk bersama LRCLIB, NetEase, dan lyrics.ovh sebelum dicocokkan,
 * diurutkan, atau diparse jadi baris (itu Fase 17). Teks lirik TIDAK dipangkas (hanya dicek tidak kosong).
 */
data class LyricsRecordDto(
    val trackName: String,
    val artistName: String,
    /** Durasi lagu pada data lirik, detik (boleh pecahan); `null` bila tidak ada. */
    val durationSeconds: Double?,
    val instrumental: Boolean,
    val plainLyrics: String?,
    val syncedLyrics: String?,
    val source: LyricsSource,
)

/** Hasil pencarian NetEase (`NeteaseSong`); [id] angka JSON sebagai teks. */
data class NeteaseSongDto(
    val id: String,
    val name: String,
    /** Nama artis digabung ", " (nama kosong dibuang). */
    val artist: String,
    val durationSeconds: Double?,
)

/** String hanya bila tidak kosong setelah `trim()` JS; nilai ASLI (tak dipangkas) yang dikembalikan. */
private fun JsonElement?.nonBlankTextOrNull(): String? = stringOrNull()?.takeIf { it.trimJs() != "" }

/** Padanan `Number.isFinite(x)` pada angka JSON: angka apa pun yang berhingga (JSON tak punya NaN/Infinity). */
private fun JsonElement?.finiteNumberOrNull(): Double? = numberOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }

/**
 * Padanan `asRecord` (`lyricsApi.ts`). Objek JSON -> rekaman; `null`/string/angka/boolean -> `null`.
 * Array JSON juga lolos `typeof === 'object'` di legacy dan menjadi rekaman KOSONG (semua kolom bawaan); itu
 * dipertahankan karena memengaruhi aturan "galat hanya bila tidak ada rekaman" di `lrclibRecords`.
 */
fun parseLrclibRecord(element: JsonElement?): LyricsRecordDto? {
    if (element == null || element is JsonNull) return null
    val obj = element as? JsonObject
    if (obj == null && element !is JsonArray) return null
    return LyricsRecordDto(
        trackName = obj?.get("trackName").text(),
        artistName = obj?.get("artistName").text(),
        durationSeconds = obj?.get("duration").finiteNumberOrNull(),
        instrumental = obj?.get("instrumental").isJsonTrue(),
        plainLyrics = obj?.get("plainLyrics").nonBlankTextOrNull(),
        syncedLyrics = obj?.get("syncedLyrics").nonBlankTextOrNull(),
        source = LyricsSource.Lrclib,
    )
}

/** `/search`: hanya array JSON yang dibaca (bukan array = kosong); elemen yang bukan objek dilewati. */
fun parseLrclibList(element: JsonElement?): List<LyricsRecordDto> =
    (element as? JsonArray).orEmpty().mapNotNull { parseLrclibRecord(it) }

private fun JsonElement?.namesOf(): String =
    (this as? JsonArray)
        .orEmpty()
        .map { it.asObjectOrNull()?.get("name").text() }
        .filter { it != "" }
        .joinToString(", ")

/**
 * Padanan `parseNeteaseSongs`: `result.songs` (array) berisi `id` angka dan `name` string. Artis dari `artists`
 * bila array, kalau tidak dari `ar` bila array (`artists` array kosong tetap dipakai). Durasi `duration`, lalu
 * `dt` (milidetik) -> detik. Isi tak berbentuk = daftar kosong.
 */
fun parseNeteaseSongs(body: JsonElement?): List<NeteaseSongDto> {
    val result = body.asObjectOrNull()?.get("result").asObjectOrNull()
    val songs = result?.get("songs") as? JsonArray ?: return emptyList()
    return songs.mapNotNull { raw ->
        val item = raw.asObjectOrNull() ?: return@mapNotNull null
        val id = item["id"].let { if (it.numberOrNull() != null) it.idTextOrNull() else null }
        val name = item["name"].stringOrNull()
        if (id == null || name == null) return@mapNotNull null
        val artists = item["artists"] as? JsonArray ?: item["ar"] as? JsonArray
        val millis = item["duration"].numberOrNull() ?: item["dt"].numberOrNull()
        NeteaseSongDto(id, name, artists.namesOf(), millis?.let { it / 1000.0 })
    }
}

/** `[menit:dd` dengan menit 1-3 angka (cek legacy `/\[\d{1,3}:\d{2}/`): lirik NetEase tanpa waktu dibuang. */
private val LRC_TIMESTAMP = Regex("\\[\\d{1,3}:\\d{2}")

/**
 * Padanan pengambilan `lrc.lyric` di `neteaseRecords`: teks LRC mentah bila string dan memuat penanda waktu;
 * selain itu `null`. Kredit belum dibuang (lihat `stripLyricCredits`).
 */
fun parseNeteaseLyric(body: JsonElement?): String? {
    val obj = body as? JsonObject ?: return null
    val lyric = obj["lrc"].asObjectOrNull()?.get("lyric").stringOrNull() ?: return null
    return lyric.takeIf { LRC_TIMESTAMP.containsMatchIn(it) }
}

/** lyrics.ovh: `lyrics` string yang tidak kosong setelah `trim()` JS, sudah dipangkas; selain itu `null`. */
fun parseOvhLyrics(body: JsonElement?): String? =
    body.asObjectOrNull()?.get("lyrics").stringOrNull()?.trimJs()?.takeIf { it != "" }
