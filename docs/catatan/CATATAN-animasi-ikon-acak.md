# Animasi ikon Acak (Shuffle)

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji di perangkat: `./gradlew :androidApp:assembleDebug`.

Berkas baru: `designsystem/MvShuffle.kt` (`MvShuffleGlyph`, `MvShuffleRoundAction`). Diubah: `ui/player/PlayerControls.kt`
(`MvToggleControl(animatedShuffle)`, dipakai `MvFullControls` dan `MvPlayerControls`), `ui/library/MyPlaylistScreen.kt`
(`ActionRow`), `AppRoot.kt` (`shuffleOn`).

- Pemutar penuh: ikon tanpa latar. ON = jalur digambar ulang searah panah (PathMeasure) dalam hijau aksen, kepala panah
  menyusul, cahaya tipis; OFF = urutan sebaliknya kembali ke warna `ink`. 300 ms, FastOutSlowIn. Kurangi gerak = langsung.
- Playlist: tombol bulat ukuran/letak sama; tekan 0,92 -> 1,0 (`mvPressScale`), riak melingkar dari pusat 350 ms, sapuan
  cahaya sepanjang jalur, warna putih -> hijau + cahaya radial lembut saat aktif.
- Status: HANYA `queueState.shuffle` pemutar (tanpa state baru). Pemutar penuh, tombol playlist, dan ikon sama-sama membacanya.
- Tidak ada animasi yang berjalan terus; ketukan beruntun memulai ulang animasi (Animatable dibatalkan otomatis).

## Perlu diketahui
Tombol Acak di playlist BUKAN toggle: ia memutar `tracks.shuffled()` (antrean sudah diacak) dan tidak menyalakan
`ToggleShuffle` pemutar. Logika itu tidak diubah, jadi tombol playlist hanya hijau bila acak pemutar memang menyala
(mis. dinyalakan dari pemutar penuh). Menyatukan keduanya = mengubah logika pemutaran (perlu keputusan pemilik).
Ikon Acak di pemutar melayang (`FloatingPlayerUi`) dan Pengaturan tidak diubah.

## Pembaruan: pemutar melayang dihapus (22 Nov 2026)
Fitur pemutar/lirik melayang dibuang seluruhnya: paket `overlay/` (Service, Ui, Launcher, OverlayPermission, OverlayPositions),
`ui/settings/FloatingPlayerSection.kt`, menu "Pemutar melayang" di sheet Suara pemutar penuh (`onOpenFloating`/`openFloating`),
sakelar di Pengaturan > Pemutaran, izin `SYSTEM_ALERT_WINDOW` + `FOREGROUND_SERVICE_SPECIAL_USE`, layanan di manifest,
dan string `overlay_*`/`*_floating_*` (EN + ID). Belum dikompilasi; cari sisa referensi dengan `grep -ri floatingplayer`.

## Daftar playlist remote selebar layar (22 Nov 2026)
`RemoteLibraryScreen`: baris playlist/album/artis Spotify & YouTube Music kini membentang sampai tepi layar (tanpa kartu berbingkai, sampul 64 dp); kepala, pesan, chip tab, dan teks status tetap memakai jarak 16 dp. Belum dikompilasi.

## Kartu pembaruan lebih mulus + lebih naik (22 Nov 2026)
`ui/update/UpdateBanner.kt`, belum dikompilasi/dijalankan. Jarak atas 8 dp -> `TOP_GAP` 0 dp (menempel bawah bar status; ubah konstanta bila terlalu mepet).
Mulus: pelebaran pil + tombol pakai pegas (bukan tween), tahap saling tumpang-tindih (tanpa jeda mati); blur animasi isi dibuang (diganti fade + naik tipis);
cincin cahaya memakai `drawWithCache` (shader tidak dibuat ulang tiap frame); kartu kini mengikuti jari saat ditarik ke atas dan memantul kembali bila tak cukup jauh.

## Artis Spotify: semua lagu + Ikuti + pilih playlist (22 Nov 2026)
Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji di perangkat.
- **Semua lagu artis** (sebelumnya hanya 10 lagu teratas): `SpotifyPartnerLibraryProvider.artistSongs` = lagu teratas + isi semua rilis
  (album/single/kompilasi). Berlapis: `queryArtistDiscographyAll` (op baru `PartnerOp.ARTIST_DISCOGRAPHY`, hash dibaca dari bundel web player,
  nama op + bentuk respons [?] belum diuji) -> diskografi ringkas di `queryArtistOverview` -> lagu teratas saja. Cadangan REST:
  `/artists/{id}/albums` + `albumTracks`. Penggabungan/anti-kembar/penyaring artis lain: `sync/remote/ArtistCatalog.kt` (+ `ArtistCatalogTest`).
  Batas aman: `MAX_ARTIST_RELEASES` = 120 rilis, berhenti setelah 3 rilis gagal beruntun.
- **Ikuti**: baris aksi halaman artis (Pustaka > Spotify/YouTube Music > Artis) kini punya tombol Ikuti/Mengikuti (`ArtistFollowButton`),
  memakai daftar "Ikuti artis" MusicVerse; id sama dengan "Ikuti semua artis" jadi tidak dobel.
- **Tambah ke Pustaka untuk artis** = membuka pemilih playlist (`PlaylistSheets.addTo`: playlist yang ada + formulir playlist baru di dalamnya),
  tidak lagi langsung membuat playlist baru. Artis tidak pernah "Sinkron ulang" dan tidak ikut "Tambah otomatis saat dibuka".
  Playlist/album/podcast tidak berubah. Satu playlist maks. 1.000 lagu: kelebihannya dilewati (pesan "dilewati" biasa).
- YouTube Music: tombol Ikuti + pemilih playlist ikut berlaku di tab Artis, tetapi sumber lagu artis YTM belum diubah (masih rak lagu di halaman artis).

## Tab Album & Podcast Spotify dihapus (22 Nov 2026)
`supportsAlbums`/`supportsPodcasts` = false di `SpotifyPartnerLibraryProvider` dan `SpotifyRestLibraryProvider`, jadi Pustaka > Spotify hanya menampilkan Playlist + Artis. YouTube Music tidak berubah. Kode muat album/podcast dibiarkan (album tetap dipakai internal untuk lagu artis).

## Spotify tidak putus tiap ~1 jam (22 Nov 2026)
Status: DITULIS, belum dikompilasi/dijalankan. Token web Spotify memang hanya hidup ~1 jam; yang menjaga sesi adalah cookie `sp_dc` di WebView
(penyegar tersembunyi memintanya token baru). Dua penyebab putus yang diperbaiki:
1. `WebLogin.wipeWebViewCookies()` memakai `removeAllCookies` pada jar WebView yang DIBAGI dengan YouTube Music: login/keluar layanan lain
   menghapus `sp_dc` Spotify -> begitu token habis, "Masuk lagi". Kini cookie `sp_dc`/`sp_key` disimpan lalu dipasang lagi (Max-Age 1 tahun)
   untuk layanan selain Spotify. Keluar dari Spotify tetap menghapus semuanya.
2. Layanan menjawab 401 padahal jam lokal menganggap token hidup -> langsung dianggap sesi mati. Kini `SpotifyTokenSource.rejected(token)` menandai
   token habis, token disegarkan diam-diam, permintaan diulang SEKALI (partner `query` + REST `getJson/postJson`). Hanya bila penyegaran gagal
   (cookie benar-benar mati) pengguna diminta masuk lagi. Tes: `SpotifyWebTokenTest` (2 tes baru).
Catatan: pengguna yang SUDAH kehilangan `sp_dc` harus Masuk lagi sekali; setelah itu tidak terhapus lagi oleh login layanan lain.

## Mode Video selebar layar + layar penuh + lirik satu baris (22 Nov 2026)
Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji di perangkat.
Berkas: `ui/player/VideoMode.kt` (baru; menggantikan `PodcastVideoCover.kt`), `ui/player/FullPlayer.kt`, `AppRoot.kt`, string EN + ID (`player_video_fullscreen[_exit]`).
- Status video diangkat jadi `VideoModeState` (`rememberVideoMode`): satu sumber untuk pil Audio|Video, panggung video, dan layar penuh. Logika pencarian video + ambil stream tidak berubah (podcast: id `ytpod:`; lagu biasa: klip resmi yang cocok, hanya bila "Sampul bergerak" menyala).
- Panggung video (Video dipilih, panel lirik besar tertutup): bingkai video selebar layar (menembus jarak samping 24 dp), rasio asli, tidak dipangkas. Latar = sampul diam diburamkan (Android 12+; di bawahnya hanya peredup) + peredup, menutup blok atas dari tepi atas layar (bawah bilah status) sampai bawah nama artis, memudar ke latar di dasarnya. Tepi atas/bawah bingkai dilunakkan (topeng DstIn, `feather`) supaya melebur ke latar buram.
- Baris lirik tunggal di bawah artis, di atas waktu: `MiniLyricStrip` + `Crossfade` 220 ms, sama dengan kartu mini (sumber `rememberMiniLyricLine`, hanya aktif saat mode Video).
- Bar seek + waktu turun: baris status ("Dijeda/Memuat") dilipat di mode Video.
- Layar penuh (tombol di kanan bawah bingkai, ikon jadi Minimize saat aktif): SAMA dengan layar penuh lirik, tetap di dalam pemutar. Header, kontrol, dan bar Berikutnya melipat (`fsP`), baris info jadi `FullInfoRow` (sampul kecil + tombol keluar), video + latar blur membesar di tempat. Tanpa putar lanskap, tanpa lapisan baru. Video TIDAK dipangkas; sisa ruang diisi latar blur. Kembali/tombol keluar = kembali ke tampilan biasa.
- Perlu diketahui: pada panggung video pil Audio|Video pindah ke dasar bingkai video.

## Halaman acara podcast dibuat mirip halaman artis (22 Nov 2026)
Belum dikompilasi. `ui/search/ArtistHero.kt`: latar hero dipisah jadi `HeroBackdrop` (dipakai artis + podcast), `PodcastHero` baru (sampul persegi membulat + cincin gradasi, judul besar, pembuat, pil jumlah episode, tombol Simpan ke Podcast bentuk kapsul). `PodcastPanelSection.kt`: `PodcastHeader` lama dibuang; "Putar semua" + Acak memakai `ArtistActions` (tombol besar gradasi + Acak bundar) lewat `podEnv` (video episode tetap dipasang). String baru `search_podcast_episode_count` (EN + ID).

## Menu tahan-lama episode podcast: kata "lagu/playlist" -> "episode/podcast" (22 Nov 2026)
Belum dikompilasi. `SearchTrackMenu.kt` (menu tahan-lama di mana pun), `HistoryScreen.kt`, `DownloadRowMenu.kt`, `PlayerTrackMenu.kt`: bila id trek berawalan `ytpod:` memakai string `menu_pod_*` / `menu_save_to_podcast` yang sudah ada (catatan tanpa antrean, hint Putar berikutnya, Simpan ke podcast saya, Radio dari episode ini).

## Video lebih mulus (22 Nov 2026)
Belum dikompilasi/diuji di perangkat. `ui/image/VideoCoverView.kt`: sinkron lembut (selisih >180 ms dikejar dengan kecepatan 1,06x/0,94x, tanpa seek; seek keras hanya bila >1,8 dtk dan paling cepat tiap 3 dtk, atau >8 dtk), polling 250 ms, `DefaultLoadControl` 15-50 dtk (mulai putar 1 dtk), timeout HTTP 10/15 dtk. `FullPlayer.kt`: posisi acuan video = `host.livePositionSeconds()` (bukan tick 250 ms). `VideoMode.kt`: saklar `FEATHER_VIDEO_EDGES` (topeng tepi video per-frame; matikan bila HP lemah masih patah).
Belum ditangani: pelambatan sisi server (URL googlevideo tanpa `ratebypass` sering dibatasi ke kecepatan ~1x) - butuh permintaan berpotongan (chunked) bila setelah ini masih macet di jaringan bagus.

## Penggabungan video-smooth ke project utama (22 Nov 2026)
Belum dikompilasi. Berkas `MusicVerse-video-smooth.zip` ditimpa ke project: `VideoCoverView.kt`, `FullPlayer.kt`, `VideoMode.kt` (baru). `PodcastVideoCover.kt` dihapus (digantikan `VideoMode.kt`). `AppRoot.kt` disambungkan: `rememberVideoMode` + `VideoModePill` di slot sampul, `video`/`videoBackdrop`/`videoLyric` diteruskan ke `MvFullPlayer`. String `player_video_fullscreen[_exit]` ditambah (EN + ID).

## Unduhan podcast mengulang setelah 100% (22 Nov 2026)
Belum dikompilasi/diuji. Penyebab: `checkDownloadedFile` memakai aturan lagu (bitrate wajar 88-336 kbps, durasi harus pas) untuk episode podcast; audio podcast berbitrate rendah ditolak setelah selesai, berkas dibuang, lalu putaran baru mengunduh ulang (maks. 5 putaran). Perbaikan: `DownloadJobRunner` mengirim `free = true` untuk id `ytpod:` sehingga hanya integritas berkas (ukuran, terpotong, selisih dengan durasi sumber) yang diperiksa. Bila masih mengulang, lihat pesan gagal di layar Unduhan.

## Unduh video podcast untuk offline (22 Nov 2026)
Belum dikompilasi/diuji. Setelah menekan Unduh pada SATU episode podcast (`ytpod:`), `MusicVerseApp.offerVideo` memeriksa apakah episode punya video (`session.videoStream`); bila ya, `AppRoot` menampilkan `MvConfirmDialog` "Unduh videonya juga?" (Unduh video / Audio saja). Audio tetap diunduh seperti biasa, tawaran ini terpisah. Unduh massal (Unduh semua) TIDAK menawarkan.
- `download/OfflineVideoStore.kt` (baru): berkas `<videoId>@<kunciUnduhan>@<lebar>x<tinggi>.mp4` di `<folder unduhan>/offline-video`, diunduh per potongan 4 MB (Range), diberi nama akhir hanya bila ukurannya lengkap. Kunci unduhan ada di nama karena id lagu unduhan berganti jadi kunci setelah selesai. Berjalan di `downloadScope` (berhenti bila proses aplikasi dimatikan; `.part` dibuang saat peluncuran berikutnya).
- Putar: `rememberVideoMode(offline, offlineVideoId)` memakai berkas lokal lebih dulu (tanpa internet); `VideoCoverLayer` memakai `DefaultDataSource` agar bisa membaca `file://`.
- Bersih-bersih: saat peluncuran, video yang kunci audionya sudah tidak ada dibuang (video < 1 hari dibiarkan, audionya mungkin masih antre).
- Belum ada: indikator kemajuan unduh video, tombol hapus video terpisah.

## Label "Sudah ada di ..." di halaman playlist sync Spotify / YouTube Music (22 Nov 2026)
Belum dikompilasi. `ui/library/RemotePlaylistDetail.kt` (`RemoteTrackLine`) belum memakai label sama sekali (hanya tab Lagu di `RemoteLibraryScreen` yang sudah). Sekarang baris lagu di detail playlist akun memakai `rememberSavedAnywhereLabel`: centang + "Sudah ada di <playlist>" + sampul 70%. Sumbernya Playlist saya, Koleksi, Lagu Disukai, Unduhan; pencocokan lewat ID/tautan, cadangannya judul + artis pertama (lagu yang disimpan dari halaman artis/album berasal dari katalog Deezer, ID-nya beda).

## Video podcast diunduh BARENG audio, persen digabung, disimpan bersamaan (22 Nov 2026)
Belum dikompilasi/diuji (menggantikan alur "tawaran sesudah antre" di catatan sebelumnya).
- Urutan: Unduh pada episode -> cek video ada (maks. 12 dtk; yang belum sempat dicek tetap ditawari) -> dialog -> baru diantre. Pilihan "video" disimpan per kunci unduhan (`offline-video/wanted.txt`), jadi pekerjaan yang sama mengunduh video.
- `DownloadJobRunner` (shared): port baru `VideoCompanionPort`; audio dan video diunduh BERSAMAAN (`coroutineScope` + `async`). Persen = (byte audio + byte video) / (total audio + total video) lewat `CombinedProgress`; tidak ada laporan sampai ukuran video diketahui supaya persen tidak melompat turun.
- Penyimpanan bersamaan: video hanya jadi `.stage` (lengkap tapi belum tersimpan); `commit` (ganti nama jadi `.mp4`) dipanggil tepat setelah audio difinalkan. Putaran ulang audio memakai `.stage` yang sudah ada (video tidak diunduh dua kali). Lagu gagal total = `.stage` dibuang.
- Video gagal/tidak tersedia: audio tetap disimpan sendiri (toast "Video gagal diunduh" untuk gagal). Ubah di `DownloadJobRunner` bila ingin audio ikut gagal.
- "Unduh semua"/"Unduh yang baru": satu dialog untuk semua episode podcast yang punya video (jumlahnya ditampilkan); episode tanpa video tetap audio saja.
- Episode yang audionya SUDAH terunduh: tombol Unduh lagi = hanya video (`downloadAlone`).
- Belum ada tes baru untuk jalur video di `DownloadJobRunnerTest`.

## Label "Sudah ada di ..." disamakan di semua daftar lagu (22 Nov 2026)
Belum dikompilasi. Hasil audit: baris lagu hasil Cari, halaman artis (populer + lagu album), jelajah, episode podcast, dan Semua lagu semuanya lewat `trackItems` -> `CompactTrackRow`, jadi sudah mendapat label; yang kurang adalah SUMBER indeksnya (`CompactTrackRow` hanya membaca Playlist saya + Koleksi, sedangkan halaman sync juga menghitung Lagu Disukai + Unduhan). Sekarang `CompactTrackRow` memakai `rememberSavedAnywhereLabel` (Playlist saya, Koleksi, Lagu Disukai, Unduhan) sama dengan halaman sync. `TrackMediaCard` (kartu lagu Beranda) mendapat lencana centang di pojok sampul + deskripsi TalkBack.
Sengaja TIDAK diubah: Unduhan/Riwayat/Rekap/Pustaka tetap hanya Playlist saya + Koleksi (di Unduhan, label "Sudah ada di Unduhan" pada tiap baris tidak berguna); detail "Playlist saya" sendiri tanpa label. Baris artis/album/acara podcast (bukan lagu) juga tidak berlabel.

## Tambah otomatis saat dibuka DIHAPUS (23 Nov 2026)
Membuka playlist/artis/album (Pustaka remote maupun hasil Cari lewat tautan) tidak pernah lagi menambahkannya ke MusicVerse. Menambah hanya
lewat tombol "Tambah ke Pustaka" / pemilih playlist yang diketuk pengguna sendiri. Belum dikompilasi.
Diubah: `RemoteLibraryModel` (blok auto-add + param `autoAddEnabled`/`markAutoChecked`), `MusicVerseApp.kt`, `SearchScreen` (LaunchedEffect
`autoAddKey`), `SearchModel.autoAddIfEnabled`, `PlaylistSettingsScreen/Model` (sakelar), string `settings_playlist_auto_add*`.
`PlaylistPrefs.autoAddOpened`, `RemoteAutoCheckStore`, `canAutoAdd`, `SearchState.autoAddKey` dibiarkan (tidak dipakai; tes shared tetap lulus).

## Impor lewat tautan Apple Music + YouTube Music (23 Nov 2026)
Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji di perangkat dan `./gradlew :shared:allTests`.
Tempel tautan di kolom Cari (sama seperti tautan playlist Spotify). Jenis yang didukung, TANPA login:
- **Apple Music**: playlist (`pl.xxx`), album, artis (lagu teratas, maks. 200), lagu (`/song/..` atau `/album/..?i=`). Lewat katalog
  `amp-api.music.apple.com` dengan token pemutar web (`AppleTokenProvider`, dipakai bersama sampul bergerak). Jalur tidak resmi.
- **YouTube Music / YouTube**: `playlist?list=`, `watch?v=&list=` (playlist) atau `watch?v=`/`youtu.be` (satu lagu), `browse/MPRE..` (album),
  `browse/VL..`, `channel/UC..` (artis; rak "Songs" lewat "lihat semua" bila ada, selain itu lagu di halaman artis). `youtubei` anonim,
  parser dipakai ulang dari `YoutubeMusicLibraryProvider` ([?] belum diuji terhadap respons langsung).
- Ditolak dengan pesan jelas: playlist pribadi/"Disukai"(LM)/"Tonton nanti"(WL)/campuran otomatis (RD..) dan halaman lain.
- Berkas baru: `domain/track/MusicLinks.kt`, `data/remote/AppleMusicLinkApi.kt`, `sync/remote/YoutubeMusicLinkApi.kt`, tes `MusicLinksTest`,
  `AppleMusicLinkParseTest`. Diubah: `ImportInput`, `SearchRunner` (`fetchLink`), `SearchSource`, `SearchFailures`, `StoredLibrary` +
  `SavedPlaylistRules` (id = kunci tautan `apple:playlist:pl.x` / `ytm:album:MPRE..`), `MusicVerseApp` (`appleTokens` bersama), string petunjuk EN+ID.
- Playlist hasil impor TIDAK pernah ditambah otomatis (tetap lewat tombol Tambah). Tidak ada "Segarkan dari Spotify" untuk sumber ini
  (`refreshSourceOf` menolak ID non-Spotify). Pesan baru: `link_unavailable`.

## Frame drop di semua halaman: blur kaca mini player dimatikan (26 Nov 2026)
Belum dikompilasi/diuji di perangkat. `designsystem/MvBackdrop.kt`: konstanta baru `LIVE_BACKDROP_BLUR = false`; `supportsBlur` kini bergantung padanya,
dan `mvBackdropSource` menggambar halaman langsung (tanpa `GraphicsLayer.record`) saat blur mati. Sebelumnya tiap frame gulir halaman direkam ulang
+ digambar ulang ke layer blur 28 dp di belakang kartu mini player. Kartu mini kini memakai latar nyaris pekat (alpha 0,93). Set `true` untuk mengembalikan.
Bila masih patah: curiga berikutnya `MyPlaylistScreen.kt:811` (`.blur(36.dp)`), crossfade 500 ms tiap sampul (`CoverImage`), dan cahaya latar `mvGlow` layar penuh.

## Sheet + scrim memakai pegas (26 Nov 2026)
Belum dikompilasi/diuji di perangkat. `designsystem/MvOverlayHost.kt`: sheet masuk/keluar = `spring` tanpa pantulan (`StiffnessMediumLow` / `StiffnessMedium`, `visibilityThreshold = IntOffset.VisibilityThreshold`), scrim = `spring(StiffnessMedium)`, menggantikan tween 320/220 ms (sheet) dan 160/140 ms (scrim). Mode kurangi gerak (`motion.reduce`) tetap memakai tween lama. Umpan balik tekan tombol pemutar sudah ada (`mvPressScale`), tidak diubah.

## Navbar: kurangi kerja per frame (26 Nov 2026)
Belum dikompilasi/diuji di perangkat. `shell/MvBottomNav.kt`:
- Dekorasi statis bar (bayangan berlapis, garis cahaya, pendar) diisolasi di `graphicsLayer {}` sendiri. Sebelumnya `drawBehind` yang sama membaca `sim.lift`, sehingga puluhan clipPath + alokasi Path direkam ulang tiap frame selama lensa bergerak. Kilau tepi bar dipindah ke node `drawWithContent` murah di luar layer itu.
- Bayangan lensa digambar sekali di layer sendiri; yang berubah per frame hanya alpha (`press`, `CompositingStrategy.ModulateAlpha`).
- `Brush` kilau tepi dan daftar bayangan lensa di-`remember`.
Belum disentuh: `rotateRainbowRim` masih membuat sweepGradient + list tiap frame selama lensa terangkat, dan label tab masih membaca `proximity` di fase layout. Kandidat berikutnya bila masih patah-patah.

## Drawer menu HP: buka tidak patah + sorotan mulus (26 Nov 2026)
Belum dikompilasi/diuji di perangkat. `ui/home/HomeHeader.kt` (`HomeMenuDrawer`):
- Buka/tutup tidak lagi lewat `AnimatedVisibility`. Progres `Animatable` sendiri; isi laci sudah tersusun (di luar layar) sebelum animasi mulai (1 frame), jadi komposisi berat Dialog + daftar + kartu akun tidak memakan frame pertama animasi. Panel digeser via `graphicsLayer.translationX` (termasuk seret-tutup), scrim digambar langsung di `drawBehind` (tanpa layer alpha layar penuh).
- Kapsul sorotan: posisi lewat `graphicsLayer.translationX/Y` (float, sub-piksel), bukan `place(x.toInt(), y.toInt())`. Lebar/tinggi tidak lagi dianimasikan (butir seragam), jadi tidak ada ukur ulang + rekam ulang permukaan/tepi tiap frame.

## Solid vs Kaca dibedakan (26 Nov 2026)
Belum dikompilasi/diuji di perangkat. Sebelumnya Solid dan Kaca sama-sama memakai `mvGlassFinish` (kilau atas + tepi bergradasi), jadi bedanya hanya alpha latar. Sekarang gaya Solid = matte: `mvSurface` (cabang Solid) dan `mvGlassFinish` (tombol di `MvButtons.kt`, saat `c.surface == Solid`) memakai `mvMatteFinish` (`MvLiquidGlass.kt`): latar pekat + satu garis tepi tipis rata (veil 7% gelap / 9% terang), tanpa kilau. Kaca dan Garis tidak berubah.

## Antrean cuma tampil 16 dari 79 (26 Nov 2026)
Belum dikompilasi/diuji di perangkat. `ui/player/QueuePanel.kt` (`UpcomingList`): baris terakhir yang tampil bernomor 16 = posisi ke-14 = `FIRST_PAINT_ROWS`, artinya jendela baris macet di nilai awal (baris sesudahnya Spacer kosong, tetap bisa digulir). Jendela kini tidak pernah lebih kecil dari tinggi layar (`screenHeightDp`), memakai perkiraan tinggi baris 64 dp bila `rowHeight` belum terukur, dan derivedState-nya di-`remember` dengan kunci `window` supaya tidak menangkap lambda basi. Bila masih terjadi, penyebab sebenarnya ada di `viewHeight`/`headerHeight`/`rowHeight` yang tidak terbarui; cek nilainya saat bug muncul.

## Spanduk koneksi seperti Spotify (26 Nov 2026)
Belum dikompilasi/diuji di perangkat. Berkas baru `shell/MvConnectionBanner.kt`: `rememberConnectionState(loading)` (ConnectivityManager `registerDefaultNetworkCallback`; Offline = tanpa jaringan atau tidak tervalidasi internet, bertahan > 1,5 dtk; Weak = jaringan ada tetapi `player.isLoading` terus > 7 dtk; gagal baca = online/fail-open) dan `MvConnectionBanner`. Dipasang di `MvAppShell` (layout HP) paling atas kolom dok/nav, disusun hanya saat perlu. String baru `net_offline`/`net_weak` (en + in). Layout Sidebar (tablet) belum diberi spanduk.

## Pengukur kecepatan unduh + penyangga adaptif (26 Nov 2026)
Belum dikompilasi/diuji di perangkat. Meniru `PlaybackBandwidthMeter` Metrolist.
- Baru `shared/.../player/proxy/PlaybackBandwidthMeter.kt`: jendela geser (byte, waktu) dari tiap bacaan sumber; `estimateBps()`, `isWeak()` (< 100 kbps), `isCautious()` (< 400 kbps). Tanpa kunci (penaksir yang dihaluskan).
- `ProxyPump.drain`: mencatat bacaan `body.read` saja (bukan menunggu `channel.send`), jadi angkanya kapasitas jaringan.
- `Media3PlaybackEngine.buildPlayer`: bila `isCautious()` penyangga 60/240 dtk, mulai 4 dtk, lanjut setelah macet 12 dtk (normal tetap 30/180/1,5/4). Berlaku per pemain baru (tiap lagu).
- `MvConnectionBanner`: "Koneksi lemah" juga muncul bila `isWeak()` 3 dtk berturut-turut.
Catatan: server yang mem-pace unduhan mendekati bitrate bisa membuat angka rendah; ambang 100 kbps sengaja jauh di bawah bitrate audio. Penyangga TIDAK berubah di tengah lagu (butuh LoadControl khusus; ditunda karena API media3 sulit diverifikasi tanpa build).

## Crash "Padding must be non-negative" saat menutup pill Lyrics source (20 Des 2026)
Belum dikompilasi/diuji. `LyricsPanel.kt`: `reserve` (`animateDpAsState`, pegas damping 0,9 = membal) turun dari `SOURCE_PILL_RESERVE` ke 0 dan sempat melewati 0 ke nilai negatif; `padding(top = reserve)` lalu melempar IllegalArgumentException di thread utama. Kini `reserve.coerceAtLeast(0.dp)`. Bukan dari perubahan morph Together. Uji: pemutar penuh > lirik > titik tiga > Lyrics source > Close, ulang cepat.
