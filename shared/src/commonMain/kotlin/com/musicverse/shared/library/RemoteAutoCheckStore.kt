package com.musicverse.shared.library

import com.musicverse.shared.data.storage.KeyValueStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

const val REMOTE_AUTO_CHECKED_KEY = "musicverse:remote-auto-checked:v1"

private const val MAX_REMEMBERED = 1000

/**
 * Ingatan PERMANEN playlist Spotify / YouTube Music yang sudah menjalani pemeriksaan "tambah otomatis saat dibuka"
 * (satu kali seumur hidup per playlist). Pemeriksaan ulang dilakukan manual lewat tombol di halaman playlist.
 * Kunci = `provider:idPlaylist`. Paling banyak [MAX_REMEMBERED] terbaru yang diingat.
 */
class RemoteAutoCheckStore(
    private val store: KeyValueStore,
) {
    private val lock = Mutex()

    /** True bila [id] BARU pertama kali ditandai (pemeriksaan boleh jalan); false bila sudah pernah. */
    suspend fun markIfNew(id: String): Boolean =
        lock.withLock {
            val seen = store.get(REMOTE_AUTO_CHECKED_KEY)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()
            if (id in seen) return@withLock false
            store.set(REMOTE_AUTO_CHECKED_KEY, (seen + id).takeLast(MAX_REMEMBERED).joinToString("\n"))
            true
        }
}
