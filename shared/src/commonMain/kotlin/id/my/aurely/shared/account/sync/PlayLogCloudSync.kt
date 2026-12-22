package id.my.aurely.shared.account.sync

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome
import id.my.aurely.shared.data.storage.KeyValueStore
import id.my.aurely.shared.domain.history.MAX_PLAY_LOG_ENTRIES
import id.my.aurely.shared.domain.history.PlayLogEntry
import id.my.aurely.shared.domain.repository.PlayLogRepository
import id.my.aurely.shared.domain.track.Track
import id.my.aurely.shared.domain.track.TrackId
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * Sync log pemutaran (sumber Listening Recap, Riwayat, dan statistik) lewat Firestore: SATU dokumen
 * `users/{uid}/syncMeta/playLog`. Log lokal dibatasi [MAX_PLAY_LOG_ENTRIES], jadi satu dokumen cukup.
 *
 * Penggabungan = gabungan lokal dan cloud (kunci = waktu + id lagu), jadi pemutaran dari dua perangkat saling
 * melengkapi. Penghapusan ("Hapus dari riwayat" / "Hapus seluruh riwayat") dikenali lewat snapshot unggahan terakhir:
 * kunci yang ada di snapshot tetapi hilang dari lokal = dihapus di perangkat ini, dicatat di daftar `removed` supaya
 * perangkat lain ikut membuangnya dan tidak menghidupkannya lagi. Entri yang hilang karena dipangkas batas jumlah
 * (lebih lama dari entri lokal tertua saat log penuh) tidak dihitung sebagai penghapusan.
 */
class PlayLogCloudSync(
    private val docs: SyncDocStore,
    private val playLog: PlayLogRepository,
    private val store: KeyValueStore,
) {
    suspend fun sync(uid: String): AppResult<Unit> {
        val doc =
            when (val r = docs.get(COL_META, DOC_ID)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        val cloud = parse(doc?.get("json") as? String)
        val cloudHash = doc?.get("hash") as? String

        val localByKey = LinkedHashMap<String, PlayLogEntry>()
        for (e in playLog.entries().first()) localByKey.putIfAbsent(keyOf(e), e)
        val previous = readSnapshot(uid)

        val oldestLocal = if (localByKey.size >= MAX_PLAY_LOG_ENTRIES) localByKey.values.minOf { it.at } else Long.MIN_VALUE
        val removed = LinkedHashSet<String>(cloud.removed)
        if (previous != null) {
            for (k in previous) if (k !in localByKey && atOf(k) > oldestLocal) removed += k
        }

        val merged = LinkedHashMap<String, PlayLogEntry>()
        for (e in localByKey.values) if (keyOf(e) !in removed) merged.putIfAbsent(keyOf(e), e)
        for (e in cloud.entries) if (keyOf(e) !in removed) merged.putIfAbsent(keyOf(e), e)
        val kept = merged.values.sortedByDescending { it.at }.take(MAX_PLAY_LOG_ENTRIES)

        // Terapkan ke lokal: buang yang dihapus di perangkat lain, tambah yang baru dari cloud.
        for (e in localByKey.values) {
            if (keyOf(e) in removed) when (val r = playLog.remove(e)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> Unit
            }
        }
        val toAdd = kept.filter { keyOf(it) !in localByKey }
        if (toAdd.isNotEmpty()) when (val r = playLog.recordAll(toAdd)) {
            is Outcome.Err -> return r
            is Outcome.Ok -> Unit
        }

        val removedOut = removed.sortedByDescending { atOf(it) }.take(MAX_REMOVED_MARKERS)
        val (text, uploaded) = encode(kept, removedOut)
        val nothingToStore = doc == null && uploaded.isEmpty() && removedOut.isEmpty()
        val hash = FirestoreAccountSyncApi.fnv(text)
        if (!nothingToStore && hash != cloudHash) {
            val fields = mapOf<String, Any>("json" to text, "hash" to hash, "count" to uploaded.size.toLong(), "v" to 1L)
            when (val r = docs.set(COL_META, DOC_ID, fields)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> Unit
            }
        }
        // Snapshot = persis yang barusan diunggah (bukan baca ulang lokal), sama seperti sync playlist.
        return writeSnapshot(uid, uploaded.mapTo(LinkedHashSet()) { keyOf(it) })
    }

    private class Cloud(
        val entries: List<PlayLogEntry>,
        val removed: List<String>,
    )

    private fun parse(text: String?): Cloud {
        if (text == null) return Cloud(emptyList(), emptyList())
        return runCatching {
            val o = Json.parseToJsonElement(text).jsonObject
            val tracks = o["tracks"]!!.jsonArray.map { trackFromJson(it.jsonObject) }
            val entries =
                o["plays"]!!.jsonArray.mapNotNull { p ->
                    val a = p.jsonArray
                    val track = tracks.getOrNull(a[1].jsonPrimitive.int) ?: return@mapNotNull null
                    PlayLogEntry(track = track, at = a[0].jsonPrimitive.long, fromNativeJournal = a[2].jsonPrimitive.int == 1)
                }
            val removed = (o["removed"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            Cloud(entries, removed)
        }.getOrElse { Cloud(emptyList(), emptyList()) }
    }

    private fun trackFromJson(t: JsonObject): Track =
        Track(
            id = TrackId(t["id"]!!.jsonPrimitive.content),
            title = t["ti"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            artistText = t["ar"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            album = t["al"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            durationSeconds = t["du"]?.jsonPrimitive?.intOrNull,
            coverUrl = t["cv"]?.jsonPrimitive?.contentOrNull,
            externalUrl = t["ex"]?.jsonPrimitive?.contentOrNull,
            isrc = t["is"]?.jsonPrimitive?.contentOrNull,
        )

    private fun trackToJson(t: Track): JsonObject =
        buildJsonObject {
            put("id", JsonPrimitive(t.id.value))
            put("ti", JsonPrimitive(t.title))
            put("ar", JsonPrimitive(t.artistText))
            put("al", JsonPrimitive(t.album))
            t.durationSeconds?.let { put("du", JsonPrimitive(it)) }
            t.coverUrl?.let { put("cv", JsonPrimitive(it)) }
            t.externalUrl?.let { put("ex", JsonPrimitive(it)) }
            t.isrc?.let { put("is", JsonPrimitive(it)) }
        }

    /** Dokumen Firestore maks. 1 MiB: bila kebesaran (judul non-Latin = banyak byte), entri terlama dibuang dari unggahan. */
    private fun encode(
        entries: List<PlayLogEntry>,
        removed: List<String>,
    ): Pair<String, List<PlayLogEntry>> {
        var use = entries
        while (true) {
            val text = build(use, removed)
            if (text.encodeToByteArray().size <= MAX_DOC_BYTES || use.size <= 50) return text to use
            use = use.take(use.size * 9 / 10)
        }
    }

    private fun build(
        use: List<PlayLogEntry>,
        removed: List<String>,
    ): String {
        val index = LinkedHashMap<String, Int>()
        val tracks = ArrayList<JsonObject>()
        val plays =
            buildJsonArray {
                for (e in use) {
                    val i =
                        index.getOrPut(e.track.id.value) {
                            tracks.add(trackToJson(e.track))
                            tracks.size - 1
                        }
                    add(
                        buildJsonArray {
                            add(JsonPrimitive(e.at))
                            add(JsonPrimitive(i))
                            add(JsonPrimitive(if (e.fromNativeJournal) 1 else 0))
                        },
                    )
                }
            }
        return buildJsonObject {
            put("v", JsonPrimitive(1))
            put("tracks", JsonArray(tracks))
            put("plays", plays)
            put("removed", JsonArray(removed.map { JsonPrimitive(it) }))
        }.toString()
    }

    private fun keyOf(e: PlayLogEntry): String = "${e.at}|${e.track.id.value}"

    private fun atOf(key: String): Long = key.substringBefore('|').toLongOrNull() ?: 0L

    private suspend fun readSnapshot(uid: String): Set<String>? =
        runCatching {
            val text = store.get(SNAPSHOT_PREFIX + uid) ?: return null
            Json.parseToJsonElement(text).jsonArray.mapTo(HashSet()) { it.jsonPrimitive.content }
        }.getOrNull()

    private suspend fun writeSnapshot(
        uid: String,
        keys: Set<String>,
    ): AppResult<Unit> = store.set(SNAPSHOT_PREFIX + uid, JsonArray(keys.map { JsonPrimitive(it) }).toString())

    private companion object {
        const val COL_META = FirestoreAccountSyncApi.COL_META
        const val DOC_ID = "playLog"
        const val SNAPSHOT_PREFIX = "mv:account-sync:playlog-snapshot:v1:"
        const val MAX_REMOVED_MARKERS = 2000
        const val MAX_DOC_BYTES = 900_000
    }
}
