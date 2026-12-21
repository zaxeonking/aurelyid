# Jelajah/Cari: tombol kembali menempel DI BAWAH kolom cari (dengan jarak)

Masalah: SearchScreen punya dua `stickyHeader` (kolom cari + tombol kembali) dalam satu LazyColumn; Compose hanya menempelkan satu,
jadi saat digulir kolom cari didorong keluar oleh tombol kembali (atau sebaliknya).

- Tombol kembali di `ArtistPanelSection` (artist:back), `AllSongsSection` (all:back), `BrowseDetailSection` (detail:back) kini `item` biasa (ikut tergulir).
- `SearchScreen`: header menempel "input" berisi kolom cari + salinan tombol kembali (`BackPill(pinned = true)`) yang muncul saat tombol aslinya
  tergulir sampai ke bawah kolom cari (`pinnedBack`, posisi sama = tanpa lompatan). Tombol/teks dan aksi diambil dari `backSpec` sesuai isi
  (artis/album, semua lagu, detail suasana/genre/playlist/album).
- Jarak kolom cari -> tombol kembali: 8 dp (padding bawah kolom) + 4 dp = 12 dp. Ubah di `Modifier.padding(start = gutter, top = 4.dp, ...)` dan `backGapPx`.
- Halaman lain (Pengaturan, Riwayat, Playlist saya, Rekap, Jelajah pustaka/BrowseScreen) tidak punya kolom cari menempel, jadi tidak diubah (sudah menempel).
- Belum dikompilasi/diuji di perangkat. Perlu dicek: posisi tombol salinan pas menimpa tombol asli, dan header tidak berkedip saat gulir cepat.
