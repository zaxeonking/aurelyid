package com.musicverse.shared.data.stored

import com.musicverse.shared.data.dto.asObjectOrNull
import com.musicverse.shared.data.dto.isJsonTrue
import com.musicverse.shared.data.dto.numberOrNull
import com.musicverse.shared.data.dto.stringOrNull
import com.musicverse.shared.domain.player.CROSSFADE_OPTIONS_S
import com.musicverse.shared.domain.player.DEFAULT_CROSSFADE_S
import com.musicverse.shared.domain.player.PlayerPrefs
import com.musicverse.shared.domain.player.RepeatMode
import com.musicverse.shared.domain.player.SavedSession
import com.musicverse.shared.domain.track.Track
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlin.math.floor

/**
 * PEMBACA data pemutar legacy: preferensi (`musicverse.player.prefs.v1`, `useAudioPlayerController.ts`) dan sesi
 * tersimpan, dua kunci: antrean (`musicverse.player.queue.v1`) dan posisi (`musicverse.player.position.v1`),
 * `utils/playerSession.ts`. Hanya membaca nilai JSON yang sudah diparse; `null` = kunci kosong, rusak, atau tak
 * terbaca (legacy: `readJson` bukan `ok`). Kunci/berkas dan penulis = Fase 10. Data dianggap tidak tepercaya.
 */

/** Bilangan bulat JSON (`Number.isInteger`): angka hingga tanpa pecahan. `2.0` dan `-0` ikut; string tidak. */
private fun JsonElement?.integerOrNull(): Double? {
    val d = numberOrNull() ?: return null
    return if (d.isFinite() && d == floor(d)) d else null
}

/**
 * Padanan `loadPrefs`. Bukan objek (kosong/rusak/null/angka/string/array) -> bawaan. `shuffle` hanya JSON `true`;
 * `repeat` hanya `once`/`one` (selain itu `off`); `crossfadeSeconds` hanya salah satu [CROSSFADE_OPTIONS_S] sebagai
 * ANGKA (string "5" tidak), selain itu [DEFAULT_CROSSFADE_S] (data lama tanpa kolom ini juga).
 */
fun readPlayerPrefs(value: JsonElement?): PlayerPrefs {
    val obj = value.asObjectOrNull() ?: return PlayerPrefs()
    val crossfade = obj["crossfadeSeconds"].integerOrNull()
    return PlayerPrefs(
        shuffle = obj["shuffle"].isJsonTrue(),
        repeat = RepeatMode.fromStoredName(obj["repeat"].stringOrNull()),
        crossfadeSeconds = CROSSFADE_OPTIONS_S.firstOrNull { it.toDouble() == crossfade } ?: DEFAULT_CROSSFADE_S,
    )
}

/**
 * Padanan `loadPlayerSession`; null bila kosong, rusak, atau tidak konsisten.
 *
 * - `tracks` harus array. SATU item yang gagal [parseStoredTrack] atau ID ganda menolak SELURUH sesi (menggeser indeks
 *   = memutar lagu yang salah). Versi (`v`) tidak diperiksa.
 * - `index` harus ANGKA bulat di dalam antrean; antrean kosong -> null.
 * - `shuffleOrder` dipakai bila array sepanjang antrean berisi bilangan bulat unik di dalam jangkauan; selain itu null
 *   (sesi tetap dipulihkan).
 * - Posisi dipakai hanya bila `trackId` sama dengan ID lagu aktif dan `seconds` angka hingga > 0; selain itu 0.
 */
fun readPlayerSession(
    queue: JsonElement?,
    position: JsonElement?,
): SavedSession? {
    val raw = queue.asObjectOrNull() ?: return null
    val items = raw["tracks"] as? JsonArray ?: return null

    val tracks = ArrayList<Track>(items.size)
    val seen = HashSet<String>()
    for (item in items) {
        val track = parseStoredTrack(item) ?: return null
        if (!seen.add(track.id.value)) return null
        tracks.add(track)
    }
    val indexValue = raw["index"].integerOrNull() ?: return null
    if (indexValue < 0.0 || indexValue >= tracks.size) return null
    val index = indexValue.toInt()

    return SavedSession(
        queue = tracks,
        index = index,
        shuffleOrder = readShuffleOrder(raw["shuffleOrder"], tracks.size),
        positionSeconds = readPosition(position, tracks[index].id.value),
    )
}

private fun readShuffleOrder(
    value: JsonElement?,
    size: Int,
): List<Int>? {
    val array = value as? JsonArray ?: return null
    if (array.size != size) return null
    val order = ArrayList<Int>(size)
    val seen = HashSet<Int>()
    for (element in array) {
        val n = element.integerOrNull() ?: return null
        if (n < 0.0 || n >= size) return null
        val i = n.toInt()
        if (!seen.add(i)) return null
        order.add(i)
    }
    return order
}

private fun readPosition(
    position: JsonElement?,
    activeId: String,
): Double {
    val obj = position.asObjectOrNull() ?: return 0.0
    if (obj["trackId"].stringOrNull() != activeId) return 0.0
    val seconds = obj["seconds"].numberOrNull() ?: return 0.0
    return if (seconds.isFinite() && seconds > 0.0) seconds else 0.0
}

/**
 * Padanan `savedPositionAt`: epoch ms posisi tersimpan terakhir ditulis JS; 0 bila tidak diketahui. Hanya angka hingga
 * (boleh negatif/pecahan, tidak dipotong); string -> 0. Dipakai membandingkan dengan catatan native (Fase 12).
 */
fun readSavedPositionAt(position: JsonElement?): Double {
    val at = position.asObjectOrNull()?.get("at").numberOrNull() ?: return 0.0
    return if (at.isFinite()) at else 0.0
}
