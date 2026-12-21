package com.musicverse.shared.domain.lyrics

import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.network.NetworkStatus
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.lyrics.embedded.EmbeddedLyricsSource
import com.musicverse.shared.domain.lyrics.embedded.NoEmbeddedLyrics
import com.musicverse.shared.domain.lyrics.embedded.embeddedLyricsResult
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.domain.track.isLocalTrackUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.floor

/** Lirik yang sudah dicari (termasuk "tidak ditemukan") dipakai ulang selama sesi, sebanyak ini (`CACHE_LIMIT`). */
const val SESSION_LYRICS_CACHE_LIMIT = 40

/** Keadaan lirik untuk UI (`LyricsState`). [Error.offline] true = pesan "sedang offline" (bukan galat sumber). */
sealed interface LyricsState {
    data object Idle : LyricsState

    data object Loading : LyricsState

    data class Ready(
        val result: LyricsResult,
    ) : LyricsState

    data class Error(
        val error: MvError,
        val offline: Boolean,
    ) : LyricsState
}

/**
 * Lirik tersimpan untuk lagu unduhan (`native/offlineLyrics.ts`). Implementasi = Fase 16/18 (butuh indeks unduhan dan
 * berkas); [save] tidak melakukan apa pun untuk lagu yang belum diunduh. Tidak boleh melempar kecuali pembatalan.
 */
interface OfflineLyricsStore {
    suspend fun read(track: Track): LyricsResult?

    suspend fun save(
        track: Track,
        result: LyricsResult,
    )
}

/** Tanpa lirik offline (bawaan sampai Fase 16/18). */
object NoOfflineLyrics : OfflineLyricsStore {
    override suspend fun read(track: Track): LyricsResult? = null

    override suspend fun save(
        track: Track,
        result: LyricsResult,
    ) = Unit
}

/**
 * Pemuat lirik untuk UI (`hooks/useLyrics.ts`): urutan sumber = cache sesi, lirik offline lagu unduhan (kecuali sumber
 * baru diganti), cache persisten, lalu pencarian ([LyricsFetcher]). Hasil pencarian disimpan ke cache sesi, persisten,
 * dan offline; "tidak ditemukan" hanya masuk cache sesi. Kunci cache memuat pilihan sumber per lagu, jadi lirik dari
 * sumber berbeda tidak saling menimpa. `fetchLyrics` yang gagal tidak menyimpan apa pun.
 *
 * Lagu LOKAL (`local:<id>`) membaca lirik dari tag berkasnya dulu ([embedded]): tersedia offline dan paling tepat untuk
 * berkas itu. Dilewati bila pengguna memilih sumber untuk lagu itu (pin), dan hasilnya tidak masuk cache persisten atau
 * berkas offline supaya tag yang diedit pengguna langsung terbaca.
 *
 * Beda disengaja dari legacy: (D17-21) pembatalan = `Flow` dibatalkan (`flatMapLatest`), bukan `AbortController`;
 * penyimpanan setelah hasil tampil dijalankan `NonCancellable` agar tidak terputus di tengah saat lagu diganti.
 */
class LyricsLoader(
    private val fetcher: LyricsFetcher,
    private val settings: LyricSettings,
    private val network: NetworkStatus,
    private val clock: Clock,
    private val persisted: LyricsCacheStore = NoLyricsCache,
    private val offline: OfflineLyricsStore = NoOfflineLyrics,
    /** Indeks pencarian lirik (fitur baru); bawaan mati. Dicatat tiap hasil lirik yang tampil/diprefetch. */
    private val index: LyricIndexSink = NoLyricIndex,
    /** Pembaca tag berkas lagu lokal; bawaan mati. */
    private val embedded: EmbeddedLyricsSource = NoEmbeddedLyrics,
) {
    /** Lirik tag berkas untuk lagu lokal tanpa pin sumber; `null` = tak ada, lanjut ke sumber lain. */
    private suspend fun embeddedFor(track: Track): LyricsResult? {
        if (!isLocalTrackUrl(track.externalUrl)) return null
        if (settings.sourcePin(track) != null) return null
        val raw =
            try {
                embedded.read(track)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                null
            } ?: return null
        return embeddedLyricsResult(raw)
    }

    private suspend fun indexIt(
        track: Track,
        result: LyricsResult,
    ) {
        try {
            index.record(track, result, clock.nowMs())
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
        }
    }

    private val lock = Mutex()
    private val session = LinkedHashMap<String, LyricsResult>()
    private val prefetching = HashSet<String>()
    private val bypassStored = HashSet<String>()

    /** `cacheKey`: judul, artis, album, durasi (dibulatkan) dan sumber pilihan, huruf kecil. */
    suspend fun cacheKey(track: Track): String {
        val pin = settings.sourcePin(track)
        val duration = floor((track.durationSeconds ?: 0).toDouble() + 0.5).toLong()
        val source = pin?.let { "|src:${it.id}" } ?: ""
        return "${track.title}|${track.artistText}|${track.album}|$duration$source".lowercase()
    }

    private suspend fun remember(
        key: String,
        result: LyricsResult,
    ) = lock.withLock {
        if (session.size >= SESSION_LYRICS_CACHE_LIMIT) session.remove(session.keys.first())
        session[key] = result
    }

    /** Mengosongkan cache sesi (preferensi provider berubah: hasil lama, mis. tanpa kata, tidak boleh dipakai lagi). */
    suspend fun clearSession() = lock.withLock { session.clear() }

    /** Dipanggil menu Sumber lirik sebelum ganti sumber: salinan offline dilewati SEKALI supaya diganti yang baru. */
    suspend fun markSourceChange(track: Track) {
        val key = lyricPinKey(track.title, track.artistText)
        lock.withLock { bypassStored.add(key) }
    }

    /** Dijalankan selama aplikasi hidup: setiap preferensi provider disimpan, cache sesi dikosongkan. */
    suspend fun watchSettings() {
        settings.changes.filter { it == LyricSettingsChange.Prefs }.collect { clearSession() }
    }

    /**
     * Keadaan lirik [track]. `Idle` bila [track] kosong atau [enabled] false. Mengganti pilihan sumber lagu ini mencari
     * ulang; [retry] mencari ulang setelah galat. Mengganti lagu = kumpulkan flow baru (yang lama dibatalkan).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun state(
        track: Track?,
        enabled: Boolean = true,
        retry: Flow<Unit> = emptyFlow(),
    ): Flow<LyricsState> {
        if (track == null || !enabled) return flowOf(LyricsState.Idle)
        val keyChanges =
            settings.changes
                .filter { it == LyricSettingsChange.Pins }
                .map { cacheKey(track) }
                .onStart { emit(cacheKey(track)) }
                .distinctUntilChanged()
                .map { }
        return merge(keyChanges, retry).flatMapLatest { load(track) }
    }

    private fun load(track: Track): Flow<LyricsState> =
        flow {
            val key = cacheKey(track)
            lock.withLock { session[key] }?.let {
                emit(LyricsState.Ready(it))
                return@flow
            }
            emit(LyricsState.Loading)
            embeddedFor(track)?.let { fromFile ->
                remember(key, fromFile)
                emit(LyricsState.Ready(fromFile))
                indexIt(track, fromFile)
                return@flow
            }
            val skipStored = lock.withLock { bypassStored.remove(lyricPinKey(track.title, track.artistText)) }
            val stored = if (skipStored) null else offline.read(track)
            if (stored != null) {
                remember(key, stored)
                emit(LyricsState.Ready(stored))
                indexIt(track, stored)
                return@flow
            }
            val signature = settings.providerPrefs().signature()
            val cached = persisted.read(key, signature, clock.nowMs())
            if (cached != null) {
                remember(key, cached)
                emit(LyricsState.Ready(cached))
                indexIt(track, cached)
                return@flow
            }
            when (val fetched = fetcher.fetchLyrics(track)) {
                is Outcome.Ok -> {
                    remember(key, fetched.value)
                    emit(LyricsState.Ready(fetched.value))
                    withContext(NonCancellable) {
                        store(track, key, signature, fetched.value, saveOffline = true)
                        indexIt(track, fetched.value)
                    }
                }
                is Outcome.Err -> emit(LyricsState.Error(fetched.error, offline = !network.isOnline()))
            }
        }

    private suspend fun store(
        track: Track,
        key: String,
        signature: String,
        result: LyricsResult,
        saveOffline: Boolean,
        savePersisted: Boolean = true,
    ) {
        if (savePersisted) persisted.save(key, signature, result, clock.nowMs())
        if (saveOffline) offline.save(track, result)
    }

    /**
     * `prefetchLyrics`: cari lirik lebih awal (lagu yang baru diputar dan berikutnya) tanpa menunggu panel dibuka.
     * Hasil masuk cache yang sama dengan [state]. Gagal = diam-diam (UI akan mencoba lagi dan menampilkan galat).
     */
    suspend fun prefetch(track: Track) {
        val key = cacheKey(track)
        val start =
            lock.withLock {
                if (key in session || key in prefetching) false else prefetching.add(key)
            }
        if (!start) return
        try {
            embeddedFor(track)?.let { fromFile ->
                remember(key, fromFile)
                indexIt(track, fromFile)
                return
            }
            val signature = settings.providerPrefs().signature()
            val stored = offline.read(track)
            val cached = if (stored == null) persisted.read(key, signature, clock.nowMs()) else null
            val result = stored ?: cached ?: (fetcher.fetchLyrics(track) as? Outcome.Ok)?.value ?: return
            remember(key, result)
            val fromNetwork = stored == null && cached == null
            store(track, key, signature, result, saveOffline = stored == null, savePersisted = fromNetwork)
            indexIt(track, result)
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
        } finally {
            lock.withLock { prefetching.remove(key) }
        }
    }
}
