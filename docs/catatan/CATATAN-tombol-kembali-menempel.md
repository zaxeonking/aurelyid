# Tombol kembali ikut menempel saat halaman digulir

Sebelumnya tombol kembali (pil "← Pengaturan", "← Jelajah", dst.) ikut tergulir keluar layar. Sekarang menempel di atas area gulir.

- Halaman `Column(verticalScroll)`: Equalizer, Pemutaran, Unduhan, Playlist, Cadangan, Pembaruan (lewat `SettingsHeader(scroll = ...)`),
  Hukum (`LegalScreen`), dan `RoutePlaceholder`. Tombol digeser sebesar gulir di fase gambar (`Modifier.pinOnScroll`,
  designsystem/MvPinned.kt) dan digambar di atas saudaranya; judul diberi geseran lawan (`unpinOnScroll`) agar tetap tergulir.
- Halaman `LazyColumn`: Jelajah (BrowseScreen), Playlist saya (MyPlaylistScreen), Riwayat (HistoryScreen), Semua lagu, Detail
  suasana/genre/playlist/album, dan Artis/Album (3 section Cari) memakai `stickyHeader` khusus tombol kembali. Jarak ke isi di bawahnya
  dipertahankan lewat padding bawah (20/16/4 dp). Tema: tombol kembali ikut masuk ke header pratinjau yang sudah menempel,
  muncul setelah kepala halaman tergulir keluar (satu LazyColumn hanya bisa punya satu header menempel).
- `BackPill(pinned = true)` memberi latar pekat (bg 92%) supaya isi yang lewat di belakangnya tidak tembus.
- Belum dikompilasi/diuji di perangkat. Perlu dicek: pil menutupi isi yang lewat di belakangnya (latar pekat cukup?), kedipan 1 frame
  saat gulir cepat di halaman Column, dan tinggi header pratinjau Tema saat tombol kembali muncul.
