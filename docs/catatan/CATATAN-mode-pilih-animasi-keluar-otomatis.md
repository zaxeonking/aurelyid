# Mode pilih lagu di playlist: bilah beranimasi + keluar otomatis

- `MyPlaylistScreen`: item `selbar` kini selalu ada dan dibungkus `MvReveal(selection.active)` (memudar + tinggi membuka/menutup, daftar di bawahnya
  ikut turun/naik mulus; gerak dikurangi = langsung). Dulu `if (selection.active) item { ... }` sehingga muncul tiba-tiba.
- Pilihan terakhir dibatalkan (ketuk, geser, atau tombol "Batal pilih") -> `LaunchedEffect` memanggil `selection.exit()`. Tahan lama tetap masuk dengan 1 terpilih.
- `LibraryScreen` (kartu playlist): aturan keluar otomatis yang sama; bilahnya (stickyHeader) belum diberi animasi muncul.
- Belum dikompilasi/diuji di perangkat. Cek: tinggi bilah tidak melompat saat tahan lama pertama, dan teks "tidak ada yang dipilih" tidak sempat terlihat saat keluar.
