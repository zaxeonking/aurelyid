# Halaman album dibuat selevel playlist (BELUM di-build, BELUM dites di perangkat)

Masalah: header playlist (`MyPlaylistHero`), artis (`ArtistHero`) dan podcast (`PodcastHero`) sudah gaya baru, tapi album
masih `AlbumSleeve` lama (sampul persegi kecil di tengah).

## Diubah
- `ui/search/AlbumSleeve.kt`: isi ditulis ulang jadi hero ala playlist: sampul selebar layar memudar ke latar (pudar atas,
  blur progresif bawah di Android 12+, gelapkan bawah), judul + artis + "N lagu • durasi" di kiri bawah. Tanda tangan
  fungsi tetap, jadi dua pemanggil (`BrowseDetailSection.kt`, album di `ArtistPanelSection.kt`) tidak diubah.

## Tahap 2: tombol "Tambah ke playlist" di halaman album/playlist katalog
- `SearchModel.addDetailAsPlaylist` (memakai `saveSourcePlaylist`, `sourceId` = `detail:<id>`; `refreshSourceOf` menolak id non-Spotify, jadi "Segarkan dari Spotify" tidak terpengaruh).
- `BrowseDetailSection.kt`: parameter `onAddToLibrary` + `addedToLibrary` (label berubah jadi "Perbarui playlist"); `SearchScreen.kt` menyambungkannya.
- Album di dalam halaman artis juga punya tombol ini (`ArtistPanelSection.kt`: `onAddAlbumToLibrary`, `isAlbumAdded`; id album dipakai sebagai `detail:<id>`). Playlist yang tersimpan masuk ke daftar Playlist, belum ditandai sebagai Album (penanda ada di `LibraryModel`).

## Tahap 3: mode pilih banyak
- Tombol "Pilih lagu" di bawah Putar/Acak (halaman album/playlist katalog dan album dalam halaman artis). Ketuk atau tahan baris = pilih/batal (baris diberi warna aksen + centang; geser dan menu dimatikan selama memilih).
- Bilah bawah: "N dipilih", Pilih semua, Selesai, lalu "Tambah ke playlist" (`sheets.addTo`, keluar dari mode setelah berhasil) dan "Tambah ke antrean".
- Keluar otomatis saat pindah halaman. Salin/pindah/hapus tidak ada karena isi album katalog tidak bisa diubah.
- Berkas: `SearchComponents.kt` (`SearchSelect`, `SearchEnv.select`, `trackItems`), `BrowseDetailSection.kt` (`SelectModeButton`), `ArtistPanelSection.kt`, `SearchScreen.kt`.

## Tahap 4: simpan sebagai Album (tab Album di Artis & Album)
- Tombol di halaman album (Cari/Beranda dan dari halaman artis) berlabel "Simpan ke Album" / "Perbarui album"; playlist katalog tetap "Tambah ke playlist".
- Album tetap playlist buatan biasa; tanda `mv:albumPlaylists:v1` (ikut Cadangan/Pulihkan) hanya memindahkan letaknya ke tab Album dan menyembunyikannya dari daftar Playlist. Dikembalikan lewat menu album di tab Album.
- Aturan: HANYA playlist yang baru dibuat yang ditandai (`!existed`). Playlist milik pengguna yang namanya sama digabung lagunya tapi tidak dipindahkan; album yang sudah dikembalikan ke Playlist tidak ditandai ulang.
- Batas: maksimal 200 album (`MAX_ALBUM_IDS`, sisanya diam-diam dibuang saat dibaca); toast pertama kali kini berbunyi "Album “…” ditambahkan (N lagu)" (`PlaylistFromSource.album`, `notice_source_added_album`), pesan lain netral; album Spotify/YTM akun dan album katalog dianggap berbeda sumber, jadi nama sama = digabung.
- Berkas: `MusicVerseApp.kt` (`markAlbum`), `SearchModel.kt`, `SearchScreen.kt`, `BrowseDetailSection.kt`, `ArtistPanelSection.kt`, `strings.xml` (en + in).

## Sudah ada sebelumnya
- Geser lagu (kanan = antrean, kiri = suka) sudah berlaku di daftar lagu album lewat `env.rows`; tidak diubah.

## Uji
`./gradlew :androidApp:assembleDebug`; buka album dari Cari, Beranda, dan dari halaman artis; coba Pilih semua, tambah ke playlist, tambah ke antrean, dan pindah halaman saat memilih.
