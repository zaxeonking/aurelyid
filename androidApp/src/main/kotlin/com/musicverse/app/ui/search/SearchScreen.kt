@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.musicverse.app.ui.search

import com.musicverse.app.designsystem.collectAsStateCached
import com.musicverse.app.designsystem.smoothScrollToTop
import com.musicverse.app.designsystem.MvTopNotice
import com.musicverse.app.designsystem.MvToastPill
import androidx.compose.foundation.background
import com.musicverse.app.designsystem.MvPresence
import com.musicverse.app.designsystem.mvItem
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicverse.app.R
import com.musicverse.app.designsystem.MvTheme
import com.musicverse.app.designsystem.MvChip
import com.musicverse.app.designsystem.MvSectionHeader
import com.musicverse.app.designsystem.mvSurface
import com.musicverse.app.designsystem.MvSurfaceRole
import com.musicverse.shared.domain.catalog.Genre
import com.musicverse.shared.domain.player.PlaybackStatus
import com.musicverse.shared.domain.track.Track
import com.musicverse.shared.home.activeRowKey
import com.musicverse.shared.home.moodById
import com.musicverse.shared.home.rowActivityOf
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.NavFeatures
import com.musicverse.shared.navigation.SearchView
import com.musicverse.shared.search.LIVE_SEARCH_DEBOUNCE_MS
import com.musicverse.shared.search.BROWSE_DEFAULT_TITLE
import com.musicverse.shared.search.BrowseDetailState
import com.musicverse.shared.search.ImportInput
import com.musicverse.shared.search.SearchBody
import com.musicverse.shared.search.classifyImportInput
import com.musicverse.shared.search.SearchMode
import com.musicverse.shared.search.SearchStatus
import com.musicverse.shared.search.SubmitPlan
import com.musicverse.shared.search.collectAllSongs
import com.musicverse.shared.search.liveSearchQuery
import com.musicverse.shared.search.pickSurpriseMood
import com.musicverse.shared.search.searchBody
import com.musicverse.shared.search.surpriseToast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Yang layar Cari butuh dari luar; semuanya lambda supaya layar tidak mengenal `MusicVerseApp`/pemutar. */
class SearchActions(
    val navigate: (AppRoute) -> Unit,
    val up: () -> Unit,
    val playTracks: (List<Track>, Int) -> Unit,
    /** Radio dari satu lagu (menu lagu); bawaan tidak melakukan apa-apa. */
    val startRadio: (Track) -> Unit = {},
    /** Bagikan satu lagu lewat tautan (menu lagu); null = entri Bagikan tidak tampil. */
    val shareSong: ((Track) -> Unit)? = null,
    /** Buka pemutar penuh (dipakai saat video diketuk, supaya gambarnya langsung terlihat). */
    val openPlayer: () -> Unit = {},
    /** Putar satu lagu mulai dari detik tertentu (hasil "Dari lirik"); bawaan memutar dari awal. */
    val playTrackAt: (Track, Double) -> Unit = { track, _ -> playTracks(listOf(track), 0) },
)

private const val TOAST_MS = 2_600L

/**
 * Layar Cari (legacy `SearchPage.tsx`): judul, kolom cari, lalu salah satu isi menurut [searchBody]: hasil lagu, panel
 * artis, "Semua lagu", detail (suasana/genre/playlist/album), atau jelajah. Satu `LazyColumn`; tiap isi menambah
 * item lewat fungsi `...Items`. [route] dari shell; teks kolom disimpan `rememberSaveable`.
 *
 * Belum: tarik-untuk-segarkan.
 */
@Composable
fun SearchScreen(
    model: SearchModel,
    route: AppRoute.Search,
    features: NavFeatures,
    playbackStatus: PlaybackStatus,
    currentTrack: Track?,
    contentPadding: PaddingValues,
    actions: SearchActions,
    /** Alat playlist bersama (cek ketersediaan + Cari manual); status per layar dibersihkan saat layar ditutup. */
    tools: com.musicverse.app.ui.library.PlaylistToolsModel,
    /** Sheet pilih-playlist ("Simpan ke playlist saya" dari menu lagu). */
    picker: com.musicverse.app.ui.library.PlaylistPickerModel,
    isOnline: () -> Boolean,
    modifier: Modifier = Modifier,
    scrollToTopTick: Int = 0,
) {
    val gutter = contentPadding.calculateStartPadding(LayoutDirection.Ltr)
    val listState = remember { LazyListState() }
    val scope = rememberCoroutineScope()
    var toast by remember { mutableStateOf<String?>(null) }
    // Galat simpan Koleksi (limit/single/invalid) membawa judul, jadi teksnya disusun di komposisi (`libraryNoticeText`).
    var saveNotice by remember { mutableStateOf<com.musicverse.shared.library.LibraryNotice?>(null) }
    val saveNoticeText = saveNotice?.let { com.musicverse.app.ui.library.libraryNoticeText(it) }
    LaunchedEffect(saveNotice, saveNoticeText) {
        if (saveNoticeText != null) {
            toast = saveNoticeText
            saveNotice = null
        }
    }

    LaunchedEffect(Unit) { model.start() }

    // Panel ketersediaan (PAR-LIB-07): hanya untuk playlist Spotify dari tautan (legacy `PlaylistView`); hasil cari judul
    // tidak dicek **[?]**. Cek jalan otomatis saat playlist termuat dan ada koneksi; offline = panel menjelaskan.
    val searchState by model.search.state.collectAsState()
    val availability by tools.availability.collectAsState()
    val checkingNow by tools.checking.collectAsState()
    val postToolNotice = remember { { notice: com.musicverse.shared.library.LibraryNotice -> saveNotice = notice } }
    val toolSheets = com.musicverse.app.ui.library.rememberPlaylistToolSheets(tools, postToolNotice)
    val checkTarget =
        searchState.result?.takeIf {
            searchState.status == SearchStatus.Success && it.kind == com.musicverse.shared.domain.playlist.PlaylistKind.Remote && it.tracks.isNotEmpty()
        }
    LaunchedEffect(checkTarget?.id, checkTarget?.tracks?.size) {
        if (checkTarget == null) {
            tools.clearAvailability()
        } else if (isOnline()) {
            // Cek berjalan di scope aplikasi: tidak dihentikan saat pindah tab; kembali ke sini tidak mengulang dari nol.
            tools.ensureAvailabilityCheck("${checkTarget.id}:${checkTarget.tracks.size}", checkTarget.tracks)
        }
    }
    // Terkunci juga di jeda sebelum cek benar-benar mulai (online, playlist sudah tampil, hasil masih kosong): tanpa ini
    // ada celah singkat saat lagu bisa diputar sebelum `checking` menyala.
    val checkPending = checkTarget != null && isOnline() && availability.isEmpty()
    val lockPlayback = checkTarget != null && (checkingNow || checkPending)
    val availabilityPanel: (@Composable () -> Unit)? =
        checkTarget?.let { target ->
            {
                val offline = !isOnline()
                if (offline || availability.isNotEmpty()) {
                    com.musicverse.app.ui.library.AvailabilityPanel(
                        summary = com.musicverse.shared.library.summarizeAvailability(target.tracks, availability),
                        offline = offline,
                        missing = com.musicverse.shared.library.unavailableTracks(target.tracks, availability),
                        onRerun = { tools.checkAvailability(target.tracks) },
                        onManual = toolSheets::manualSearch,
                        modifier = Modifier.padding(horizontal = gutter).padding(top = 8.dp),
                    )
                }
            }
        }
    LaunchedEffect(scrollToTopTick) { if (scrollToTopTick > 0) listState.smoothScrollToTop() }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(TOAST_MS)
            toast = null
        }
    }

    val artistState by model.artists.state.collectAsState()
    val podcastState by model.podcasts.state.collectAsState()
    // Halaman daftar episode acara terbuka; kembali ke 0 tiap ganti acara.
    var podcastPage by rememberSaveable(podcastState.selected?.id) { mutableStateOf(0) }
    var podcastFilter by rememberSaveable(podcastState.selected?.id) { mutableStateOf("") }
    var artistSongFilter by rememberSaveable(artistState.selected?.id) { mutableStateOf("") }
    val followedArtists by model.follows.list.collectAsState()
    val followContext = androidx.compose.ui.platform.LocalContext.current
    val saved by model.saved.collectAsStateCached("search.saved", emptyList())
    val recent by model.recent.collectAsStateCached("search.recent", emptyList())
    val minePlaylists by model.mineSummaries.collectAsStateCached("search.mine", emptyList())
    val likedKeys by model.likedKeys.collectAsStateCached("search.liked", emptySet())
    // Dibaca di sini (bukan di dalam LazyColumn yang bukan composable) untuk tombol ✓ kartu hasil.
    val trackPlaylistIndex = com.musicverse.app.ui.LocalTrackPlaylists.current

    // Kembali ke layar Cari (mis. setelah ke Pustaka): kolom berisi kata kunci terakhir menurut mode aktif (Artis, Podcast, Lagu),
    // bukan kosong. Hasilnya sendiri tersimpan di pelari (tingkat aplikasi), jadi kolom dan hasil tetap sejalan.
    var text by com.musicverse.app.session.rememberPersistedText("search.text") {
        when (artistState.mode) {
            SearchMode.Artist -> artistState.submitted
            SearchMode.Podcast -> podcastState.submitted
            SearchMode.Track -> searchState.input
        }
    }
    var validation by remember { mutableStateOf<String?>(null) }
    // Teks terakhir yang benar-benar diketik/ditempel. Pencarian live Lagu hanya untuk ini, supaya teks lama yang
    // dipulihkan saat kembali ke layar Cari tidak menimpa playlist yang sedang dibuka.
    var typedText by remember { mutableStateOf<String?>(null) }
    // "Dari lirik": dicari 400 ms setelah berhenti mengetik, hanya di mode Lagu.
    var lyricHits by remember { mutableStateOf<List<com.musicverse.shared.domain.lyrics.LyricHit>>(emptyList()) }
    LaunchedEffect(text, artistState.mode) {
        if (artistState.mode != SearchMode.Track) {
            lyricHits = emptyList()
        } else {
            kotlinx.coroutines.delay(400)
            lyricHits = model.searchLyrics(text)
        }
    }
    var history by remember { mutableStateOf<List<String>>(emptyList()) }
    var podcastHistory by remember { mutableStateOf<List<String>>(emptyList()) }
    var filter by rememberSaveable { mutableStateOf("") }
    var genres by remember { mutableStateOf<List<Genre>>(emptyList()) }
    var surprising by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    var liveSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    var matches by remember { mutableStateOf<List<com.musicverse.shared.domain.catalog.Artist>>(emptyList()) }
    var resultFilter by rememberSaveable(searchState.requestId) { mutableStateOf("") }

    val mode = artistState.mode
    // Titik memuat di tombol Cari mengikuti mode: lagu, artis, atau podcast punya status pencarian masing-masing.
    val searchBusy =
        when (mode) {
            SearchMode.Track -> searchState.status == SearchStatus.Loading
            SearchMode.Artist -> artistState.phase == com.musicverse.shared.search.ArtistPhase.Searching
            SearchMode.Podcast -> podcastState.phase == com.musicverse.shared.search.PodcastPhase.Searching
        }
    // Album yang dibuka dari bagian "Album" di bawah hasil cari lagu. Hasil cari yang terbuka biasanya menang atas alamat
    // ([searchBody]), jadi tanpa ini rutenya pindah ke halaman album tetapi layar tetap di hasil cari (tampak tidak bisa dibuka).
    // Selama rute masih album itu, halaman album menang; begitu kembali, hasil cari tampil lagi seperti semula.
    var albumFromResults by rememberSaveable { mutableStateOf<String?>(null) }
    val routeAlbumId = route.id
    val body =
        if (mode == SearchMode.Track && albumFromResults != null && route.view == SearchView.Album && routeAlbumId == albumFromResults) {
            SearchBody.Detail(SearchView.Album, routeAlbumId.orEmpty())
        } else {
            searchBody(mode, searchState.opened, route)
        }
    LaunchedEffect(routeAlbumId, route.view) {
        if (albumFromResults != null && (route.view != SearchView.Album || routeAlbumId != albumFromResults)) albumFromResults = null
    }
    // Dihitung di sini (konteks @Composable), bukan di dalam isi LazyColumn: `remember` tidak boleh dipanggil di LazyListScope.
    val allSongs =
        if (body == SearchBody.AllSongs) {
            remember(searchState.result, saved, recent) {
                collectAllSongs(
                    listOf(searchState.result?.tracks.orEmpty()) + saved.map { it.playlist.tracks } + listOf(recent.map { it.track }),
                )
            }
        } else {
            emptyList()
        }

    // Detail dimuat per (view, id); `produceState` membatalkan pemuatan lama saat berpindah (legacy flag `off`).
    val detail = body as? SearchBody.Detail
    var detailQuery by remember(detail) { mutableStateOf("") }
    val detailState by produceState<BrowseDetailState>(BrowseDetailState.Loading, detail) {
        value = BrowseDetailState.Loading
        if (detail != null) value = model.detail.load(detail.view, detail.id)
    }
    val detailTitle =
        remember(detail) {
            when {
                detail == null -> BROWSE_DEFAULT_TITLE
                detail.view == SearchView.Mood -> moodById(detail.id)?.title ?: BROWSE_DEFAULT_TITLE
                else -> model.hints.get(detail.view, detail.id)?.name ?: BROWSE_DEFAULT_TITLE
            }
        }

    LaunchedEffect(Unit) { history = model.readHistory() }
    // Riwayat Podcast: dibaca ulang tiap pencarian podcast baru dikirim (pencatatan berjalan di latar belakang).
    LaunchedEffect(podcastState.submitted) {
        delay(150)
        podcastHistory = model.readPodcastHistory()
    }
    // Datang dari kolom cari Beranda: fokus ke kolom, sekali saja.
    LaunchedEffect(Unit) {
        if (model.consumeFocusRequest()) {
            delay(80)
            runCatching { focusRequester.requestFocus() }
        }
    }
    // Kembali dari halaman artis yang dibuka lewat Beranda/jelajah: pulihkan mode Lagu supaya jelajah tampil lagi.
    LaunchedEffect(mode, artistState.phase) {
        if (mode == SearchMode.Artist && artistState.phase == com.musicverse.shared.search.ArtistPhase.Idle && model.consumeFeedReturn()) {
            model.artists.setMode(SearchMode.Track)
        }
    }
    // Artis yang cocok dengan kata saring "Semua lagu" (ditunda 400 ms, minimal 2 huruf).
    LaunchedEffect(filter, body is SearchBody.AllSongs) {
        val q = filter.trim()
        if (body !is SearchBody.AllSongs || q.length < 2) {
            matches = emptyList()
            return@LaunchedEffect
        }
        delay(400)
        matches = model.artistMatches(q)
    }
    LaunchedEffect(searchState.requestId, artistState.submitted) {
        delay(150) // `record` berjalan di latar belakang
        history = model.readHistory()
    }
    LaunchedEffect(body is SearchBody.Browse) {
        if (body is SearchBody.Browse && genres.isEmpty()) model.genres()?.let { genres = it }
    }
    // Saran judul diminta paralel dengan pencarian utama; hanya tampil saat kolom fokus dan mode Lagu aktif.
    // LaunchedEffect otomatis membatalkan permintaan lama saat teks berubah.
    LaunchedEffect(text, mode, focused) {
        liveSuggestions = emptyList()
        if (!focused || mode != SearchMode.Track || text.trim().length < 2 || classifyImportInput(text) !is ImportInput.Search) {
            return@LaunchedEffect
        }
        delay(LIVE_SEARCH_DEBOUNCE_MS)
        liveSuggestions = try {
            model.suggestFast(text)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
    }

    // Lagu, Artis, dan Podcast: hasil muncul saat mengetik setelah debounce singkat; kata kunci lama dibatalkan.
    LaunchedEffect(text, mode) {
        val submitted =
            when (mode) {
                SearchMode.Artist -> model.artists.state.value.submitted
                SearchMode.Podcast -> model.podcasts.state.value.submitted
                SearchMode.Track -> if (text == typedText) searchState.input else return@LaunchedEffect
            }
        val query = liveSearchQuery(text, submitted) ?: return@LaunchedEffect
        delay(LIVE_SEARCH_DEBOUNCE_MS)
        when (mode) {
            SearchMode.Artist -> model.artists.search(query)
            SearchMode.Podcast -> model.podcasts.search(query)
            // Diperiksa lagi: tombol cari bisa saja sudah mengirim kata yang sama selama jeda.
            SearchMode.Track -> if (searchState.input != query) model.liveSearch(query)
        }
    }

    val emptyTrack = stringResource(R.string.search_empty_track)
    val emptyArtist = stringResource(R.string.search_empty_artist)
    val emptyPodcast = stringResource(R.string.search_empty_podcast)
    val surpriseFailed = stringResource(R.string.search_surprise_failed)

    val postRowNotice = remember { { notice: com.musicverse.shared.library.LibraryNotice -> saveNotice = notice } }
    val sheets = com.musicverse.app.ui.library.rememberPlaylistSheets(picker, postRowNotice)
    val openTrackMenu =
        com.musicverse.app.ui.search.rememberSearchTrackMenu(model, sheets, actions.playTracks, actions.startRadio, postRowNotice, shareSong = actions.shareSong)
    val rowActions =
        remember(likedKeys, openTrackMenu, model) {
            SearchRowActions(
                hintFor = { t, dir ->
                    com.musicverse.shared.library.swipeHintFor(
                        selecting = false,
                        direction = dir,
                        selected = false,
                        liked = com.musicverse.shared.domain.playlist.trackIdentity(t) in likedKeys,
                        offlineBlocked = false,
                        isCurrent = model.isCurrent(t),
                    )
                },
                onSwipe = { t, dir ->
                    when (com.musicverse.shared.library.swipeActionFor(false, dir, model.isCurrent(t))) {
                        com.musicverse.shared.library.SwipeAction.None -> Unit
                        com.musicverse.shared.library.SwipeAction.AddToQueue -> postRowNotice(model.addToQueue(t))
                        com.musicverse.shared.library.SwipeAction.ToggleLike -> scope.launch { postRowNotice(model.toggleLike(t)) }
                        com.musicverse.shared.library.SwipeAction.ToggleSelect -> Unit
                    }
                },
                onMenu = openTrackMenu,
            )
        }

    val catalogQuery = searchState.input.takeIf { searchState.kind == com.musicverse.shared.search.SearchInputKind.Search }
    val catalog = rememberCatalog(model, catalogQuery)
    val openCatalog: (com.musicverse.shared.search.CatalogKind, com.musicverse.shared.search.CatalogItem) -> Unit = { kind, item ->
        when (kind) {
            com.musicverse.shared.search.CatalogKind.Video ->
                model.playVideo(
                    track =
                        com.musicverse.shared.domain.track.Track(
                            id = com.musicverse.shared.domain.track.TrackId("ytv-${item.id}"),
                            title = item.title,
                            artistText = item.subtitle.substringBefore(" • "),
                            album = "",
                            durationSeconds = null,
                            coverUrl = item.cover,
                            externalUrl = "https://music.youtube.com/watch?v=${item.id}",
                            isrc = null,
                        ),
                    videoId = item.id,
                ) { tracks, index ->
                    actions.playTracks(tracks, index)
                    actions.openPlayer()
                }
            // Album punya halaman penuh sendiri (hero ala playlist), bukan ditempel di halaman Cari.
            com.musicverse.shared.search.CatalogKind.Album -> {
                model.hints.put(
                    SearchView.Album,
                    item.id,
                    com.musicverse.shared.search.BrowseHints.Hint(
                        name = item.title,
                        artist = item.subtitle.split(" \u2022 ").let { parts -> parts.getOrNull(1) ?: parts.firstOrNull() },
                        coverUrl = item.cover,
                    ),
                )
                albumFromResults = item.id
                actions.navigate(AppRoute.Search(SearchView.Album, item.id))
            }
            com.musicverse.shared.search.CatalogKind.Artist -> {
                text = item.title
                model.artists.setMode(SearchMode.Artist)
                model.artists.search(item.title)
            }
        }
    }
    // Mode pilih banyak di halaman album/playlist katalog (dipilih lewat trackIdentity supaya tahan muat ulang).
    var selecting by remember { mutableStateOf(false) }
    var pickedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectState =
        remember(selecting, pickedIds) {
            if (!selecting) {
                null
            } else {
                SearchSelect(
                    isSelected = { t -> com.musicverse.shared.domain.playlist.trackIdentity(t) in pickedIds },
                    toggle = { t ->
                        val id = com.musicverse.shared.domain.playlist.trackIdentity(t)
                        pickedIds = if (id in pickedIds) pickedIds - id else pickedIds + id
                    },
                )
            }
        }
    val env =
        remember(gutter, actions, playbackStatus, currentTrack, rowActions, selectState) {
            SearchEnv(
                gutter = gutter,
                currentKey = activeRowKey(currentTrack, playbackStatus == PlaybackStatus.Idle),
                activity = rowActivityOf(playbackStatus),
                navigate = actions.navigate,
                up = actions.up,
                playTracks = actions.playTracks,
                playTrackAt = actions.playTrackAt,
                showToast = { toast = it },
                rows = rowActions,
                select = selectState,
            )
        }

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    fun submit() {
        // Dicari (dari tombol keyboard maupun tombol di layar): lepas fokus dan tutup papan ketik seketika.
        focusManager.clearFocus()
        keyboardController?.hide()
        // Tautan bagikan MusicVerse (dulu pil "Impor dari tautan" di Pustaka): langsung ke pratinjau impor.
        val shareCode = com.musicverse.shared.share.parseShareLink(text)
        if (shareCode != null) {
            validation = null
            actions.navigate(AppRoute.ImportShare(shareCode))
            return
        }
        validation =
            when (val plan = model.submit(text, mode)) {
                is SubmitPlan.Empty ->
                    when (plan.mode) {
                        SearchMode.Artist -> emptyArtist
                        SearchMode.Podcast -> emptyPodcast
                        SearchMode.Track -> emptyTrack
                    }
                else -> null
            }
    }

    val surpriseToastFormat = stringResource(com.musicverse.app.R.string.home_surprise_toast, "\u0000")
    val surprise =
        com.musicverse.app.ui.home.rememberSurpriseLauncher(
            load = { model.surpriseMix() },
            onPlay = { mix ->
                env.playTracks(mix.tracks, 0)
                toast = surpriseToastFormat.replace("\u0000", mix.title)
            },
            onFailed = { toast = surpriseFailed },
            onBusyChange = { surprising = it },
        )

    val titles = rememberSearchBrowseTitles()

    val stuck by remember { androidx.compose.runtime.derivedStateOf { listState.firstVisibleItemIndex >= 1 } }
    // Tombol kembali untuk isi saat ini. SATU tombol saja: hidup di dalam stickyHeader kolom cari (hanya satu stickyHeader
    // yang bisa menempel di LazyColumn), jadi ia ikut menempel saat digulir tanpa ada salinan/duplikat.
    // Keluar dari daftar artis/podcast: kembali ke hasil cari sebelumnya bila ada, kalau tidak ke jelajah.
    val leaveList: () -> Unit = {
        validation = null
        model.artists.setMode(SearchMode.Track)
        if (searchState.opened) {
            text = catalogQuery.orEmpty()
            typedText = null
        } else {
            text = ""
            typedText = null
            model.reset()
        }
    }
    val backLabel = stringResource(R.string.search_back)
    val backSpec: Triple<String, String, () -> Unit>? =
        when (body) {
            SearchBody.ArtistResults ->
                if (artistState.selected == null) {
                    Triple("artist:list-back", backLabel, leaveList)
                } else if (artistState.album == null) {
                    Triple("artist:back", backLabel, model.artists::back)
                } else {
                    Triple("artist:back", stringResource(R.string.search_back_albums), model.artists::closeAlbum)
                }
            // Podcast: sama seperti Artis, tombol Kembali ikut menempel di stickyHeader kolom cari.
            SearchBody.PodcastResults ->
                if (podcastState.selected == null) {
                    Triple("podcast:list-back", backLabel, leaveList)
                } else {
                    Triple("podcast:back", backLabel, model.podcasts::back)
                }
            SearchBody.AllSongs ->
                Triple("all:back", stringResource(R.string.search_back_browse)) { env.up() }
            is SearchBody.Detail -> {
                val fromHome = body.view == SearchView.Playlist || body.view == SearchView.Album
                Triple("detail:back", stringResource(if (fromHome) R.string.search_back else R.string.search_back_browse)) {
                    env.up()
                }
            }
            else -> null
        }
    // Halaman artis/album/playlist/acara podcast = layar penuh: judul, kolom cari, dan filter disembunyikan, tersisa tombol Kembali.
    val pageKey: String? =
        when (body) {
            SearchBody.ArtistResults -> artistState.selected?.let { "artist:${it.id}:${artistState.album?.id}" }
            is SearchBody.Detail ->
                if (body.view == SearchView.Album || body.view == SearchView.Playlist) "detail:${body.id}" else null
            SearchBody.PodcastResults -> podcastState.selected?.let { "podcast:${it.id}" }
            else -> null
        }
    // Hasil cari lagu tanpa tombol Kembali di layar; tombol Kembali HP tetap membawa ke jelajah.
    androidx.activity.compose.BackHandler(enabled = body == SearchBody.TrackResults) {
        text = ""
        typedText = null
        model.reset()
    }
    // Tombol Kembali HP mundur satu langkah seperti tombol di layar (yang terakhir di bawah ini menang).
    androidx.activity.compose.BackHandler(enabled = backSpec != null) { backSpec?.third?.invoke() }
    androidx.activity.compose.BackHandler(enabled = selecting) {
        selecting = false
        pickedIds = emptySet()
    }
    // Keluar dari mode pilih setiap berpindah halaman.
    LaunchedEffect(pageKey) {
        selecting = false
        pickedIds = emptySet()
    }
    // Lagu yang sedang tampil di halaman album/playlist (bahan "Pilih semua" dan aksi massal).
    val pageTracks: List<com.musicverse.shared.domain.track.Track> =
        when (body) {
            is SearchBody.Detail -> (detailState as? com.musicverse.shared.search.BrowseDetailState.Ready)?.tracks.orEmpty()
            SearchBody.ArtistResults -> if (artistState.album != null) artistState.albumSongs else emptyList()
            else -> emptyList()
        }
    // Gulir sendiri per halaman: posisi di daftar hasil cari tetap saat kembali.
    val pageState = remember(pageKey) { androidx.compose.foundation.lazy.LazyListState() }
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = if (pageKey != null) pageState else listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    top = contentPadding.calculateTopPadding() + if (pageKey != null) 52.dp else 0.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp,
                ),
        ) {
            if (pageKey == null) {
            item(key = "title") { Box(mvItem()) {
                BasicText(
                    stringResource(R.string.search_title),
                    style = MvTheme.type.pageTitle.copy(color = MvTheme.colors.ink, fontSize = 24.sp, lineHeight = 32.sp),
                    modifier = Modifier.padding(horizontal = gutter).padding(top = 8.dp, bottom = 16.dp).semantics { heading() },
                )
             }}
            // Kolom cari menempel di tepi atas saat digulir; di sana ia melebar ke kiri dan kanan. Disentuh saat menempel = gulir mulus ke atas.
            stickyHeader(key = "input") {
              Column {
               Box {
                SearchInput(
                    value = text,
                    mode = mode,
                    loading = searchBusy,
                    validationError = null,
                    history = emptyList(),
                    onValueChange = { next ->
                        validation = null
                        if (next.trim().isEmpty()) {
                            // Dihapus sampai kosong: tidak mungkin ada hasil, jadi langsung kembali (legacy `handleReset`).
                            text = ""
                            typedText = null
                            model.artists.setMode(SearchMode.Track)
                            model.reset()
                        } else {
                            text = next
                            typedText = next
                        }
                    },
                    onSubmit = ::submit,
                    onModeChange = { model.artists.setMode(it) },
                    onPickRecent = {},
                    onFocusChange = { focused = it },
                    focusRequester = focusRequester,
                    onClearHistory = {},
                    gutter = gutter,
                    part = SearchInputPart.Field,
                    stuck = stuck,
                    onFieldTap = { if (stuck) scope.launch { listState.smoothScrollToTop() } },
                )
               }
               val pinned = backSpec
               if (pinned != null) {
                   // Selalu ada di bawah kolom cari; tombol yang sama ini yang menempel saat digulir (bukan salinan).
                   Box(Modifier.padding(start = gutter, top = 0.dp, bottom = 8.dp)) {
                       BackPill(text = pinned.second, onClick = pinned.third, pinned = true)
                   }
               }
              }
            }
            item(key = "input-rest") { Box(mvItem()) {
                SearchInput(
                    value = text,
                    mode = mode,
                    loading = searchBusy,
                    validationError = validation,
                    // Riwayat pencarian: Lagu (di jelajah) dan Podcast (riwayat sendiri) saat kolom kosong; mode Artis tidak menampilkannya.
                    history =
                        when {
                            body == SearchBody.Browse && mode == com.musicverse.shared.search.SearchMode.Track -> history
                            mode == com.musicverse.shared.search.SearchMode.Podcast && podcastState.selected == null -> podcastHistory
                            else -> emptyList()
                        },
                    onValueChange = {},
                    onSubmit = ::submit,
                    onModeChange = { model.artists.setMode(it) },
                    filters =
                        run {
                            val query =
                                when (mode) {
                                    SearchMode.Track -> catalogQuery.takeIf { body == SearchBody.TrackResults }
                                    SearchMode.Artist -> artistState.submitted
                                    SearchMode.Podcast -> podcastState.submitted
                                }?.takeIf { it.isNotBlank() }
                            query?.let {
                                @Composable {
                                    val selected =
                                        when (mode) {
                                            SearchMode.Track -> catalog.filter
                                            SearchMode.Artist -> ResultFilter.Artist
                                            SearchMode.Podcast -> ResultFilter.Podcast
                                        }
                                    CatalogChips(selected) { filter ->
                                        if (filter == ResultFilter.Podcast) {
                                            model.artists.setMode(SearchMode.Podcast)
                                            model.podcasts.search(query)
                                        } else {
                                            catalog.filter = filter
                                            if (mode != SearchMode.Track) {
                                                model.artists.setMode(SearchMode.Track)
                                                if (catalogQuery != query) model.submit(query, SearchMode.Track)
                                            }
                                        }
                                    }
                                }
                            }
                        },
                    onPickRecent = { picked ->
                        text = picked
                        validation = null
                        model.pickRecent(picked, mode)
                    },
                    onFocusChange = {},
                    focusRequester = focusRequester,
                    onClearHistory = {
                        scope.launch {
                            if (mode == com.musicverse.shared.search.SearchMode.Podcast) {
                                model.clearPodcastHistory()
                                podcastHistory = emptyList()
                            } else {
                                model.clearHistory()
                                history = emptyList()
                            }
                        }
                    },
                    modifier = Modifier.padding(bottom = 24.dp),
                    gutter = gutter,
                    part = SearchInputPart.Rest,
                )
             }}
            if (mode == SearchMode.Track && focused && liveSuggestions.isNotEmpty()) {
                item(key = "live-search-suggestions") {
                    Column(Modifier.padding(horizontal = gutter).padding(bottom = 16.dp)) {
                        MvSectionHeader("Saran pencarian")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(liveSuggestions, key = { it }) { suggestion ->
                                MvChip(
                                    suggestion,
                                    selected = false,
                                    onClick = {
                                        text = suggestion
                                        validation = null
                                        liveSuggestions = emptyList()
                                        model.submit(suggestion, SearchMode.Track)
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                    },
                                )
                            }
                        }
                    }
                }
            }
            }
            when (body) {
                SearchBody.ArtistResults ->
                    artistPanelItems(
                        state = artistState,
                        runner = model.artists,
                        env = env,
                        followed = followedArtists,
                        songFilter = artistSongFilter,
                        onSongFilterChange = { artistSongFilter = it },
                        onAddAlbumToLibrary = { id, title, tracks ->
                            scope.launch { saveNotice = model.addDetailAsPlaylist(id, title, tracks, asAlbum = true) }
                        },
                        isAlbumAdded = { id -> minePlaylists.any { it.sourceId == "detail:$id" } },
                        onSelect = { selecting = true },
                        onToggleFollow = { artist ->
                            model.follows.toggle(artist) { following ->
                                toast =
                                    followContext.getString(
                                        if (following) R.string.artist_follow_toast else R.string.artist_unfollow_toast,
                                        artist.name,
                                    )
                            }
                        },
                    )
                SearchBody.PodcastResults ->
                    podcastPanelItems(
                        state = podcastState,
                        runner = model.podcasts,
                        env = env,
                        onPlayEpisodes = { tracks, index -> model.playEpisodes(tracks, index, env.playTracks) },
                        onBack = model.podcasts::back,
                        page = podcastPage,
                        filter = podcastFilter,
                        onFilterChange = {
                            podcastFilter = it
                            podcastPage = 0
                        },
                        onPageChange = { next ->
                            podcastPage = next
                            scope.launch { (if (pageKey != null) pageState else listState).smoothScrollToTop() }
                        },
                        onSaveToPodcasts = { episodes ->
                            val show = podcastState.selected
                            if (show != null) {
                                sheets.chooseSave(
                                    episodes,
                                    onSaveDirect = { picker.saveAsPodcast(show.title, episodes, { postRowNotice(it.notice) }, show) },
                                    podcast = true,
                                )
                            }
                        },
                    )
                SearchBody.TrackResults -> {
                    if (catalogQuery == null || catalog.filter == ResultFilter.All || catalog.filter == ResultFilter.Music) {
                        trackResultsItems(
                        state = searchState,
                        env = env,
                        onRetry = model.search::retry,
                        availability = availabilityPanel,
                        playAllLocked = lockPlayback,
                        onAddAsPlaylist = {
                            val playlist = searchState.result
                            if (playlist != null) scope.launch { saveNotice = model.addAsPlaylist(playlist) }
                        },
                        addedAsPlaylist = searchState.result?.id?.let { id -> minePlaylists.any { it.sourceId == id } } == true,
                        // Ketuk ✓: hapus playlist ini dari library (Playlist saya).
                        onRemoveAsPlaylist = {
                            val id = searchState.result?.id
                            if (id != null) scope.launch { model.removeSourcePlaylist(id, minePlaylists)?.let { saveNotice = it } }
                        },
                        // true hanya bila benar-benar masuk antrean: kartu hasil memunculkan ✓ sebentar.
                        // Lagu hasil yang sedang diputar: tombol antrean disembunyikan (hindari duplikasi).
                        onAddToQueue =
                            if (currentTrack != null && searchState.result?.tracks?.firstOrNull()?.id == currentTrack.id) {
                                null
                            } else {
                                {
                            val track = searchState.result?.tracks?.firstOrNull()
                            if (track == null) {
                                false
                            } else {
                                val notice = model.addToQueue(track)
                                saveNotice = notice
                                (notice as? com.musicverse.shared.library.LibraryNotice.QueueResult)?.result in
                                    setOf(
                                        com.musicverse.shared.domain.player.QueueAddResult.Started,
                                        com.musicverse.shared.domain.player.QueueAddResult.Added,
                                        com.musicverse.shared.domain.player.QueueAddResult.Moved,
                                    )
                            }
                                }
                            },
                        // Lagu satuan: pilih playlist tujuan (yang sudah ada atau baru) lewat sheet, bukan membuat playlist "Hasil pencarian: ...".
                        onAddToPlaylist = {
                            val track = searchState.result?.tracks?.firstOrNull()
                            if (track != null) sheets.addTo(listOf(track))
                        },
                        // ✓ menetap selama lagu hasil ada di salah satu Playlist saya; ketuk ✓ = keluarkan dari playlist itu.
                        addedToPlaylist =
                            searchState.result?.tracks?.firstOrNull()?.let { t -> trackPlaylistIndex.namesOf(t).isNotEmpty() } == true,
                        onRemoveFromPlaylist = {
                            val track = searchState.result?.tracks?.firstOrNull()
                            if (track != null) scope.launch { model.removeFromPlaylist(track)?.let { saveNotice = it } }
                        },
                        onReload = { searchState.result?.url?.let(model::reload) },
                        // Memuat ulang = sedang memuat permintaan yang sama dengan hasil yang tampil (bukan pencarian baru).
                        reloading =
                            searchState.status == SearchStatus.Loading &&
                                searchState.result != null &&
                                searchState.result?.url == searchState.input,
                        filter = resultFilter,
                        onFilterChange = { resultFilter = it },
                        locked = { t -> lockPlayback && com.musicverse.shared.library.isTrackLocked(true, availability[t.id.value]) },
                    )
                    }
                    if (catalogQuery != null) catalogSections(catalog, gutter, openCatalog)
                }
                SearchBody.AllSongs -> {
                    allSongsItems(
                        allSongs, filter, { filter = it }, searchState.status == SearchStatus.Loading, env,
                        artistMatches = matches,
                        onOpenArtist = { artist ->
                            model.openArtist(artist)
                            actions.navigate(AppRoute.Search())
                        },
                    )
                }
                is SearchBody.Detail ->
                    browseDetailItems(
                        view = body.view,
                        title = detailTitle,
                        state = detailState,
                        env = env,
                        query = detailQuery,
                        onQueryChange = { detailQuery = it },
                        pinId = body.id,
                        onAddToLibrary =
                            (detailState as? com.musicverse.shared.search.BrowseDetailState.Ready)?.let { ready ->
                                { scope.launch { saveNotice = model.addDetailAsPlaylist(body.id, ready.title, ready.tracks, asAlbum = body.view == SearchView.Album) } }
                            },
                        addedToLibrary = minePlaylists.any { it.sourceId == "detail:${body.id}" },
                        onSelect = { selecting = true },
                        onOpenArtist = { artist ->
                            model.openArtist(artist)
                            actions.navigate(AppRoute.Search())
                        },
                    )
                SearchBody.Browse ->
                    browseItems(titles, env, features, model.hints, genres, surprising, surprise)
            }
            lyricHitItems(lyricHits, env)
        }
        if (pageKey != null && backSpec != null) {
            Box(Modifier.padding(start = gutter, top = contentPadding.calculateTopPadding() + 8.dp)) {
                BackPill(text = backSpec.second, onClick = backSpec.third, pinned = true)
            }
        }
        if (selecting && pageKey != null) {
            val chosen = pageTracks.filter { com.musicverse.shared.domain.playlist.trackIdentity(it) in pickedIds }
            val colors = com.musicverse.app.designsystem.MvTheme.colors
            androidx.compose.foundation.layout.Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(colors.bg)
                    .padding(horizontal = gutter)
                    .padding(top = 8.dp, bottom = contentPadding.calculateBottomPadding() + 8.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
            ) {
                com.musicverse.app.ui.library.SelectionBarRow {
                    androidx.compose.foundation.text.BasicText(
                        stringResource(R.string.selbar_count, chosen.size),
                        style = com.musicverse.app.designsystem.MvTheme.type.bodyMedium.copy(color = colors.ink),
                        modifier = Modifier.weight(1f),
                    )
                    com.musicverse.app.ui.library.SelectionTextAction(
                        stringResource(R.string.selbar_all),
                        onClick = { pickedIds = pageTracks.map { com.musicverse.shared.domain.playlist.trackIdentity(it) }.toSet() },
                    )
                    com.musicverse.app.ui.library.SelectionTextAction(
                        stringResource(R.string.selbar_done),
                        onClick = {
                            selecting = false
                            pickedIds = emptySet()
                        },
                        color = colors.accent,
                    )
                }
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    com.musicverse.app.designsystem.MvButton(
                        text = stringResource(R.string.search_add_playlist),
                        onClick = {
                            sheets.addTo(chosen) {
                                selecting = false
                                pickedIds = emptySet()
                            }
                        },
                        enabled = chosen.isNotEmpty(),
                        leadingIcon = SearchIcons.ListPlus,
                    )
                    com.musicverse.app.designsystem.MvButton(
                        text = stringResource(R.string.search_add_queue),
                        onClick = {
                            // Lagu yang sedang diputar dilewati (tidak diduplikasi); pesan diambil dari lagu terakhir yang diproses.
                            chosen.filterNot { it.id == currentTrack?.id }.map { model.addToQueue(it) }.lastOrNull()?.let(postRowNotice)
                        },
                        // Nonaktif bila semua pilihan hanya lagu yang sedang diputar.
                        enabled = chosen.any { it.id != currentTrack?.id },
                        variant = com.musicverse.app.designsystem.MvButtonVariant.Secondary,
                    )
                }
            }
        }
        MvTopNotice(toast, onDismiss = { toast = null }) { message -> MvToastPill(message) }
    }
}
