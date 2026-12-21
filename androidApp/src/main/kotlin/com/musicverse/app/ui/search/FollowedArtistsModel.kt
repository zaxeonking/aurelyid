package com.musicverse.app.ui.search

import com.musicverse.shared.core.coroutines.launchGuarded
import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.search.FollowedArtist
import com.musicverse.shared.search.FollowMerge
import com.musicverse.shared.search.FollowSeenStore
import com.musicverse.shared.search.FollowedArtistStore
import com.musicverse.shared.search.mergeRemoteFollows
import com.musicverse.shared.search.toggleFollow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Daftar artis yang diikuti untuk UI: satu per proses (dibuat malas di `MusicVerseApp`, jalan di scope aplikasi
 * pada thread utama). [list] terbaru di depan. Ketukan Ikuti menunggu pemuatan awal selesai supaya tidak menimpa
 * data tersimpan dengan daftar kosong; penulisan ke `kv` berurutan dan selalu menulis keadaan terbaru.
 */
class FollowedArtistsModel(
    private val scope: CoroutineScope,
    private val store: FollowedArtistStore,
    private val seenStore: FollowSeenStore,
    private val clock: Clock,
    private val logger: Logger,
    private val onChanged: () -> Unit = {},
) {
    private val mutable = MutableStateFlow<List<FollowedArtist>>(emptyList())
    val list: StateFlow<List<FollowedArtist>> = mutable.asStateFlow()

    private val ready = CompletableDeferred<Unit>()
    private val writeLock = Mutex()
    private var started = false

    /** Menunggu pemuatan awal selesai (daftar [list] sudah berisi data tersimpan); dipakai sebelum menyamakan langganan push. */
    suspend fun awaitLoaded() {
        start()
        ready.await()
    }

    /** Muat daftar tersimpan sekali per proses. */
    fun start() {
        if (started) return
        started = true
        scope.launchGuarded(logger) {
            try {
                mutable.value = store.read()
            } finally {
                ready.complete(Unit)
            }
        }
    }

    /**
     * Muat ulang dari penyimpanan (mis. sesudah Pulihkan cadangan, yang menggabung langsung ke `kv`): tanpa ini daftar di
     * memori yang lama akan menimpa hasil pemulihan pada ketukan Ikuti berikutnya.
     */
    fun reload() {
        scope.launchGuarded(logger) {
            ready.await()
            writeLock.withLock { mutable.value = store.read() }
        }
    }

    /**
     * Gabungkan artis yang diikuti di akun Spotify/YouTube Music ([com.musicverse.shared.search.mergeRemoteFollows]):
     * hanya menambah, tidak dobel dengan yang sudah diikuti (id atau nama sama), dan tidak menghidupkan lagi artis yang
     * pernah diimpor lalu dibuang. Mengembalikan hasilnya; dipanggil dari thread utama.
     */
    suspend fun mergeRemote(remote: List<Artist>): FollowMerge {
        start()
        ready.await()
        return writeLock.withLock {
            val current = store.read() // baca ulang: cadangan/pemulihan bisa mengubah kv di luar model
            val result = mergeRemoteFollows(current, remote, seenStore.read(), clock.nowMs())
            store.write(result.list)
            seenStore.write(result.seen)
            mutable.value = result.list
            onChanged()
            result
        }
    }

    /**
     * Ikuti/berhenti ikuti [artist]. [onResult] dipanggil (thread utama) dengan `true` bila kini diikuti; dipakai
     * UI untuk pesan singkat.
     */
    fun toggle(
        artist: Artist,
        onResult: (following: Boolean) -> Unit = {},
    ) {
        start()
        scope.launchGuarded(logger) {
            ready.await()
            val result = toggleFollow(mutable.value, artist, clock.nowMs())
            mutable.value = result.list
            onResult(result.following)
            writeLock.withLock { store.write(mutable.value) }
            onChanged()
        }
    }
}
