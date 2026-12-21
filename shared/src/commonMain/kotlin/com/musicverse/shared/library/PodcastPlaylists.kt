package com.musicverse.shared.library

import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.playlist.LIKED_ID
import com.musicverse.shared.domain.playlist.LIKED_PODCASTS_ID
import com.musicverse.shared.domain.playlist.UserPlaylist
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray

/**
 * Kunci daftar id playlist yang ditandai sebagai PODCAST. Berawalan `mv:` supaya ikut Cadangan/Pulihkan (`isBackupKey`).
 * Podcast tetap playlist buatan biasa (lagu, pemutaran, ganti nama, hapus tidak berubah); tanda ini hanya menentukan
 * di mana ia tampil: halaman Podcasts (bukan daftar Playlist di Pustaka). Disimpan di `kv`, jadi tanpa migrasi skema.
 */
const val PODCAST_PLAYLISTS_KEY = "mv:podcastPlaylists:v1"

/** Batas aman satu nilai `kv` (playlist buatan maksimal 100, jadi ini tak pernah tercapai dalam pemakaian wajar). */
const val MAX_PODCAST_IDS = 200

/** Toleran: bukan array = kosong; elemen bukan teks / kosong dilewati; id kembar dibuang; "Lagu Disukai" tidak pernah podcast. */
fun parsePodcastIds(raw: String?): Set<String> {
    if (raw == null) return emptySet()
    val array =
        try {
            Json.parseToJsonElement(raw) as? JsonArray
        } catch (_: Exception) {
            null
        } ?: return emptySet()
    val out = LinkedHashSet<String>()
    for (item in array) {
        val id = (item as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
        if (id.isEmpty() || id == LIKED_ID || id == LIKED_PODCASTS_ID) continue
        out += id
        if (out.size >= MAX_PODCAST_IDS) break
    }
    return out
}

fun encodePodcastIds(ids: Set<String>): String =
    buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } }.toString()

/** [ids] setelah [id] ditandai ([podcast] = true) atau dilepas tandanya. "Lagu Disukai" diabaikan. */
fun podcastIdsWith(
    ids: Set<String>,
    id: String,
    podcast: Boolean,
): Set<String> =
    when {
        id == LIKED_ID || id == LIKED_PODCASTS_ID -> ids
        podcast -> if (id in ids) ids else (LinkedHashSet(ids).also { it.add(id) }).toSet()
        else -> ids - id
    }

/** Playlist buatan yang BUKAN podcast (isi daftar Playlist di Pustaka). */
fun List<UserPlaylist>.withoutPodcasts(ids: Set<String>): List<UserPlaylist> = filter { it.id !in ids && it.id != LIKED_PODCASTS_ID }

/** Seperti [withoutPodcasts], untuk ringkasan (Pustaka). */
fun List<com.musicverse.shared.domain.playlist.UserPlaylistSummary>.withoutPodcastSummaries(ids: Set<String>): List<com.musicverse.shared.domain.playlist.UserPlaylistSummary> =
    filter { it.id !in ids && it.id != LIKED_PODCASTS_ID }

/**
 * Playlist buatan yang ditandai podcast, urut seperti [this] (urutan repositori). "Lagu Disukai" tak pernah ikut;
 * "Liked Podcasts" (bawaan) selalu ikut dan selalu paling atas, seperti Liked Songs di Pustaka.
 */
fun List<UserPlaylist>.podcastsOnly(ids: Set<String>): List<UserPlaylist> {
    val shown = filter { (it.id in ids || it.id == LIKED_PODCASTS_ID) && it.id != LIKED_ID }
    return shown.filter { it.id == LIKED_PODCASTS_ID } + shown.filter { it.id != LIKED_PODCASTS_ID }
}

/** Seperti [podcastsOnly], untuk ringkasan (layar Podcast). */
fun List<com.musicverse.shared.domain.playlist.UserPlaylistSummary>.podcastSummariesOnly(ids: Set<String>): List<com.musicverse.shared.domain.playlist.UserPlaylistSummary> {
    val shown = filter { (it.id in ids || it.id == LIKED_PODCASTS_ID) && it.id != LIKED_ID }
    return shown.filter { it.id == LIKED_PODCASTS_ID } + shown.filter { it.id != LIKED_PODCASTS_ID }
}

/** Penyimpanan tanda podcast di [KeyValueStore] ([PODCAST_PLAYLISTS_KEY]). Bacaan rusak = kosong; tulis gagal tidak dilempar. */
class PodcastPlaylistStore(
    private val store: KeyValueStore,
) {
    /** Tanda tersimpan + "Liked Podcasts" (bawaan, selalu podcast; tidak ikut ditulis ke `kv` kecuali lewat [write]). */
    suspend fun read(): Set<String> = parsePodcastIds(store.get(PODCAST_PLAYLISTS_KEY)) + LIKED_PODCASTS_ID

    suspend fun write(ids: Set<String>) {
        store.set(PODCAST_PLAYLISTS_KEY, encodePodcastIds(ids - LIKED_PODCASTS_ID))
    }
}
