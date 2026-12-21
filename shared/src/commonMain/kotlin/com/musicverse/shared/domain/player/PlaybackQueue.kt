package com.musicverse.shared.domain.player

import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.TrackId

/**
 * Aturan antrean murni (`playerQueue.ts`, `05` §7.4). Tidak ada state, waktu, atau acak di sini: urutan acak
 * dibuat pemanggil (lihat [ShuffleStrategy]).
 */

/**
 * Pembuat urutan acak: permutasi `0 until queue.size` yang MEMULAI dari [startIndex] (aturan `05` §7.4).
 * Menerima [queue] (bukan hanya ukuran) supaya acak cerdas bisa memakai artis/lagu (Fase 15).
 */
fun interface ShuffleStrategy {
    fun order(
        queue: List<Track>,
        startIndex: Int,
    ): List<Int>
}

/** Acak biasa: [startIndex] pertama, sisanya diacak oleh [random]. */
class PlainShuffle(
    private val random: kotlin.random.Random = kotlin.random.Random.Default,
) : ShuffleStrategy {
    override fun order(
        queue: List<Track>,
        startIndex: Int,
    ): List<Int> {
        val size = queue.size
        if (size <= 0) return emptyList()
        val rest = (0 until size).filter { it != startIndex }.shuffled(random)
        return if (startIndex in 0 until size) listOf(startIndex) + rest else rest
    }
}

/** Indeks lagu berikutnya mengikuti [order] bila bisa dipakai; null di ujung (tidak berputar) `05` §7.4. */
fun nextIndex(
    size: Int,
    current: Int?,
    order: List<Int>?,
): Int? {
    if (!isValidIndex(size, current) || current == null) return null
    if (isOrderUsable(order, size, current) && order != null) {
        return order.getOrNull(order.indexOf(current) + 1)?.takeIf { isValidIndex(size, it) }
    }
    return (current + 1).takeIf { it < size }
}

/** Indeks lagu sebelumnya, aturan sama dengan [nextIndex]. */
fun previousIndex(
    size: Int,
    current: Int?,
    order: List<Int>?,
): Int? {
    if (!isValidIndex(size, current) || current == null) return null
    if (isOrderUsable(order, size, current) && order != null) {
        return order.getOrNull(order.indexOf(current) - 1)?.takeIf { isValidIndex(size, it) }
    }
    return (current - 1).takeIf { it >= 0 }
}

/** Antrean + posisi aktif + urutan acak sebagai satu kesatuan yang diedit bersama (`05` §7.4). */
data class QueueSnapshot(
    val queue: List<Track>,
    val index: Int?,
    val shuffleOrder: List<Int>?,
)

/** Hasil penyuntingan antrean. */
data class QueueEdit(
    val queue: List<Track>,
    val index: Int?,
    val shuffleOrder: List<Int>?,
    val result: QueueAddResult? = null,
)

/**
 * Data lama bisa memberi lagu berbeda id yang sama (`0-track`), sehingga dikira "sedang diputar"/duplikat dan ditolak
 * masuk antrean. Id umum seperti itu diberi pembeda dari judul+artis, kecuali lagu yang sama memang sudah di antrean.
 */
private fun withUniqueId(
    track: Track,
    queue: List<Track>,
): Track {
    if (!track.id.value.endsWith("-track")) return track
    if (queue.any { it.id == track.id && it.title == track.title && it.artistText == track.artistText }) return track
    val hash = "${track.title}|${track.artistText}".hashCode().toUInt().toString(16)
    return track.copy(id = TrackId("${track.id.value}-$hash"))
}

/** Letak penyisipan "Berikutnya": tepat setelah lagu aktif, atau di akhir. */
enum class QueuePosition { Next, End }

/**
 * Menyusun ulang antrean sesuai [QueueSnapshot.shuffleOrder] (bila bisa dipakai) supaya urutan tampil = urutan
 * array; urutan acak lalu menjadi `0..n-1` (urutan yang diatur pengguna dihormati, `05` §7.4).
 */
internal fun materialize(s: QueueSnapshot): QueueSnapshot {
    val order = s.shuffleOrder
    val idx = s.index
    if (order == null || !isOrderUsable(order, s.queue.size, idx) || idx == null) return s
    val q = order.map { s.queue[it] }
    return QueueSnapshot(q, order.indexOf(idx), List(q.size) { it })
}

/**
 * `addToQueue`: semua lagu boleh ditambahkan, tanpa penolakan (lagu aktif, lagu yang sudah antre, dari playlist, maupun
 * campuran musik dan podcast). Lagu yang sudah ada disisipkan lagi sebagai entri terpisah (D15-1).
 *
 * - antrean kosong: [QueueAddResult.Started] (antrean = lagu ini; pemanggil memutarnya);
 * - selain itu: [QueueAddResult.Added], tepat setelah lagu aktif (`Next`) atau di akhir (`End`).
 */
fun addToQueue(
    snapshot: QueueSnapshot,
    incoming: Track,
    position: QueuePosition,
    @Suppress("UNUSED_PARAMETER") fromSearch: Boolean,
): QueueEdit {
    val track = withUniqueId(incoming, snapshot.queue)
    if (snapshot.queue.isEmpty() || !isValidIndex(snapshot.queue.size, snapshot.index)) {
        return QueueEdit(listOf(track), 0, null, QueueAddResult.Started)
    }

    val m = materialize(snapshot)
    val cur = m.index!!
    val q = m.queue.toMutableList()
    q.add(if (position == QueuePosition.Next) cur + 1 else q.size, track)
    return QueueEdit(q, cur, m.shuffleOrder?.let { List(q.size) { i -> i } }, QueueAddResult.Added)
}

/** Memindah satu lagu di daftar "Berikutnya" (indeks relatif ke daftar itu). Di luar rentang = null (diabaikan). */
fun moveUpcoming(
    snapshot: QueueSnapshot,
    from: Int,
    to: Int,
): QueueEdit? {
    if (!isValidIndex(snapshot.queue.size, snapshot.index)) return null
    val m = materialize(snapshot)
    val cur = m.index!!
    val upcoming = m.queue.size - cur - 1
    if (from !in 0 until upcoming || to !in 0 until upcoming) return null
    if (from == to) return QueueEdit(snapshot.queue, snapshot.index, snapshot.shuffleOrder)
    val q = m.queue.toMutableList()
    q.add(cur + 1 + to, q.removeAt(cur + 1 + from))
    return QueueEdit(q, cur, m.shuffleOrder?.let { List(q.size) { i -> i } })
}

/** Menghapus satu lagu dari "Berikutnya". Lagu aktif tidak bisa dihapus; di luar rentang = null. */
fun removeUpcoming(
    snapshot: QueueSnapshot,
    at: Int,
): QueueEdit? {
    if (!isValidIndex(snapshot.queue.size, snapshot.index)) return null
    val m = materialize(snapshot)
    val cur = m.index!!
    val upcoming = m.queue.size - cur - 1
    if (at !in 0 until upcoming) return null
    val q = m.queue.toMutableList()
    q.removeAt(cur + 1 + at)
    return QueueEdit(q, cur, m.shuffleOrder?.let { List(q.size) { i -> i } })
}
