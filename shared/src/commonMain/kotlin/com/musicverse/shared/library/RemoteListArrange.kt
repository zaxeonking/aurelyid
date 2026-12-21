package com.musicverse.shared.library

import com.musicverse.shared.sync.RemotePlaylistRef

/** Urutan daftar akun Spotify / YouTube Music di Pustaka remote. `Default` = urutan dari layanan. */
enum class RemoteSort { Default, Name, MostSongs }

/** Urutan berikutnya saat tombol Urutkan diketuk (berputar). */
fun RemoteSort.next(): RemoteSort =
    when (this) {
        RemoteSort.Default -> RemoteSort.Name
        RemoteSort.Name -> RemoteSort.MostSongs
        RemoteSort.MostSongs -> RemoteSort.Default
    }

/**
 * Saring + urutkan daftar remote di sisi klien (tanpa permintaan jaringan baru). [query] dicocokkan ke nama, abaikan
 * huruf besar/kecil dan spasi tepi. `MostSongs`: jumlah lagu menurun, yang jumlahnya belum diketahui (null) di akhir;
 * seri mengikuti urutan asli (pengurutan stabil), jadi daftar tidak berkedip.
 */
fun arrangeRemoteRefs(
    refs: List<RemotePlaylistRef>,
    query: String,
    sort: RemoteSort,
    nameOrder: Comparator<String>,
): List<RemotePlaylistRef> {
    val q = query.trim().lowercase()
    val shown = if (q.isEmpty()) refs else refs.filter { it.name.lowercase().contains(q) }
    return when (sort) {
        RemoteSort.Default -> shown
        RemoteSort.Name -> shown.sortedWith { a, b -> nameOrder.compare(a.name, b.name) }
        RemoteSort.MostSongs -> shown.sortedByDescending { it.trackCount ?: -1 }
    }
}
