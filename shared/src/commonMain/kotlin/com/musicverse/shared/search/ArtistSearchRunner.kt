package com.musicverse.shared.search

import com.musicverse.shared.core.coroutines.launchGuarded
import com.musicverse.shared.core.error.MvError
import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.result.AppResult
import com.musicverse.shared.core.result.Outcome
import com.musicverse.shared.core.result.getOrNull
import com.musicverse.shared.core.text.normalizeSearchText
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.data.remote.ArtistSongsApi
import com.musicverse.shared.data.remote.DeezerApi
import com.musicverse.shared.data.storage.KeyValueStore
import com.musicverse.shared.domain.catalog.Album
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.track.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/** Permintaan jaringan pencarian artis (legacy `artistApi.ts`). Antarmuka kecil supaya pelari bisa dites tanpa jaringan. */
interface ArtistSearchSource {
    suspend fun searchArtists(query: String): AppResult<List<Artist>>

    suspend fun artistSongs(artist: Artist): AppResult<List<Track>>

    suspend fun artistAlbums(artistId: String): AppResult<List<Album>>

    suspend fun albumSongs(
        album: Album,
        artistName: String,
    ): AppResult<List<Track>>
}

class DeezerArtistSearchSource(
    private val deezer: DeezerApi,
    private val songs: ArtistSongsApi,
) : ArtistSearchSource {
    override suspend fun searchArtists(query: String) = deezer.searchArtists(query)

    override suspend fun artistSongs(artist: Artist) = songs.artistSongs(artist)

    override suspend fun artistAlbums(artistId: String) = deezer.artistAlbums(artistId)

    override suspend fun albumSongs(
        album: Album,
        artistName: String,
    ) = deezer.albumTracks(album, artistName)
}

/** Cache memori berumur (legacy `cacheGet`/`cachePut`): 30 menit, maks. 30 entri, yang paling lama dibuang. */
internal class TtlCache<T>(
    private val clock: Clock,
    private val ttlMs: Long = 30 * 60_000L,
    private val max: Int = 30,
) {
    private class Entry<T>(
        val at: Long,
        val value: T,
    )

    private val map = LinkedHashMap<String, Entry<T>>()

    fun get(key: String): T? {
        val hit = map[key] ?: return null
        if (clock.nowMs() - hit.at > ttlMs) {
            map.remove(key)
            return null
        }
        return hit.value
    }

    fun put(
        key: String,
        value: T,
    ) {
        map.remove(key)
        map[key] = Entry(clock.nowMs(), value)
        while (map.size > max) map.remove(map.keys.first())
    }
}

/** Kunci legacy `mv:artistRecent:v1`: bentuk `[{id,name,picture,fans}]`, maks. 8. */
const val ARTIST_RECENT_KEY = "mv:artistRecent:v1"

class ArtistRecentStore(
    private val store: KeyValueStore,
) {
    suspend fun read(): List<Artist> = parse(store.get(ARTIST_RECENT_KEY))

    suspend fun write(list: List<Artist>) {
        val json =
            buildJsonArray {
                list.forEach { a ->
                    add(
                        buildJsonObject {
                            put("id", a.id)
                            put("name", a.name)
                            put("picture", a.pictureUrl ?: "")
                            put("fans", a.fans)
                        },
                    )
                }
            }
        store.set(ARTIST_RECENT_KEY, json.toString())
    }

    companion object {
        /** Bukan array = kosong; elemen tanpa `id`/`name` teks dilewati; `picture` bukan teks = kosong; `fans` bukan angka = 0. */
        fun parse(raw: String?): List<Artist> {
            if (raw == null) return emptyList()
            val array =
                try {
                    Json.parseToJsonElement(raw) as? JsonArray
                } catch (_: Exception) {
                    null
                } ?: return emptyList()
            val out = ArrayList<Artist>()
            for (item in array) {
                val o = item as? JsonObject ?: continue
                val id = (o["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                val name = (o["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                val picture = (o["picture"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.ifEmpty { null }
                val fans = (o["fans"] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.toLong() ?: 0L
                out += Artist(id, name, picture, fans)
                if (out.size >= MAX_RECENT_ARTISTS) break
            }
            return out
        }
    }
}

/**
 * Pelari pencarian artis (legacy `artistSearchStore`). Aturan status = [reduceArtistSearch]; kelas ini menjalankan
 * permintaan, cache, dan penyimpanan riwayat. Pembatalan (`AbortController`) = `Job.cancel` + penghitung generasi per
 * jenis permintaan, jadi hasil terlambat tidak pernah menimpa. Panggil dari satu thread (UI).
 */
class ArtistSearchRunner(
    private val scope: CoroutineScope,
    private val source: ArtistSearchSource,
    private val recentStore: ArtistRecentStore,
    clock: Clock,
    private val logger: Logger,
) {
    private val mutable = MutableStateFlow(ArtistSearchState())
    val state: StateFlow<ArtistSearchState> = mutable.asStateFlow()

    private val searchCache = TtlCache<List<Artist>>(clock)
    private val songsCache = TtlCache<List<Track>>(clock)
    private val albumsCache = TtlCache<List<Album>>(clock)
    private val albumSongsCache = TtlCache<List<Track>>(clock)
    private val recentLock = Mutex()

    private var searchJob: Job? = null
    private var songsJob: Job? = null
    private var albumsJob: Job? = null
    private var albumJob: Job? = null
    private var searchGen = 0
    private var songsGen = 0
    private var albumsGen = 0
    private var albumGen = 0

    private fun dispatch(event: ArtistEvent) = mutable.update { reduceArtistSearch(it, event) }

    /** Baca riwayat tersimpan sekali saat aplikasi mulai (tidak menimpa riwayat yang sudah terbentuk). */
    fun loadRecent() {
        scope.launchGuarded(logger) { dispatch(ArtistEvent.RecentLoaded(recentStore.read())) }
    }

    fun setMode(mode: SearchMode) = dispatch(ArtistEvent.SetMode(mode))

    fun setSort(sort: ArtistSort) = dispatch(ArtistEvent.SetSort(sort))

    private fun abortAlbums() {
        albumsGen++
        albumGen++
        albumsJob?.cancel()
        albumJob?.cancel()
        albumsJob = null
        albumJob = null
    }

    private fun abortAll() {
        searchGen++
        songsGen++
        searchJob?.cancel()
        songsJob?.cancel()
        searchJob = null
        songsJob = null
        abortAlbums()
    }

    private fun isCancel(error: MvError) = error == MvError.Cancelled

    /** Cari daftar artis dari kata kunci. */
    fun search(query: String) {
        abortAll()
        val key = normalizeSearchText(query)
        val cached = searchCache.get(key)
        dispatch(ArtistEvent.SearchStarted(query, cached))
        if (cached != null) return
        val gen = searchGen
        searchJob =
            scope.launchGuarded(logger, onError = { if (gen == searchGen) dispatch(ArtistEvent.SearchFailed) }) {
                when (val r = source.searchArtists(query)) {
                    is Outcome.Ok -> {
                        if (gen != searchGen) return@launchGuarded
                        if (r.value.isNotEmpty()) searchCache.put(key, r.value)
                        dispatch(ArtistEvent.SearchDone(r.value))
                    }
                    is Outcome.Err -> if (gen == searchGen && !isCancel(r.error)) dispatch(ArtistEvent.SearchFailed)
                }
            }
    }

    /** Pencarian artis ber-cache untuk blok "Artis" di bawah kolom saring; gagal = daftar kosong. */
    suspend fun cachedSearch(query: String): List<Artist> {
        val key = normalizeSearchText(query)
        searchCache.get(key)?.let { return it }
        val found = source.searchArtists(query).getOrNull().orEmpty()
        if (found.isNotEmpty()) searchCache.put(key, found)
        return found
    }

    /** Buka satu artis dan muat lagunya. [fromRecent]: dibuka dari "Terakhir dibuka" atau dari Beranda/jelajah. */
    fun open(
        artist: Artist,
        fromRecent: Boolean = false,
    ) {
        songsGen++
        songsJob?.cancel()
        songsJob = null
        abortAlbums()
        val recent = recentWith(artist, mutable.value.recent)
        val cached = songsCache.get(artist.id)
        dispatch(ArtistEvent.Opened(artist, fromRecent, recent, cached))
        persistRecent()
        if (cached != null) return
        val gen = songsGen
        songsJob =
            scope.launchGuarded(logger, onError = { if (gen == songsGen) dispatch(ArtistEvent.SongsFailed) }) {
                when (val r = source.artistSongs(artist)) {
                    is Outcome.Ok -> {
                        if (gen != songsGen) return@launchGuarded
                        if (r.value.isNotEmpty()) songsCache.put(artist.id, r.value)
                        dispatch(ArtistEvent.SongsLoaded(r.value))
                        val s = mutable.value
                        if (s.tab == ArtistTab.Albums && s.albums.isEmpty() && s.albumsPhase != LoadPhase.Loading) loadAlbums()
                    }
                    is Outcome.Err -> if (gen == songsGen && !isCancel(r.error)) dispatch(ArtistEvent.SongsFailed)
                }
            }
    }

    /** Ulangi pemuatan terakhir yang gagal (tombol "Coba lagi" daftar artis / lagu artis). */
    fun retry() {
        val s = mutable.value
        val selected = s.selected
        if (selected != null) open(selected, s.openedFromRecent) else search(s.submitted)
    }

    /** Pindah tab Lagu/Album; diskografi dimuat saat tab Album pertama dibuka (atau setelah gagal). */
    fun setTab(tab: ArtistTab) {
        dispatch(ArtistEvent.SetTab(tab))
        val phase = mutable.value.albumsPhase
        if (tab == ArtistTab.Albums && (phase == LoadPhase.Idle || phase == LoadPhase.Error)) loadAlbums()
    }

    fun loadAlbums() {
        val artist = mutable.value.selected ?: return
        albumsGen++
        albumsJob?.cancel()
        val cached = albumsCache.get(artist.id)
        if (cached != null) {
            albumsJob = null
            dispatch(ArtistEvent.AlbumsReady(cached))
            return
        }
        dispatch(ArtistEvent.AlbumsLoading)
        val gen = albumsGen
        albumsJob =
            scope.launchGuarded(logger, onError = { if (gen == albumsGen) dispatch(ArtistEvent.AlbumsFallback(failed = true)) }) {
                when (val r = source.artistAlbums(artist.id)) {
                    is Outcome.Ok -> {
                        if (gen != albumsGen) return@launchGuarded
                        if (r.value.isEmpty()) {
                            dispatch(ArtistEvent.AlbumsFallback(failed = false))
                        } else {
                            albumsCache.put(artist.id, r.value)
                            dispatch(ArtistEvent.AlbumsReady(r.value))
                        }
                    }
                    is Outcome.Err -> if (gen == albumsGen && !isCancel(r.error)) dispatch(ArtistEvent.AlbumsFallback(failed = true))
                }
            }
    }

    /** Buka satu album di dalam halaman artis dan muat lagunya. Album lokal: saring dari lagu yang sudah dimuat. */
    fun openAlbum(album: Album) {
        val artist = mutable.value.selected ?: return
        albumGen++
        albumJob?.cancel()
        albumJob = null
        if (album.derivedLocally) {
            val key = normalizeSearchText(album.title)
            val songs = mutable.value.songs.filter { normalizeSearchText(it.album) == key }
            dispatch(ArtistEvent.AlbumOpened(album, songs))
            return
        }
        val cached = albumSongsCache.get(album.id)
        dispatch(ArtistEvent.AlbumOpened(album, cached))
        if (cached != null) return
        val gen = albumGen
        albumJob =
            scope.launchGuarded(logger, onError = { if (gen == albumGen) dispatch(ArtistEvent.AlbumSongsFailed) }) {
                when (val r = source.albumSongs(album, artist.name)) {
                    is Outcome.Ok -> {
                        if (gen != albumGen) return@launchGuarded
                        if (r.value.isNotEmpty()) albumSongsCache.put(album.id, r.value)
                        dispatch(ArtistEvent.AlbumSongsLoaded(r.value))
                    }
                    is Outcome.Err -> if (gen == albumGen && !isCancel(r.error)) dispatch(ArtistEvent.AlbumSongsFailed)
                }
            }
    }

    /** Ulangi muat lagu album yang gagal. */
    fun retryAlbum() {
        mutable.value.album?.let { openAlbum(it) }
    }

    fun closeAlbum() {
        albumGen++
        albumJob?.cancel()
        albumJob = null
        dispatch(ArtistEvent.CloseAlbum)
    }

    /** Dari detail artis kembali ke daftar artis (atau ke riwayat bila dibuka dari sana). */
    fun back() {
        songsGen++
        songsJob?.cancel()
        songsJob = null
        abortAlbums()
        dispatch(ArtistEvent.Back)
    }

    /** Hapus semua hasil artis (mode tetap). */
    fun clear() {
        abortAll()
        dispatch(ArtistEvent.Clear)
    }

    fun clearRecent() {
        dispatch(ArtistEvent.RecentCleared)
        persistRecent()
    }

    /** Selalu menulis keadaan TERBARU di bawah kunci, jadi dua penulisan beruntun tidak saling menimpa dengan data lama. */
    private fun persistRecent() {
        scope.launchGuarded(logger) { recentLock.withLock { recentStore.write(mutable.value.recent) } }
    }
}
