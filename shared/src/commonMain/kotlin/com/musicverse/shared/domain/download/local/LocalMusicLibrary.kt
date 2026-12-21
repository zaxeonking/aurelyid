package com.musicverse.shared.domain.download.local

import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.mapper.mapLocalAudio
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.download.LocalMediaState
import com.musicverse.shared.domain.download.LocalScanStatus
import com.musicverse.shared.domain.download.LocalTrack
import com.musicverse.shared.domain.download.sortLocalTracks
import com.musicverse.shared.domain.track.isValidLocalId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * Penanda dialog izin audio pernah ditampilkan otomatis (legacy `musicverse:localAudioAsked`; kunci baru, bukan
 * impor).
 */
const val LOCAL_AUDIO_ASKED_KEY: String = "mv2:local-audio-asked:v1"

private const val COVER_PARALLEL = 3
private const val COVER_CACHE_MAX = 600

/**
 * Folder "Lokal" di tab Unduhan (`native/localMusic.ts`): daftar audio perangkat di luar unduhan MusicVerse, hidup di
 * memori, dipindai ulang saat Unduhan dibuka / app kembali aktif. Hanya dibaca.
 *
 * Aturan yang dipertahankan: panggilan [refresh] yang bersamaan memakai satu pemindaian; izin diminta hanya bila
 * `ask`; tanpa izin = `Denied` + daftar kosong; `Scanning` mempertahankan daftar lama; galat sesaat = `Error`
 * dengan daftar lama tetap; urutan = judul, artis, `addedAt` ([textOrder] disuntikkan, lihat `sortLocalTracks`);
 * sampul dibatasi 3 sekaligus dan di-cache 600 (hasil "tanpa sampul" juga di-cache, galat sesaat tidak).
 *
 * [scope] memiliki pemindaian: pembatalan pemanggil [refresh] tidak membatalkannya.
 */
class LocalMusicLibrary(
    private val permission: LocalAudioPermission,
    private val source: LocalAudioSource,
    private val store: KeyValueStore,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val textOrder: Comparator<String>,
) {
    private val mutableState = MutableStateFlow(LocalMediaState.Initial)
    val state: StateFlow<LocalMediaState> get() = mutableState

    private val inflightLock = Mutex()
    private var inflight: Deferred<Unit>? = null

    private val coverLock = Mutex()
    private val covers = LinkedHashMap<String, String?>()
    private val coverSlots = Semaphore(COVER_PARALLEL)

    /**
     * Memeriksa izin lalu memindai. [ask] = boleh menampilkan dialog izin. Panggilan bersamaan berbagi satu
     * pemindaian.
     */
    suspend fun refresh(ask: Boolean = false) {
        val job =
            inflightLock.withLock {
                inflight ?: scope
                    .async(start = CoroutineStart.LAZY) {
                        try {
                            scanOnce(ask)
                        } finally {
                            inflightLock.withLock { inflight = null }
                        }
                    }.also { inflight = it }
            }
        job.await()
    }

    /**
     * Dipanggil saat halaman Unduhan dibuka: memindai dan meminta izin otomatis SEKALI (pertama kali), selanjutnya
     * hanya lewat tombol ([refresh] dengan `ask = true`).
     */
    suspend fun onScreenOpened() = refresh(ask = !askedBefore())

    /** Dipanggil saat app kembali aktif: pindai ulang kecuali baru dipindai kurang dari [LOCAL_RESCAN_MIN_GAP_MS]. */
    suspend fun onAppResumed() {
        if (clock.nowMs() - mutableState.value.scannedAt < LOCAL_RESCAN_MIN_GAP_MS) return
        refresh(ask = false)
    }

    /**
     * Lagu lokal dengan id [id] (`resolveLocalPlayback`): dari daftar; bila belum ada (mis. sesi lama dipulihkan
     * sebelum
     * Unduhan pernah dibuka) pindai dulu lalu cek lagi. Null = berkasnya sudah tidak ada atau izin dicabut.
     */
    suspend fun findTrack(id: String): LocalTrack? {
        mutableState.value.tracks
            .firstOrNull { it.id == id }
            ?.let { return it }
        refresh()
        return mutableState.value.tracks.firstOrNull { it.id == id }
    }

    /** Lokasi sampul lagu lokal, atau null bila tak punya sampul / id tak valid / gangguan sesaat (`localCoverSrc`). */
    suspend fun coverOf(id: String): String? {
        if (!isValidLocalId(id)) return null
        coverLock.withLock { if (covers.containsKey(id)) return covers[id] }
        return when (val result = coverSlots.withPermit { source.cover(id) }) {
            is Outcome.Err -> null
            is Outcome.Ok -> {
                coverLock.withLock {
                    if (!covers.containsKey(id) && covers.size >= COVER_CACHE_MAX) covers.remove(covers.keys.first())
                    covers[id] = result.value
                }
                result.value
            }
        }
    }

    private suspend fun askedBefore(): Boolean = store.get(LOCAL_AUDIO_ASKED_KEY) != null

    private fun setStatus(
        status: LocalScanStatus,
        clearTracks: Boolean,
    ) {
        mutableState.update { it.copy(status = status, tracks = if (clearTracks) emptyList() else it.tracks) }
    }

    private suspend fun scanOnce(ask: Boolean) {
        try {
            var granted = permission.isGranted()
            if (!granted && ask) {
                store.set(LOCAL_AUDIO_ASKED_KEY, "1") // usaha terbaik, seperti legacy
                granted = permission.request()
            }
            if (!granted) {
                setStatus(LocalScanStatus.Denied, clearTracks = true)
                return
            }
            setStatus(LocalScanStatus.Scanning, clearTracks = false)
            when (val result = source.scan()) {
                is Outcome.Ok -> {
                    val sorted = sortLocalTracks(mapLocalAudio(result.value), textOrder)
                    mutableState.value = LocalMediaState(LocalScanStatus.Ready, sorted, clock.nowMs())
                }
                is Outcome.Err ->
                    when (result.error) {
                        LocalScanError.Permission -> setStatus(LocalScanStatus.Denied, clearTracks = true)
                        LocalScanError.Unsupported -> setStatus(LocalScanStatus.Unsupported, clearTracks = true)
                        LocalScanError.Failed -> setStatus(LocalScanStatus.Error, clearTracks = false)
                    }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Kegagalan tak terduga di adaptor: tampil sebagai Error, daftar lama tetap (catch legacy).
            setStatus(LocalScanStatus.Error, clearTracks = false)
        }
    }
}
