# Label "Sudah ada di <playlist>" di semua baris lagu

**Sebelumnya:** label (centang di depan judul + ikon daftar-musik + "Sudah ada di My Kisah") hanya ada di desain legacy; di
Compose belum ada di baris mana pun.

**Sekarang:** lagu yang sudah ada di salah satu Playlist saya menampilkan label itu di SEMUA layar yang memuat baris lagu:
hasil Cari, halaman artis (lagu populer / album), jelajah (mood, genre, playlist, album), Semua lagu, Beranda, Pustaka (baru
diputar), Riwayat, Rekap, Unduhan dan folder lokal.

## Cara kerja
- `shared/.../library/TrackPlaylistIndex.kt` (baru): `buildTrackPlaylistIndex(playlists)` memetakan `trackIdentity` -> nama
  playlist. Aturan "lagu sama" = `trackIdentity`, sama dengan sheet "Tambah ke playlist", jadi label dan penolakan duplikat
  selalu sepakat (ID Spotify bila ada, selain itu URL).
- "Lagu Disukai" TIDAK dihitung (sudah ada tombol hati). Untuk memasukkannya, hapus `p.id == LIKED_ID ||` di
  `buildTrackPlaylistIndex`.
- Urutan nama mengikuti Pustaka (sematan dulu). Satu playlist: "Sudah ada di A". Lebih dari satu: "Sudah ada di A +2 lainnya".
- `ui/LocalTrackPlaylists.kt` (baru): `CompositionLocal` + `rememberTrackPlaylistLabel(track)`. Dipasang sekali di `AppRoot`
  dari `userPlaylistRepository.playlists()`, dihitung ulang hanya saat playlist berubah (bukan per baris).
- `CompactTrackRow` (Cari, artis, album, jelajah, Beranda) membaca label sendiri dari track; `MvTrackRow` punya parameter
  `savedIn` yang diisi pemanggil berbasis lagu.
- Tampilan: `MvSavedMark` (CheckCircle aksen 16 dp di depan judul), `MvSavedInLine` (ListMusic 14 dp + teks aksen 12 sp),
  sampul 70% (sesuai inventaris desain §9.4). Ikon `CheckCircle`/`ListMusic` ditambah ke `MvIcons`.
- Aksesibilitas: label ikut dibacakan di deskripsi baris.

## Belum dilakukan / perlu diperiksa
- **Belum dikompilasi** (tidak ada Gradle/kotlinc di lingkungan ini). Jalankan `./gradlew :shared:allTests :androidApp:assembleDebug`.
- Tes baru: `TrackPlaylistIndexTest` (6 kasus).
- Detail "Playlist saya" sendiri tidak diberi label (semua barisnya otomatis ada di playlist itu).
