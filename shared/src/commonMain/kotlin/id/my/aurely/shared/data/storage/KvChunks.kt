package id.my.aurely.shared.data.storage

import id.my.aurely.shared.db.KvQueries

// Satu baris di atas ~2 MB tidak bisa dibaca SQLite Android (CursorWindow), jadi nilai besar dipecah.
private const val CHUNK_CHARS = 250_000
private const val MARK = "\u0001chunks:"
internal const val PART_PREFIX = "\u0001part:"

internal fun KvQueries.readValue(key: String): String? {
    val head = selectValue(key).executeAsOneOrNull() ?: return null
    if (!head.startsWith(MARK)) return head
    val count = head.removePrefix(MARK).toIntOrNull() ?: return head
    val out = StringBuilder()
    for (i in 0 until count) out.append(selectValue("$PART_PREFIX$key:$i").executeAsOneOrNull() ?: return null)
    return out.toString()
}

/** Panggil di dalam transaksi. */
internal fun KvQueries.writeValue(
    key: String,
    value: String,
) {
    removeValue(key)
    if (value.length <= CHUNK_CHARS) {
        upsert(key, value)
        return
    }
    var from = 0
    var count = 0
    while (from < value.length) {
        var to = minOf(from + CHUNK_CHARS, value.length)
        if (to < value.length && value[to - 1].isHighSurrogate()) to--
        upsert("$PART_PREFIX$key:$count", value.substring(from, to))
        from = to
        count++
    }
    upsert(key, "$MARK$count")
}

internal fun KvQueries.removeValue(key: String) {
    val count = selectValue(key).executeAsOneOrNull()?.takeIf { it.startsWith(MARK) }?.removePrefix(MARK)?.toIntOrNull() ?: 0
    for (i in 0 until count) deleteKey("$PART_PREFIX$key:$i")
    deleteKey(key)
}
