# Batas anti-kembar: lagu, playlist, artis, album, podcast (23 Nov 2026)

Status: DITULIS, belum dikompilasi/dites (sandbox tanpa Gradle). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.
Album dan podcast = playlist buatan yang ditandai (`mv:albumPlaylists:v1` / `mv:podcastPlaylists:v1`), jadi ikut aturan playlist.

1. LAGU (`domain/playlist/TrackDuplicate.kt`, `TrackDedupIndex`): sama bila `trackIdentity` sama, ATAU judul inti + artis utama
   (`songKey`) sama DAN kedua durasi diketahui, selisih <= 3 detik. Durasi tak diketahui = hanya identitas (tidak menebak);
   versi live/remix berdurasi jauh tetap lagu berbeda. Dipakai di: tambah satu/banyak, suka/batal suka (batal membuang SEMUA
   salinan), salin/pindah, backup (gabung ke playlist yang ada, dan buang kembar di dalam berkas, termasuk restore bersih).
   Jalur Spotify/YouTube Music/tautan/menu semua lewat fungsi `UserPlaylistOps`, jadi otomatis kena.
2. PLAYLIST (juga album & podcast): nama unik (`playlistNameKey`: huruf kecil, tanda baca dibuang) di `create`, `rename`, `restore`
   -> galat baru `StorageError.DuplicateName` ("Playlist dengan nama itu sudah ada"; string en + in). Sinkron akun
   (`RepositorySyncLocalStore.createPlaylist`) memakai playlist bernama sama bila ada (digabung). Backup: playlist berbeda id
   tapi nama sama digabung ke yang ada (dihitung di `skippedDuplicates`); aturan nama + 70% isi terhadap Koleksi tetap.
3. ARTIS: sudah satu per nama/id saat ikuti & gabung backup; kini `FollowedArtistStore.parse` juga membuang entri nama kembar
   (data restore bersih / data lama).
Tes: `TrackDuplicateTest` (baru), `PlaylistPersistenceTest` (+2: nama unik, lagu lintas layanan).
Pembaruan (2 celah ditutup): Koleksi kini juga satu nama = satu playlist (`SqlLibraryRepository.upsert`: id baru dengan nama sama -> `DuplicateName`; id sama tetap diperbarui; backup menolak Koleksi bernama sama dengan playlist mana pun yang ada). Restore bersih (`writeAll`) menggabung playlist buatan bernama sama di dalam berkas (lagu kembar dibuang, maks. 1.000) dan membuang Koleksi bernama kembar. Tes baru: `collectionRejectsNewPlaylistWithSameNameButUpdatesSameId`.

(Lama, kini tertutup) Belum: Koleksi (saved playlist) belum memakai nama unik; entri nama kembar di berkas restore bersih (`writeAll`) belum digabung (hanya lagunya yang dibersihkan).

## Unduhan: episode terunduh masuk bagian Podcast
Layar Unduhan mengenali episode lewat `Download.isPodcastEpisode(episodeIdentities)` (id `ytpod:` ATAU identitas ada di `UserPlaylistRepository.episodeIdentities()`), bukan hanya awalan id yang hilang setelah unduh. `DownloadsModel` memanggilnya tiap state berubah. Episode yang tidak pernah tercatat (tak pernah diputar/diantre/disukai lewat aplikasi ini) tetap tampil di "Single songs". Belum dikompilasi.
