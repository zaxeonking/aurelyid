package id.my.aurely.shared.account.sync

import id.my.aurely.shared.core.result.AppResult
import id.my.aurely.shared.core.result.Outcome

/**
 * Field teks yang tidak muat di satu dokumen Firestore (1 MiB) dipecah ke dokumen `id~field~n`.
 * Dokumen induk menyimpan potongan pertama dan jumlahnya di `field__n`.
 */
class ChunkedSyncDocStore(
    private val inner: SyncDocStore,
) : SyncDocStore {
    override suspend fun list(collection: String): AppResult<Map<String, Map<String, Any>>> {
        val all =
            when (val r = inner.list(collection)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value
            }
        return Outcome.Ok(all.filterKeys { PART !in it }.mapValues { (id, doc) -> join(id, doc) { all[it] } })
    }

    override suspend fun get(
        collection: String,
        id: String,
    ): AppResult<Map<String, Any>?> {
        val doc =
            when (val r = inner.get(collection, id)) {
                is Outcome.Err -> return r
                is Outcome.Ok -> r.value ?: return Outcome.Ok(null)
            }
        val parts = HashMap<String, Map<String, Any>>()
        for (key in BIG_FIELDS) {
            val n = (doc["$key$COUNT"] as? Long) ?: 1L
            for (i in 1 until n.toInt()) {
                val partId = "$id$PART$key$PART$i"
                when (val r = inner.get(collection, partId)) {
                    is Outcome.Err -> return r
                    is Outcome.Ok -> r.value?.let { parts[partId] = it }
                }
            }
        }
        return Outcome.Ok(join(id, doc) { parts[it] })
    }

    override suspend fun set(
        collection: String,
        id: String,
        fields: Map<String, Any>,
    ): AppResult<Unit> {
        val main = LinkedHashMap(fields)
        for (key in BIG_FIELDS) {
            val text = fields[key] as? String ?: continue
            val chunks = chunk(text)
            // Potongan ditulis dulu; induk terakhir.
            for (i in 1 until chunks.size) {
                when (val r = inner.set(collection, "$id$PART$key$PART$i", mapOf<String, Any>(key to chunks[i]))) {
                    is Outcome.Err -> return r
                    is Outcome.Ok -> Unit
                }
            }
            main[key] = chunks[0]
            main["$key$COUNT"] = chunks.size.toLong()
        }
        return inner.set(collection, id, main)
    }

    private fun join(
        id: String,
        doc: Map<String, Any>,
        part: (String) -> Map<String, Any>?,
    ): Map<String, Any> {
        val out = LinkedHashMap(doc)
        for (key in BIG_FIELDS) {
            val n = (doc["$key$COUNT"] as? Long) ?: continue
            if (n <= 1L) continue
            val rest = (1 until n.toInt()).map { part("$id$PART$key$PART$it")?.get(key) as? String }
            // Ada potongan hilang: anggap tidak terbaca daripada memakai teks terpotong.
            if (rest.any { it == null }) out.remove(key) else out[key] = (doc[key] as? String).orEmpty() + rest.joinToString("")
        }
        return out
    }

    private fun chunk(text: String): List<String> {
        val out = ArrayList<String>()
        var from = 0
        while (text.length - from > CHUNK_CHARS) {
            var to = from + CHUNK_CHARS
            if (text[to - 1].isHighSurrogate()) to--
            out += text.substring(from, to)
            from = to
        }
        out += text.substring(from)
        return out
    }

    private companion object {
        val BIG_FIELDS = listOf("json", "tracksJson")
        const val PART = "~"
        const val COUNT = "__n"

        /** Maksimal 3 byte UTF-8 per char, jadi tetap di bawah 1 MiB. */
        const val CHUNK_CHARS = 300_000
    }
}
