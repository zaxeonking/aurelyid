# Beranda / Speed dial tidak dimuat ulang saat kembali dari halaman lain

Status: Kotlin BELUM dikompilasi / dites di sini. Jalankan CI dan uji di perangkat.

## Penyebab
`HomeScreen` keluar dari komposisi saat pindah halaman, lalu `HomeModel.start()` dipanggil lagi saat kembali.
`start()` -> `HomeFeedRunner.start()` MENGOSONGKAN isi (`parts = Parts(...)`: Quick picks hilang) dan menghitung ulang
Quick picks (bahan petak Speed dial). Bila log putar berubah, cache Quick picks tidak cocok, jadi dihitung ulang lewat
jaringan, lalu petak Speed dial berganti isi/berkedip.

## Perbaikan
- `HomeFeedRunner`: `isFresh(maxAgeMs)` (true bila pemuatan penuh terakhir selesai kurang dari batas itu; pemuatan yang
  dibatalkan tidak dihitung) dan `loadedAt`.
- `HomeModel.start()`: bila `runner.isFresh(HOME_FRESH_MS = 10 menit)`, isi Beranda dibiarkan (tidak `runner.start`);
  hanya sematan Speed dial dipulihkan, deretan di-`ensure`, dan alur perpustakaan (Playlist favorit) tetap jalan.
  Lewat 10 menit, atau pemuatan sebelumnya belum selesai: muat ulang seperti biasa.

## Catatan
Konsekuensinya Quick picks tidak berganti selama 10 menit walau kamu memutar lagu baru; ubah `HOME_FRESH_MS` bila perlu.
Posisi gulir Beranda belum dipertahankan (`LazyListState` dibuat ulang tiap masuk) - tidak diubah di sini.

## Pembaruan berkala di belakang layar (tiap 2 menit)
- `HomeModel.ensureTicker()` (scope aplikasi, mulai pada `start()` pertama, jalan terus walau Beranda ditinggalkan):
  tiap 2 menit memanggil `HomeFeedRunner.refreshQuiet(inputs)` bila pemuatan penuh sudah selesai.
- `refreshQuiet`: menghitung ulang bahan lokal (Dengar lagi, Favorit terlupakan, Kejutan) dan mengecek Quick picks.
  Quick picks memakai cache bersidik jari: log putar tidak berubah = tanpa jaringan; berubah = dihitung ulang lewat jaringan.
  Tidak ada skeleton / penanda memuat; isi lama tidak dikosongkan; hasil hanya menggantikan bila benar-benar beda,
  jadi Speed dial berganti di tempat. Jaringan gagal = Quick picks lama dibiarkan (tidak diacak ulang).
  `epoch` mencegah hasil basi menimpa pemuatan penuh yang baru dimulai.
- Rekomendasi berbasis artis (radio per artis) dan deretan kurasi tidak ikut pembaruan senyap; itu tetap dimuat penuh
  setelah lebih dari 10 menit tidak ada pemuatan penuh.
