package com.musicverse.shared.home

import com.musicverse.shared.core.coroutines.launchGuarded
import com.musicverse.shared.core.log.Logger
import com.musicverse.shared.core.time.Clock
import com.musicverse.shared.domain.catalog.Artist
import com.musicverse.shared.domain.history.PlayLogEntry
import com.musicverse.shared.domain.history.RecentPlay
import com.musicverse.shared.domain.history.recentKey
import com.musicverse.shared.domain.playlist.SavedPlaylist
import com.musicverse.shared.domain.playlist.isLikedId
import com.musicverse.shared.domain.playlist.UserPlaylist
import com.musicverse.shared.domain.player.SimilarTrackSource
import com.musicverse.shared.domain.player.radioTrackKey
import com.musicverse.shared.domain.track.Track
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

private const val SEEDS_FROM_ARTISTS = 2
private const val SEEDS_FROM_HISTORY = 3
private const val MAX_SEEDS = 3
private const val FAV_RESOLVE_RETRIES = 2
private const val FAV_RESOLVE_RETRY_MS = 1_500L
private const val GENRE_SECTION_MIN_TRACKS = 4
private const val GENRE_SECTION_SUBTITLE = "Based on what you play most"

/** Baris "Quick picks" (rekomendasi dari lagu mirip benih dengar); tampil bila ada minimal sekian lagu. */
const val QUICK_PICKS_SECTION_ID = "quick-picks"
const val QUICK_PICKS_MIN_TO_SHOW = 5
private const val QUICK_PICKS_TITLE = "Quick picks"
private const val QUICK_PICKS_SUBTITLE = "Based on what you’ve been playing"

/** Id rekomendasi chart untuk pengguna tanpa riwayat: judul dan subjudul legacy. */
private const val CHART_SECTION_TITLE = "Top songs for you"
private const val CHART_SECTION_SUBTITLE = "Trending now"

/** Padanan `HomeFeed` di `useHomeFeed.ts`. */
data class HomeFeed(
    val favPlaylists: List<FavPlaylist>,
    val favArtists: List<FavArtist>,
    val sections: List<RecSection>,
    val replay: List<Track>,
    /** Selera pengguna; [TasteProfile.isWarm] false = Beranda tampil bawaan. */
    val taste: TasteProfile = TasteProfile.EMPTY,
    /** "Favorit yang terlupakan" ([forgottenFavorites]); kosong = baris tidak tampil. */
    val forgotten: List<Track> = emptyList(),
    /** Semua pemuatan sejak [HomeFeedRunner.start] sudah selesai (berhasil atau gagal). */
    val ready: Boolean = true,
    /** Quick picks sedang dihitung ulang (bukan dari cache): hanya Speed dial yang perlu kerangka. */
    val quickLoading: Boolean = false,
    /** Kolam undian "Kejutan" ([surprisePoolOf]). */
    val surprise: List<Track> = emptyList(),
)

/**
 * Bahan lokal untuk menyusun Beranda, diambil saat [HomeFeedRunner.start] (log putar dan riwayat cari: legacy
 * `useMemo([])`; `recent`/`saved`/`mine` diperbarui lewat [HomeFeedRunner.updateLibrary]).
 */
data class HomeInputs(
    val recent: List<RecentPlay>,
    val saved: List<SavedPlaylist>,
    val mine: List<UserPlaylist>,
    val playLog: List<PlayLogEntry>,
    /** Kata kunci pencarian terbaru dulu (`SearchHistoryStore.read()`). */
    val searchHistory: List<String>,
    /** Sinyal dilewati/selesai diputar per artis; kosong = tidak ada pengaruh. */
    val signals: ListenSignals = ListenSignals.EMPTY,
    /** Kunci [radioTrackKey] lagu "tidak suka": tidak pernah masuk Quick picks. */
    val blockedKeys: Set<String> = emptySet(),
    /** Lama dengar per putaran ([PlayTimeLog]); dasar Quick picks dan Favorit terlupakan. */
    val playTimes: List<PlayTimeEntry> = emptyList(),
    /** Identitas ([trackIdentity]) lagu yang tercatat sebagai episode podcast; dasar mengenali artis yang sebenarnya podcast. */
    val episodeIdentities: Set<String> = emptySet(),
)

private data class Parts(
    val enabled: Boolean = false,
    val favPlaylists: List<FavPlaylist> = emptyList(),
    val replay: List<Track> = emptyList(),
    val top: List<TopArtist> = emptyList(),
    val hits: Map<String, Artist?> = emptyMap(),
    /** Nama artis favorit yang ternyata podcast -> sampul episodenya ([podcastArtistsOf]). */
    val podcasts: Map<String, String?> = emptyMap(),
    val sections: List<RecSection> = emptyList(),
    val recLoading: Boolean = true,
    val taste: TasteProfile = TasteProfile.EMPTY,
    val genreSections: List<RecSection> = emptyList(),
    val forgotten: List<Track> = emptyList(),
    val quick: RecSection? = null,
    val loading: Boolean = true,
    val quickLoading: Boolean = false,
    val surpriseHistory: List<Track> = emptyList(),
    val blockedKeys: Set<String> = emptySet(),
)

/**
 * Pelari data Beranda (legacy `hooks/useHomeFeed.ts`): menyusun [HomeFeed] di perangkat dari riwayat dengar dan
 * riwayat cari, dengan bagian jaringan yang menyusul satu per satu lewat [HomeFeedService]:
 *  1. artis favorit: foto dicari berurutan per nama; hanya dipakai bila nama hasil cocok ([sameArtist]);
 *  2. rekomendasi: benih dari 2 artis teratas lalu kata kunci pencarian (total maks. 3), radio artis per benih;
 *     tanpa benih = chart dunia sebagai satu bagian.
 *
 * Aturan komposisi ("Dengar lagi", playlist favorit) ada di `HomeFeedRules.kt`; kelas ini hanya
 * mengatur urutan dan data yang menyusul. [stop] (legacy `enabled = false`, mis. saat hasil cari tampil)
 * membatalkan semua permintaan dan MEMPERTAHANKAN isi yang sudah ada. Galat tidak pernah tampil: bagian yang gagal
 * tidak muncul; satu pekerjaan yang jatuh tidak menahan penanda "memuat" selamanya.
 *
 * Bahan lokal di [HomeInputs] dibaca sekali saat [start] kecuali playlist favorit, yang diperbarui lewat
 * [updateLibrary] (cermin reaktivitas legacy).
 *
 * Panggil dari satu thread yang sama (di aplikasi: thread latar khusus feed).
 */
class HomeFeedRunner(
    private val scope: CoroutineScope,
    private val service: HomeFeedService,
    private val clock: Clock,
    private val logger: Logger,
    /** Sumber lagu mirip untuk "Quick picks" (Deezer); null = baris itu tidak ada. */
    private val similar: SimilarTrackSource? = null,
    /** Cache hasil Quick picks bersuara (TTL); null = dihitung ulang tiap Beranda dimuat. */
    private val quickCache: QuickPicksCache? = null,
    /** Radio untuk bagian "Because you often listen to …", berbenih lagu artis itu dari Riwayat; null = radio artis Deezer. */
    private val sectionRadio: SimilarTrackSource? = null,
    /** Cache bagian rekomendasi dan genre: tampil seketika selagi jaringan memuat yang baru; null = tanpa cache. */
    private val recCache: RecSectionsCache? = null,
    private val genreCache: RecSectionsCache? = null,
) {
    private val parts = MutableStateFlow(Parts())
    private val jobs = ArrayList<Job>()

    /** Aliran isi Beranda; setiap perubahan bahan menghasilkan nilai baru. */
    val feed: Flow<HomeFeed> = parts.map { assemble(it) }

    /** Isi Beranda saat ini (tanpa menunggu aliran). */
    val current: HomeFeed get() = assemble(parts.value)

    /** Waktu (ms) pemuatan terakhir SELESAI seluruhnya; `null` = belum pernah selesai, atau sedang/pernah dibatalkan. */
    @kotlin.concurrent.Volatile
    private var loadedAt: Long? = null

    /** Naik tiap [start]; pembaruan senyap yang dimulai sebelum [start] berikutnya tidak boleh menulis hasilnya. */
    private var epoch = 0

    /**
     * Pembaruan SENYAP di belakang layar (dipanggil berkala): bahan lokal (Dengar lagi, Favorit terlupakan, Kejutan)
     * dihitung ulang dari [inputs] dan Quick picks dicek ulang (cache bersidik jari: tanpa perubahan = tanpa jaringan).
     * Isi lama TIDAK dikosongkan, penanda memuat TIDAK menyala, dan hasil hanya menggantikan bila benar-benar beda,
     * jadi Speed dial berganti di tempat tanpa skeleton/kedip. Dilewati selama pemuatan penuh belum selesai. Tidak ikut
     * dibatalkan [stop] (Beranda ditinggalkan, pembaruan tetap jalan).
     */
    fun refreshQuiet(inputs: HomeInputs) {
        if (parts.value.loading) return
        val mine = epoch
        val now = clock.nowMs()
        val forgotten = forgottenFavorites(inputs.playLog, inputs.playTimes, now)
        val replay = replayCandidates(inputs.playLog, now)
        val history = surpriseHistory(inputs.playLog, inputs.playTimes, forgotten, now)
        parts.update {
            if (it.forgotten == forgotten && it.replay == replay && it.surpriseHistory == history && it.blockedKeys == inputs.blockedKeys) {
                it
            } else {
                it.copy(forgotten = forgotten, replay = replay, surpriseHistory = history, blockedKeys = inputs.blockedKeys)
            }
        }
        scope.launchGuarded(logger, onError = {}) { loadQuick(inputs, now, silent = true, stillValid = { epoch == mine }) }
    }

    /**
     * `true` bila isi Beranda sudah selesai dimuat penuh kurang dari [maxAgeMs] lalu. Dipakai pemanggil untuk TIDAK
     * memanggil [start] lagi saat Beranda dibuka kembali dari halaman lain (start mengosongkan isi lalu menghitung
     * ulang Quick picks, jadi Speed dial berkedip/berganti isi).
     */
    fun isFresh(maxAgeMs: Long): Boolean {
        val at = loadedAt ?: return false
        val age = clock.nowMs() - at
        return !parts.value.loading && age in 0 until maxAgeMs
    }

    /** Mulai (atau mulai ulang) memuat. Isi lama dikosongkan seperti legacy (`setSections([])`). */
    fun start(inputs: HomeInputs) {
        cancelJobs()
        loadedAt = null
        epoch++
        val now = clock.nowMs()
        val base = buildTasteProfile(
                inputs.playLog,
                inputs.searchHistory,
                inputs.recent,
                now,
                inputs.signals,
                inputs.mine.firstOrNull { isLikedId(it.id) }?.tracks.orEmpty(),
            )
        // Profil cukup = urutan artis menurut bobot berpeluruhan (selera terkini); belum cukup = hitungan lama.
        val top = if (base.isWarm) base.topArtists(inputs.playLog) else topArtistsOf(inputs.playLog, HOME_TOP_ARTISTS)
        val forgotten = forgottenFavorites(inputs.playLog, inputs.playTimes, now)
        parts.value =
            Parts(
                enabled = true,
                favPlaylists = favoritePlaylists(inputs.recent, inputs.saved, inputs.mine),
                replay = replayCandidates(inputs.playLog, now),
                top = top,
                podcasts = podcastArtistsOf(inputs.playLog, inputs.episodeIdentities).filterKeys { name -> top.any { it.name == name } },
                taste = base,
                forgotten = forgotten,
                surpriseHistory = surpriseHistory(inputs.playLog, inputs.playTimes, forgotten, now),
                blockedKeys = inputs.blockedKeys,
            )
        jobs += launchJob(onError = {}) { resolveFavorites(top) }
        jobs += launchJob(onError = { parts.update { it.copy(recLoading = false) } }) {
            recommend(top.map { it.name }.filter { it !in parts.value.podcasts }, inputs.searchHistory, inputs.playLog)
        }
        jobs += launchJob(onError = {}) { resolveTaste(base, inputs) }
        jobs += launchJob(onError = { parts.update { it.copy(quickLoading = false) } }) { loadQuick(inputs, now) }
        val work = jobs.toList()
        jobs += launchJob(onError = {}) {
            work.joinAll()
            parts.update { it.copy(loading = false) }
            loadedAt = clock.nowMs()
        }
    }

    /**
     * Hitung ulang "Playlist favorit" dari bahan perpustakaan terbaru. Di legacy `useFavoritePlaylists` bereaksi
     * terhadap `recent`, `saved`, dan `playlists` (hanya log putar dan riwayat cari yang dibaca sekali), jadi bagian
     * ini harus ikut berubah selama Beranda terbuka. Tidak menyentuh bagian jaringan yang sedang dimuat.
     */
    fun updateLibrary(
        recent: List<RecentPlay>,
        saved: List<SavedPlaylist>,
        mine: List<UserPlaylist>,
    ) {
        val favs = favoritePlaylists(recent, saved, mine)
        parts.update { if (it.favPlaylists == favs) it else it.copy(favPlaylists = favs) }
    }

    /** Batalkan semua permintaan; isi yang sudah ada tetap, penanda "memuat" mati. */
    fun stop() {
        cancelJobs()
        parts.update { it.copy(enabled = false) }
    }

    private fun launchJob(
        onError: () -> Unit,
        block: suspend () -> Unit,
    ): Job = scope.launchGuarded(logger, onError = { onError() }) { block() }

    private fun cancelJobs() {
        jobs.forEach { it.cancel() }
        jobs.clear()
    }

    private suspend fun resolveFavorites(top: List<TopArtist>) {
        // Putaran 0 = semua artis; putaran berikutnya hanya yang belum ketemu (gagal jaringan / dibatasi Deezer
        // sesaat), setelah jeda. Artis yang memang tidak ada di katalog (mis. podcast) cuma diulang dua kali.
        // Podcast tidak dicari di katalog artis: dibuka sebagai acara podcast.
        val podcastNames = parts.value.podcasts.keys
        var pending = top.filter { it.name !in podcastNames }
        for (round in 0..FAV_RESOLVE_RETRIES) {
            if (pending.isEmpty()) return
            if (round > 0) delay(FAV_RESOLVE_RETRY_MS * round)
            val missed = ArrayList<TopArtist>()
            for (item in pending) {
                val hit = service.resolveArtistByName(item.name)
                val matched = hit?.takeIf { sameArtist(it.name, item.name) }
                if (matched == null) missed += item
                if (matched != null || round == 0) {
                    parts.update { it.copy(hits = it.hits + (item.name to matched)) }
                }
            }
            pending = missed
        }
    }

    private suspend fun recommend(
        names: List<String>,
        searchHistory: List<String>,
        playLog: List<PlayLogEntry>,
    ) {
        val blocked = parts.value.blockedKeys
        val cachedSections =
            recCache?.read(clock.nowMs()).orEmpty().mapNotNull { s ->
                s.copy(tracks = s.tracks.filterNot { radioTrackKey(it) in blocked }).takeIf { it.tracks.isNotEmpty() }
            }
        // Ada cache: tampil seketika dan diganti sekaligus setelah selesai (tanpa melonjak). Tanpa cache: bertahap seperti biasa.
        val progressive = cachedSections.isEmpty()
        parts.update { it.copy(sections = cachedSections, recLoading = true) }
        val seeds = ArrayList<Pair<Artist, String>>()
        val seen = HashSet<String>()
        for (name in names.take(SEEDS_FROM_ARTISTS)) {
            val hit = service.resolveArtistByName(name)
            if (hit != null && sameArtist(hit.name, name) && seen.add(hit.id)) {
                seeds += hit to "Because you often listen to ${hit.name}"
            }
        }
        for (query in searchHistory.take(SEEDS_FROM_HISTORY)) {
            if (seeds.size >= MAX_SEEDS) break
            val hit = service.resolveArtistByQuery(query)
            if (hit != null && seen.add(hit.id)) seeds += hit to "Because you searched for “$query”"
        }
        if (seeds.isEmpty()) {
            val chart = service.chartTracks()
            val section =
                if (chart.isNullOrEmpty()) {
                    emptyList()
                } else {
                    listOf(RecSection(CHART_SECTION_ID, CHART_SECTION_TITLE, CHART_SECTION_SUBTITLE, chart))
                }
            if (section.isNotEmpty() || progressive) {
                parts.update { it.copy(sections = section, recLoading = false) }
                recCache?.write(clock.nowMs(), section)
            } else {
                parts.update { it.copy(recLoading = false) }
            }
            return
        }
        val fresh = ArrayList<RecSection>()
        for ((artist, title) in seeds) {
            // Artis dari riwayat pencarian belum tentu pernah diputar: benihnya lagu pertama radio artis Deezer.
            val seed =
                playLog
                    .filter { sameArtist(it.track.artistText.substringBefore(','), artist.name) }
                    .maxByOrNull { it.at }
                    ?.track
                    ?: if (sectionRadio != null) service.artistRadio(artist.id)?.firstOrNull() else null
            val radio = sectionRadio
            val tracks =
                if (radio != null && seed != null) {
                    radio.similarTo(seed).ifEmpty { service.artistRadio(artist.id).orEmpty() }
                } else {
                    service.artistRadio(artist.id)
                }
            if (!tracks.isNullOrEmpty()) {
                fresh += RecSection("radio-${artist.id}", title, null, tracks)
                if (progressive) parts.update { it.copy(sections = fresh.toList()) }
            }
        }
        // Hasil baru menggantikan cache sekaligus; semua gagal = cache lama tetap tampil dan tidak ditimpa.
        if (fresh.isNotEmpty()) {
            parts.update { it.copy(sections = fresh.toList(), recLoading = false) }
            recCache?.write(clock.nowMs(), fresh)
        } else {
            parts.update { it.copy(recLoading = false) }
        }
    }

    /**
     * Genre dari artis teratas (satu permintaan per artis, lalu cache 30 hari), lalu profil diperkaya dan dua genre
     * teratas jadi bagian "More {genre} for you" berisi lagu chart genre itu yang BELUM pernah diputar. Gagal di
     * tengah jalan = bagian itu tidak tampil; Beranda tetap jalan dengan profil artis saja.
     */
    private suspend fun resolveTaste(
        base: TasteProfile,
        inputs: HomeInputs,
    ) {
        if (!base.isWarm) return
        // Genre terakhir tampil seketika selagi dihitung ulang lewat jaringan.
        val cachedGenres =
            genreCache?.read(clock.nowMs()).orEmpty().mapNotNull { s ->
                s.copy(tracks = s.tracks.filterNot { radioTrackKey(it) in inputs.blockedKeys }).takeIf { it.tracks.isNotEmpty() }
            }
        if (cachedGenres.isNotEmpty()) parts.update { it.copy(genreSections = cachedGenres) }
        val samples = sampleTitlesByArtist(inputs.playLog)
        val byArtist = LinkedHashMap<String, List<Long>>()
        for (artist in base.artists.take(TASTE_GENRE_ARTISTS)) {
            val title = samples[artist.key] ?: continue
            val ids = service.artistGenreIds(artist.name, title) ?: continue
            byArtist[artist.key] = ids
        }
        val names = service.genres().orEmpty().mapNotNull { g -> g.id.toLongOrNull()?.let { it to g.name } }.toMap()
        val enriched = base.withGenres(byArtist, names)
        if (enriched.genreWeights.isEmpty()) return
        parts.update { it.copy(taste = enriched) }

        val heard = inputs.playLog.mapTo(HashSet()) { recentKey(it.track) }
        val sections = ArrayList<RecSection>()
        for ((id, _) in enriched.topGenres(TASTE_TOP_GENRES)) {
            val name = names[id] ?: continue
            val fresh = service.genreTracks(id.toString())?.filter { recentKey(it) !in heard }.orEmpty()
            if (fresh.size < GENRE_SECTION_MIN_TRACKS) continue
            sections += RecSection("genre-$id", "More $name for you", GENRE_SECTION_SUBTITLE, fresh)
        }
        parts.update { it.copy(genreSections = sections) }
        genreCache?.write(clock.nowMs(), sections)
    }

    /**
     * "Quick picks" (cara Metrolist): benih = putaran terakhir + lama dengar terbanyak pekan ini + sepanjang log; tiap
     * benih memilih lagu mirip, lagu yang disebut paling banyak benih naik ke atas ([loadQuickPicks]). Lagu "tidak
     * suka" tidak ikut. Terlalu sedikit hasil (jaringan gagal) = campuran lokal ([classicQuickPicks]) dari lagu
     * hasil suara + favorit terlupakan; masih di bawah [QUICK_PICKS_MIN_TO_SHOW] = baris tidak tampil.
     */
    private suspend fun loadQuick(
        inputs: HomeInputs,
        now: Long,
        silent: Boolean = false,
        stillValid: () -> Boolean = { true },
    ) {
        val source = similar ?: return
        val seeds = quickPickSeeds(inputs.playLog, inputs.playTimes, now)
        if (seeds.isEmpty()) return
        val blocked = { track: Track -> radioTrackKey(track) in inputs.blockedKeys }
        val heard = seeds.mapTo(HashSet()) { recentKey(it) }
        val fingerprint = quickPicksFingerprint(seeds.map { recentKey(it) }, inputs.blockedKeys)
        val cached = quickCache?.read(now, fingerprint)?.filterNot(blocked)?.takeIf { it.size >= QUICK_PICKS_MIN_TO_SHOW }
        // Cache lama (benih berubah / kedaluwarsa) tetap tampil seketika; yang baru menggantikannya setelah selesai.
        val stale =
            if (cached == null && !silent) {
                quickCache?.readAny()?.filterNot(blocked)?.takeIf { it.size >= QUICK_PICKS_MIN_TO_SHOW }
            } else {
                null
            }
        if (stale != null) {
            if (stillValid()) {
                parts.update {
                    if (it.quick != null) it else it.copy(quick = RecSection(QUICK_PICKS_SECTION_ID, QUICK_PICKS_TITLE, QUICK_PICKS_SUBTITLE, stale))
                }
            }
        } else if (cached == null && !silent) {
            parts.update { it.copy(quickLoading = true) }
        }
        val voted =
            cached
                ?: loadQuickPicks(seeds, source, exclude = blocked, excludeKeys = heard).take(CLASSIC_PICK_COUNT).also {
                    if (it.size >= QUICK_PICKS_MIN_TO_SHOW) quickCache?.write(now, fingerprint, it)
                }
        // Senyap: jaringan gagal (terlalu sedikit hasil) = biarkan Quick picks yang tampil; jangan diacak ulang.
        if (silent && voted.size < QUICK_PICKS_MIN_TO_SHOW) return
        // Jaringan gagal tetapi sudah ada tampilan sementara: pertahankan, jangan diganti campuran acak.
        if (stale != null && voted.size < QUICK_PICKS_MIN_TO_SHOW) return
        val picks =
            if (voted.size >= QUICK_PICKS_MIN_TO_SHOW) {
                voted
            } else {
                classicQuickPicks(voted, parts.value.forgotten, Random.Default, exclude = blocked)
            }
        if (!stillValid()) return
        if (!silent) parts.update { it.copy(quickLoading = false) }
        if (picks.size < QUICK_PICKS_MIN_TO_SHOW) return
        parts.update {
            if (silent && it.quick?.tracks == picks) it else it.copy(quick = RecSection(QUICK_PICKS_SECTION_ID, QUICK_PICKS_TITLE, QUICK_PICKS_SUBTITLE, picks))
        }
    }

    private fun assemble(state: Parts): HomeFeed {
        val favArtists = state.top.map { FavArtist(
                it.name,
                it.count,
                state.hits[it.name],
                podcast = it.name in state.podcasts,
                cover = state.podcasts[it.name],
            ) }
        return HomeFeed(
            favPlaylists = state.favPlaylists,
            favArtists = favArtists,
            // Bagian genre menyusul setelah radio artis.
            sections = listOfNotNull(state.quick) + state.sections + state.genreSections,
            replay = state.replay,
            taste = state.taste,
            forgotten = state.forgotten,
            ready = !state.loading,
            quickLoading = state.quickLoading,
            surprise = surprisePoolOf(state.surpriseHistory, state.quick?.tracks.orEmpty(), state.blockedKeys),
        )
    }
}
