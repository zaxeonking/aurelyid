package com.musicverse.shared.account.sync

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Sync akun lewat Firestore (menggantikan Supabase untuk Playlist/Artis/Pengaturan, 6.1.1). Hemat kuota gratis
 * (baca 50.000 / tulis 20.000 per hari):
 * - SATU dokumen per playlist (`syncPlaylists/{id}`: metadata + `tracksJson`), bukan satu dokumen per lagu;
 * - artis diikuti = satu dokumen (`syncMeta/artists`), pengaturan = satu dokumen (`syncMeta/settings`);
 * - dokumen yang isinya tidak berubah TIDAK ditulis ulang (dibandingkan dengan hasil baca terakhir).
 * Bentuk baris yang dikembalikan sama dengan tabel Supabase, ditambah `deleted`/`deleted_at_ms`/`tracks_known` untuk
 * batu nisan playlist (Langkah 4). Dokumen tidak pernah dihapus; playlist terhapus = `deleted = true` + lagu kosong.
 * Batas Firestore: dokumen maks. 1 MiB; playlist yang tracksJson-nya melebihi [MAX_TRACKS_JSON_CHARS] ditolak
 * (`account_sync_playlist_too_large`) daripada dipotong diam-diam.
 */
class FirestoreAccountSyncApi(
    private val docs: SyncDocStore,
) : AccountSyncTransport {
    private val json = Json { ignoreUnknownKeys = true }

    /** Hasil baca terakhir (diisi fetch, dipakai upsert untuk melewati dokumen yang tidak berubah). */
    private var playlistCache: Map<String, Map<String, Any>> = emptyMap()
    private var artistsHash: String? = null
    private var settingsHash: String? = null

    /** Playlist hidup pada [upsertPlaylists] terakhir (untuk menulis daftar lagu kosong). */
    private var liveIds: Set<String> = emptySet()

    override suspend fun fetchPlaylists(): AppResult<JsonElement> {
        val all =
            when (val r = docs.list(COL_PLAYLISTS)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        playlistCache = all
        return Outcome.Ok(
            buildJsonArray {
                for ((_, d) in all) {
                    val id = d["playlistId"] as? String ?: continue
                    add(
                        buildJsonObject {
                            put("playlist_id", JsonPrimitive(id))
                            put("name", JsonPrimitive(d["name"] as? String ?: ""))
                            put("position", JsonPrimitive((d["position"] as? Long) ?: 0L))
                            put("created_at_ms", JsonPrimitive((d["createdAtMs"] as? Long) ?: 0L))
                            put("updated_at_ms", JsonPrimitive((d["updatedAtMs"] as? Long) ?: 0L))
                            val src = (d["sourceId"] as? String).orEmpty()
                            put("source_id", if (src.isEmpty()) JsonNull else JsonPrimitive(src))
                            put("pinned", JsonPrimitive((d["pinned"] as? Boolean) ?: false))
                            put("deleted", JsonPrimitive((d["deleted"] as? Boolean) ?: false))
                            put("deleted_at_ms", JsonPrimitive((d["deletedAtMs"] as? Long) ?: 0L))
                            // false = dokumen baru berisi metadata (lagu belum terunggah): engine tidak boleh menganggap lagunya dihapus.
                            put("tracks_known", JsonPrimitive(d["tracksJson"] is String))
                        },
                    )
                }
            },
        )
    }

    /** Memakai hasil [fetchPlaylists] (satu siklus sync = satu kali baca); tanpa itu, baca sendiri. */
    override suspend fun fetchPlaylistTracks(): AppResult<JsonElement> {
        if (playlistCache.isEmpty()) {
            when (val r = docs.list(COL_PLAYLISTS)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> playlistCache = r.value
            }
        }
        val out = ArrayList<JsonElement>()
        for ((_, d) in playlistCache) {
            val id = d["playlistId"] as? String ?: continue
            if (d["deleted"] == true) continue
            val text = d["tracksJson"] as? String ?: continue
            val arr = runCatching { json.parseToJsonElement(text).jsonArray }.getOrNull() ?: continue
            for (row in arr) {
                val o = row as? JsonObject ?: continue
                out.add(JsonObject(o + ("playlist_id" to JsonPrimitive(id))))
            }
        }
        return Outcome.Ok(JsonArray(out))
    }

    override suspend fun fetchFollowedArtists(): AppResult<JsonElement> =
        fetchMetaArray(META_ARTISTS) { artistsHash = it }

    override suspend fun fetchSettings(): AppResult<JsonElement> = fetchMetaArray(META_SETTINGS) { settingsHash = it }

    /** Metadata playlist hidup dari [upsertPlaylists] terakhir; DITULIS bersama daftar lagu di [upsertPlaylistTracks] (satu `set()` per playlist). */
    private var pendingMeta: Map<String, Map<String, Any>> = emptyMap()
    private var uploadListener: ((Int, Int) -> Unit)? = null

    override fun setUploadProgress(listener: ((done: Int, total: Int) -> Unit)?) {
        uploadListener = listener
    }

    /**
     * Playlist hidup TIDAK ditulis di sini: metadatanya ditahan di [pendingMeta] lalu ditulis bersama `tracksJson` dalam
     * SATU dokumen per playlist ([upsertPlaylistTracks]), jadi dokumen tidak pernah setengah jadi (dulu metadata saja
     * tertulis, lagu tidak). Batu nisan (playlist terhapus) ditulis langsung. Satu dokumen gagal tidak menghentikan yang lain.
     */
    override suspend fun upsertPlaylists(rows: JsonArray): AppResult<String> {
        var written = 0
        var failure: MvError? = null
        val live = LinkedHashSet<String>()
        val meta = LinkedHashMap<String, Map<String, Any>>()
        for (row in rows) {
            val o = row as? JsonObject ?: continue
            val id = o.str("playlist_id") ?: continue
            val docId = docIdFor(id)
            val deleted = o["deleted"]?.jsonPrimitive?.booleanOrNull ?: false
            if (!deleted) {
                live += id
                meta[docId] =
                    mapOf<String, Any>(
                        "playlistId" to id,
                        "name" to (o.str("name") ?: ""),
                        "position" to (o.lng("position") ?: 0L),
                        "createdAtMs" to (o.lng("created_at_ms") ?: 0L),
                        "updatedAtMs" to (o.lng("updated_at_ms") ?: 0L),
                        "sourceId" to (o.str("source_id") ?: ""),
                        "pinned" to (o["pinned"]?.jsonPrimitive?.booleanOrNull ?: false),
                        "deleted" to false,
                        "v" to 1L,
                    )
                continue
            }
            // Batu nisan: dokumen tetap ada (tanpa izin hapus) tetapi daftar lagunya dikosongkan.
            val fields =
                mapOf<String, Any>(
                    "playlistId" to id,
                    "deleted" to true,
                    "deletedAtMs" to (o.lng("deleted_at_ms") ?: 0L),
                    "tracksJson" to EMPTY_TRACKS,
                    "trackHash" to fnv(EMPTY_TRACKS),
                    "trackCount" to 0L,
                    "v" to 1L,
                )
            val old = playlistCache[docId]
            if (old != null && fields.all { (k, v) -> old[k] == v }) continue
            when (val r = docs.set(COL_PLAYLISTS, docId, fields)) {
                is Outcome.Err -> if (failure == null) failure = r.error
                is Outcome.Ok -> {
                    playlistCache = playlistCache + (docId to ((old ?: emptyMap()) + fields))
                    written++
                }
            }
        }
        liveIds = live
        pendingMeta = meta
        val f = failure
        return if (f != null) Outcome.Err(f) else Outcome.Ok("pending=${meta.size} written=$written")
    }

    override suspend fun upsertPlaylistTracks(rows: JsonArray): AppResult<String> {
        val byPlaylist = LinkedHashMap<String, MutableList<JsonObject>>()
        for (row in rows) {
            val o = row as? JsonObject ?: continue
            val id = o.str("playlist_id") ?: continue
            byPlaylist.getOrPut(id) { ArrayList() }.add(JsonObject(o - "user_id" - "revision" - "playlist_id"))
        }
        // Playlist hidup yang kini kosong tidak punya baris lagu sama sekali: tetap tulis daftar kosong, kalau tidak
        // lagu lamanya tertinggal di cloud dan perangkat lain tidak ikut mengosongkan.
        for (id in liveIds) if (id !in byPlaylist) byPlaylist[id] = ArrayList()
        var written = 0
        var failure: MvError? = null
        var done = 0
        val total = byPlaylist.size
        uploadListener?.invoke(0, total)
        for ((id, list) in byPlaylist) {
            val docId = docIdFor(id)
            val meta = pendingMeta[docId].orEmpty()
            val text = JsonArray(list.sortedBy { it.lng("position") ?: 0L }).toString()
            val fields: Map<String, Any> =
                if (text.length > MAX_TRACKS_JSON_CHARS) {
                    // Ditolak, bukan dipotong diam-diam: hanya metadata yang ditulis, kegagalan dilaporkan di akhir.
                    if (failure == null) failure = MvError.BadResponse("account_sync_playlist_too_large")
                    meta
                } else {
                    meta + mapOf<String, Any>("playlistId" to id, "tracksJson" to text, "trackHash" to fnv(text), "trackCount" to list.size.toLong())
                }
            val old = playlistCache[docId]
            val unchanged = fields.isEmpty() || (old != null && fields.all { (k, v) -> old[k] == v })
            if (!unchanged) {
                when (val r = docs.set(COL_PLAYLISTS, docId, fields)) {
                    is Outcome.Err -> if (failure == null) failure = r.error
                    is Outcome.Ok -> {
                        playlistCache = playlistCache + (docId to ((old ?: emptyMap()) + fields))
                        written++
                    }
                }
            }
            done++
            uploadListener?.invoke(done, total)
        }
        pendingMeta = emptyMap()
        val f = failure
        return if (f != null) Outcome.Err(f) else Outcome.Ok("written=$written")
    }

    override suspend fun upsertFollowedArtists(rows: JsonArray): AppResult<String> =
        upsertMetaArray(META_ARTISTS, rows, artistsHash) { artistsHash = it }

    override suspend fun upsertSettings(rows: JsonArray): AppResult<String> =
        upsertMetaArray(META_SETTINGS, rows, settingsHash) { settingsHash = it }

    private suspend fun fetchMetaArray(
        id: String,
        remember: (String?) -> Unit,
    ): AppResult<JsonElement> {
        val doc =
            when (val r = docs.get(COL_META, id)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        val text = doc?.get("json") as? String
        remember(doc?.get("hash") as? String)
        val arr = text?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() } as? JsonArray
        return Outcome.Ok(arr ?: JsonArray(emptyList()))
    }

    private suspend fun upsertMetaArray(
        id: String,
        rows: JsonArray,
        knownHash: String?,
        remember: (String?) -> Unit,
    ): AppResult<String> {
        val stripped = JsonArray(rows.mapNotNull { (it as? JsonObject)?.let { o -> JsonObject(o - "user_id" - "revision") } })
        val text = stripped.toString()
        val hash = fnv(text)
        if (knownHash == hash) return Outcome.Ok("written=0")
        val fields = mapOf<String, Any>("json" to text, "hash" to hash, "count" to stripped.size.toLong(), "v" to 1L)
        return when (val r = docs.set(COL_META, id, fields)) {
            is Outcome.Err -> r
            is Outcome.Ok -> {
                remember(hash)
                Outcome.Ok("written=1")
            }
        }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.lng(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

    companion object {
        const val COL_PLAYLISTS = "syncPlaylists"
        const val COL_META = "syncMeta"
        const val META_ARTISTS = "artists"
        const val META_SETTINGS = "settings"

        /** Batas aman di bawah 1 MiB dokumen Firestore (sisa untuk metadata + overhead). */
        const val MAX_TRACKS_JSON_CHARS = 700_000

        private const val EMPTY_TRACKS = "[]"

        /** Id dokumen aman: karakter selain huruf/angka/`-`/`_` di-escape; awalan `p_` mencegah id khusus (`.`, `__x__`). */
        fun docIdFor(playlistId: String): String =
            buildString {
                append("p_")
                for (c in playlistId) {
                    if (c.isLetterOrDigit() && c.code < 128 || c == '-' || c == '_') {
                        append(c)
                    } else {
                        append('~').append(c.code.toString(16).padStart(4, '0'))
                    }
                }
            }

        /** FNV-1a 64-bit (penanda "isi berubah?"; bukan keamanan). */
        fun fnv(text: String): String {
            var h = -3750763034362895579L
            for (c in text) {
                h = h xor c.code.toLong()
                h *= 1099511628211L
            }
            return h.toULong().toString(16)
        }
    }
}
