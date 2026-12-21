# Podcast: tempat sendiri di Pustaka (22 Nov 2026)

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji di perangkat: `./gradlew :androidApp:assembleDebug` dan `:shared:allTests`.

- **Chip baru "Podcasts"** di Pustaka, tepat di kanan "Artists & Albums" (area yang dilingkari). Membuka halaman `AppRoute.Podcasts` (`/podcasts`, induk = Pustaka, tab = Pustaka).
- **Podcast = playlist buatan yang ditandai.** Tanda disimpan di `kv` (`mv:podcastPlaylists:v1`, ikut Cadangan), tanpa migrasi skema.
  Playlist bertanda TIDAK tampil lagi di daftar "Playlist" Pustaka (dan jumlah "N playlist" ikut berkurang); isinya, pemutaran, ganti nama, hapus tidak berubah.
- **Memindahkan:** tahan lama kartu playlist > "Pindahkan ke Podcast". Di halaman Podcasts, tahan lama > "Kembalikan ke Playlist". Ada pesan singkat tanpa Urungkan.
  Playlist yang sudah ada (mis. "EASY PACE PODCAST") dipindah sekali secara manual; tidak ada tebakan otomatis dari nama.
- **Otomatis:** podcast yang BARU ditambah dari tab Podcasts akun YouTube Music langsung bertanda podcast (sinkron ulang tidak menandai lagi). Tab Podcasts Spotify masih dimatikan (lihat CATATAN-animasi-ikon-acak.md).
- "Lagu Disukai" tidak pernah bisa jadi podcast. Playlist yang dihapus meninggalkan id yatim di tanda; tak berbahaya (disaring terhadap playlist yang ada).
- Pulihkan cadangan memanggil `libraryModel.reloadPodcasts()`.

Berkas: baru `shared/library/PodcastPlaylists.kt` (+ `PodcastPlaylistsTest`), `ui/library/PodcastsScreen.kt`; diubah `AppRoute`, `RouteCodec`, `NavState`, `ShellLabels`, `AppRoot`,
`LibraryModel` (parameter baru `podcasts`), `LibraryScreen`, `PlaylistCardMenu`, `LibraryNotice` (+`PodcastMoved`), `RemoteLibraryModel` (`markPodcast`), `MusicVerseApp`, string EN + ID, `RouteCodecTest`.

## Menu lagu di dalam podcast: kata "episode"/"podcast" (22 Nov 2026)
Status: DITULIS, belum dikompilasi (sandbox tanpa Gradle).
- Menu `⋯` di detail playlist yang berstatus podcast (`isPodcastPlaylist` di `TrackMenu.kt`: ditandai di `podcastIds`, atau cadangan: semua isinya `ytpod:`) kini memakai teks khusus: "Simpan ke podcast saya", "Salin/Pindahkan ke podcast lain", "Pindahkan semua episode (N)", "Hapus dari podcast ini", catatan antrean + radio berkata "episode". Kunci string baru `menu_pod_*` (EN + ID).
- `MyPlaylistScreen` mengalirkan `picker.withPodcastIds` ke `rememberTrackMenu(..., podcastIds)`.
- Belum: sheet Salin/Pindah (`TransferContent`) masih menawarkan semua playlist dan memakai kata "lagu/playlist"; bilah pilih (`TrackSelectionBar`) juga.
- Lanjutan: sheet Salin/Pindah (`TransferContent`) dari podcast hanya menawarkan podcast lain (dari playlist biasa: hanya playlist biasa, podcast tak ikut), dengan teks "episode/podcast" (`transfer_pod_*`). Bilah pilih (`TrackSelectionBar(podcast = ...)`) memakai `selbar_pod_*`.

## Riwayat pencarian khusus Podcast (22 Nov 2026)
Status: DITULIS, belum dikompilasi/dijalankan.
- Mode Podcast di Cari kini punya chip "Pencarian terakhir" sendiri (kunci `kv` `mv:podcastSearchHistory:v1`, ikut Cadangan), terpisah dari riwayat lagu: tidak memengaruhi rekomendasi Beranda, dan "Hapus semua" di mode Podcast hanya menghapus riwayat podcast.
- Dicatat saat dikirim (tombol/keyboard) dan saat chip riwayat diketuk; ketikan otomatis (live search) tidak dicatat, sama seperti lagu. Chip tampil saat kolom kosong dan belum membuka satu acara.
- `SearchHistoryStore(store, key)`; `SearchModel.podcastHistory`; uji baru `podcastHistoryIsSeparateFromSongHistory`.
