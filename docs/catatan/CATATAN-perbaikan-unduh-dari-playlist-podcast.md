# Unduh dari playlist podcast: tanpa tanya video + 100% lalu mengulang (23 Nov 2026)

Status: DITULIS, belum dikompilasi/diuji (tanpa Gradle). Uji: `./gradlew :shared:allTests :androidApp:assembleDebug`.

**Gejala:** unduh dari playlist podcast -> pertanyaan "unduh videonya juga?" tidak muncul, dan unduhan 100% lalu mulai 0% lagi terus.
Dari tab Cari normal.

**Akar masalah:** `copyForPlaylist` (UserPlaylistOps.kt) memberi tiap lagu yang masuk playlist id baru `<acak>-track`, jadi episode
kehilangan awalan `ytpod:`. Seluruh logika podcast di jalur unduh mengenali episode HANYA dari awalan itu:
1. `MusicVerseApp.podcastVideoIdOf` -> null -> `askVideo` tidak pernah dipanggil.
2. `DownloadJobRunner`: `free = id.startsWith("ytpod:")` -> false -> aturan LAGU (bitrate, durasi harus pas) menolak berkas SETELAH 100%,
   lalu diunduh ulang; batas khusus podcast (`REJECT_RETRY_MAX`) juga tidak berlaku.
3. `podcastPickFromId` (perbaikan sebelumnya) tak jalan, sumber jatuh ke tebakan judul, sehingga durasi makin sering meleset.

**Perubahan**
- Baru `domain/playlist/PodcastEpisodeRestore.kt`: `podcastEpisodeIdFromUrl`, `Track.asPodcastEpisode()`, `restorePodcastEpisodes()`.
  Id dipulihkan dari tautan (`youtube.com/watch?v=` -> `ytpod:<id>`, Apple `?i=` -> `ytpod:apple.<id>`).
- `MusicVerseApp.kt`: `restoreEpisodes()` dipanggil di awal `enqueueTrack` dan `enqueueTracks`. Hanya episode yang DIKENAL yang dipulihkan:
  identitasnya tercatat (`episodeIdentities`) atau ada di playlist yang ditandai podcast / Liked Podcasts. Lagu YouTube biasa tidak tersentuh.
- `SqlUserPlaylistRepository.kt`: `addTrack`/`addTracks` memanggil `rememberEpisodes` SEBELUM id diganti, jadi episode baru
  (termasuk hasil update otomatis) langsung dikenali.
- Tes baru: `PodcastEpisodeRestoreTest`.

**Perlu dicek di HP**
- Playlist podcast -> Unduh semua / menu episode -> Unduh: dialog "unduh videonya juga" muncul, persen naik sampai 100% sekali lalu selesai.
- Unduhan yang sudah macet/gagal di antrean lama: hapus lalu unduh lagi (id lama di antrean masih `...-track`).
- Episode `spotify-ep-...` yang belum ketemu padanannya tetap diperlakukan sebagai lagu (tak ada tautan YouTube/Apple untuk dipulihkan).

## Tambahan: episode di playlist podcast tak ketemu sumbernya saat DIPUTAR (akar sama)
Episode yang ditambah dari Cari ke playlist podcast dan belum pernah diputar di Cari: pemutar mencari sumber lewat pin (judul+acara) atau
`podcastPickFromId` (dari id `ytpod:`). Pin hanya ada kalau pernah diputar di Cari, dan id `ytpod:` sudah hilang -> jatuh ke tebakan judul -> gagal terus.
- `UserPlaylistOps.copyForPlaylist`: episode `ytpod:` TETAP memakai id-nya di playlist (aman: kunci DB = (playlist, posisi), episode kembar sudah dibuang).
- `Repositories.kt` + `SqlUserPlaylistRepository`: `restoreEpisodeIds(podcastPlaylistIds)` memulihkan id `ytpod:` dari tautan untuk playlist podcast LAMA.
- `MusicVerseApp.onCreate`: memanggilnya tiap peluncuran (idempoten) untuk semua playlist podcast + Liked Podcasts.
- Tes: `EpisodeKeepsIdInPlaylistTest`.
Perlu dicek: buka ulang aplikasi (migrasi jalan saat peluncuran), lalu putar episode yang belum pernah diputar dari playlist podcast.
Catatan: layar yang sedang terbuka saat migrasi jalan mungkin baru menampilkan data baru setelah dibuka ulang.

## Menu tahan-lama kartu Podcast (24 Nov 2026)
Belum dikompilasi. Tahan lama pada podcast di halaman Podcasts kini memakai menu yang sama dengan kartu playlist, kata "playlist" diganti "podcast",
dan tombol "Pindahkan kembali ke Playlist" dihapus. Isi: Buka podcast, Sematkan ke Speed dial, Ganti nama, Sematkan di atas, Salin/Pindahkan semua episode, Hapus podcast (dengan konfirmasi).
"Liked Podcasts" hanya: Buka, Salin, Pindahkan.
Berkas: `ui/library/PodcastsScreen.kt` (`PodcastMenu`, parameter baru `picker`), `PlaylistCardMenu.kt` (`MenuMode`, `Confirm`, `RenameField` jadi `internal`),
`AppRoot.kt` (mengoper `picker`), string baru `pcmenu_*` (EN + ID).

### Sheet salin/pindah dari podcast (24 Nov 2026)
Sheet pemilih tujuan sudah hanya menampilkan podcast lain bila asalnya podcast (`TransferContent`); yang masih berkata playlist/lagu kini jadi podcast/episode:
- Petunjuk baris: "Sudah ada di podcast ini", "N episode", "N episode · M sudah ada" (`sheet_pod_hint_*`, `PickerRows(podcast = ...)`).
- Notifikasi hasil: `LibraryNotice.Transferred.podcast` (default false) -> `notice_pod_transfer_*` (disalin/dipindahkan/semua sudah ada/penuh).
- `PlaylistPickerModel.transfer` menerima `podcast`. Cabang podcast di `AddToAutoContent` memakai petunjuk episode juga.

## Menu "..." halaman podcast + tombol Update podcast (24 Nov 2026)
Belum dikompilasi. Menu titik tiga di halaman podcast kini berisi: Ganti nama, Download all, **Update podcast**, Sematkan podcast, Hapus podcast
(kata "playlist" diganti "podcast", termasuk judul sheet dan konfirmasi hapus). Halaman playlist biasa tidak berubah.
- **Update podcast** (`PodcastAutoUpdater.updateOne`): cek episode baru acara itu dan taruh di PALING ATAS (terbaru di depan; urutan sumber terjaga).
  Podcast yang sudah diikuti memakai acaranya; podcast lama yang belum diikuti dicari lewat nama playlist (judul harus sama persis), lalu otomatis diikuti
  (jadi update otomatis tiap 6 jam juga ikut jalan). Hanya episode yang LEBIH BARU dari episode teratas di playlist yang ditambah; episode lama yang dulu dihapus tidak hidup kembali.
  Playlist berisi yang tak punya satu pun episode sama dengan acara hasil cari = dianggap salah acara, tidak ada yang ditambah.
- `updateAll` direfaktor memakai `applyFetched` yang sama. Hasil ditampilkan sebagai `LibraryNotice.PodcastUpdate` (`notice_podcast_*`).
- Berkas: `PodcastFollows.kt`, `LibraryNotice.kt`, `LibraryNoticeText.kt`, `MyPlaylistModel.kt` (`updatePodcast`), `MyPlaylistScreen.kt`, `MusicVerseApp.kt`, string `mypl_pod_*` + `notice_podcast_*` (EN + ID).
Perlu dicek di HP: buka podcast lama > ... > Update podcast; episode baru muncul paling atas.

## Kolom cari di halaman acara podcast dan halaman artis (Cari) (24 Nov 2026)
Belum dikompilasi.
- Halaman acara podcast: kolom "Cari episode" tepat di bawah tombol Save to Podcasts. Menyaring judul/nama acara episode; halaman (pager) dihitung dari hasil saringan dan kembali ke halaman 1 saat teks berubah.
- Halaman artis (tab Songs): kolom "Cari lagu" tepat di bawah Play all/Acak, di atas urutan Popular/A-Z.
- Antrean pemutaran TETAP seluruh daftar (entri membawa indeks aslinya, sama seperti "Semua lagu"), jadi memutar dari hasil saringan terus berlanjut ke lagu/episode berikutnya. Play all dan Save to Podcasts juga tetap untuk seluruh daftar.
- Teks kosong saat tak ada yang cocok: `search_podcast_no_match` / `search_no_match`. Teks kolom disimpan per acara/artis (`rememberSaveable`), hilang saat pindah acara/artis.
- Berkas: `PodcastPanelSection.kt`, `ArtistPanelSection.kt`, `SearchScreen.kt`, string `search_podcast_filter_hint`, `search_artist_filter_hint`, `search_podcast_no_match` (EN + ID).
