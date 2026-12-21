# Liked Podcasts: hati di pemutar penuh untuk podcast (23 Nov 2026)

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji di perangkat:
`./gradlew :shared:allTests :androidApp:assembleDebug`.

## Perilaku
- Tombol hati di pemutar penuh (juga geser kiri baris, dan tombol Suka di notifikasi) pada **episode podcast** (id `ytpod:`)
  kini masuk **"Liked Podcasts"**, bukan "Liked Songs". Lagu biasa tetap ke "Liked Songs".
- "Liked Podcasts" = playlist bawaan kedua, `my-liked-podcasts`, mirip Liked Songs: **tidak bisa dihapus, diganti nama,
  disematkan, dipulihkan**, dan tidak ikut dipilih massal. Selalu ada (virtual bila belum tersimpan), urutan tepat setelah Liked Songs.
- Tampil di halaman **Podcasts** paling atas (terkunci; tahan lama hanya menawarkan "Buka", tanpa "Kembalikan ke Playlist").
  TIDAK tampil di daftar Playlist Pustaka, dan tidak dihitung di "N playlist".
- Toast baru: "Added to Liked Podcasts" / "Removed from Liked Podcasts" (ID: "Ditambahkan ke Podcast Disukai" / "Dihapus dari Podcast Disukai").
- Hati di pemutar menyala bila episode ada di Liked Songs ATAU Liked Podcasts.
- Episode yang SUDAH ada di Liked Podcasts dibatalkan di sana walau id-nya sudah berganti (mis. setelah diunduh, bukan `ytpod:` lagi).

## Teknis
- `domain/playlist/UserPlaylist.kt`: `LIKED_PODCASTS_ID/NAME`, `isBuiltInPlaylistId`, `isLikedPlaylistId`, `isPodcastEpisodeTrack`,
  `likedIdFor(track)`, `ensureLikedPodcasts`. `UserPlaylistOps`: rename/pin menolak keduanya.
- `SqlUserPlaylistRepository`: `playlists()` memasang Liked Podcasts virtual; `toggleLike` memilih tujuan lewat `likedIdFor`;
  rename/pin/delete/restore melindungi kedua bawaan. Antarmuka repositori TIDAK berubah (fake di tes tak perlu diubah).
- `PodcastPlaylistStore.read()` selalu menyertakan `my-liked-podcasts` (tidak ditulis ke `kv`), jadi semua kode yang
  memeriksa `podcastIds` (menu lagu, "Tambah ke podcast", Pustaka) otomatis memperlakukannya sebagai podcast.
- `podcastsOnly` menaruhnya paling atas; `withoutPodcasts` selalu menyembunyikannya; `arrangeUserPlaylists`: Liked Songs, Liked Podcasts, sematan, sisanya.
- Picker "Tambah ke playlist"/Salin/Pindah: Liked Podcasts hanya ditawarkan bila SEMUA lagu terpilih episode podcast.
- Backup, impor lama, impor sinkron Spotify/YouTube Music, "Segarkan", "Simpan sumber": semuanya memperlakukan kedua bawaan sebagai dilindungi.
- UI: `AppRoot` (hati penuh), `PlaybackService` (notifikasi), `SearchScreen` + `MyPlaylistScreen` (hati baris), `PodcastsScreen`, `PlaylistSheets` (ikon hati), `LibraryNoticeText`.

## Batasan yang sengaja
- (Sudah ditutup, lihat bagian "Menutup 2 celah" di bawah) episode terunduh dan like lama episode.
- Nama "Liked Podcasts" masih bahasa Inggris di kedua bahasa (sama seperti "Liked Songs" yang dipaksa baku).

## Tes baru/diubah
`UserPlaylistTest` (+3), `PodcastPlaylistsTest` (store sekarang selalu memuat id bawaan; +1), `LibraryArrangeTest` (+1),
`PlaylistPickerTest` (+1), `PlaylistPersistenceTest` (+3: selalu ada, routing hati, terkunci).

## Menutup 2 celah (episode terunduh + like lama)

Belum dikompilasi/diuji (build offline tidak jalan di sini). Dua celah sebelumnya:
1. Episode terunduh (id berganti jadi kunci `tt-…`, awalan `ytpod:` hilang) yang belum pernah disukai masuk Liked Songs.
2. Like lama episode tetap di Liked Songs, tidak dipindah.

Perbaikan (`SqlUserPlaylistRepository`): episode kini dikenali dari id `ytpod:` ATAU identitasnya (`trackIdentity`) ada di
`knownEpisodeIdentities()` = daftar catatan `mv2:podcastEpisodes:v1` (kv, maks. 3000) + episode berid `ytpod:` di
`play_log`/`recent_play` (query baru `selectEpisodePlays`) + isi Liked Podcasts.
- `markEpisodes(tracks)`: dipanggil `MusicVerseApp.enqueueTrack/enqueueTracks` SEBELUM id berganti; `toggleLike` juga mencatat.
- `toggleLike`: memindahkan like lama dulu, lalu tujuan = Liked Podcasts bila episode (atau sudah ada di sana), selain itu Liked Songs.
- `moveLikedEpisodes()`: episode di Liked Songs pindah ke Liked Podcasts (urutan terjaga, duplikat dibuang, aman diulang);
  dijalankan sekali tiap peluncuran (`MusicVerseApp.onCreate`) dan di awal tiap `toggleLike`.
- `isPodcastLike(track)`: dipakai `MyPlaylistModel`/`SearchModel` supaya teks toast ("Liked Podcasts" vs "Liked Songs") benar untuk episode terunduh.
Batas: episode terunduh yang TIDAK pernah diputar/diantre/disukai lewat aplikasi ini (mis. unduhan sangat lama) tidak bisa dikenali, tetap dianggap lagu.
Tes baru di `PlaylistPersistenceTest` (4 kasus).
