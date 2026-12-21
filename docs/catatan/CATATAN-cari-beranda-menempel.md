# Beranda: kolom cari + filter menempel di atas, lalu melebar ke kanan

- `HomeHeader` dipecah (`HomeHeaderPart`): `Top` (avatar, sapaan, timer, lonceng) tetap item biasa yang tergulir; `Search` (kolom cari + tombol
  filter) jadi `stickyHeader(key = "search")` di HomeScreen sehingga ikut menempel di tepi atas area gulir saat digulir.
- Saat menempel (`listState.firstVisibleItemIndex >= 1`), dengan animasi 250-280 ms: tombol filter menciut ke lebar 0 sambil memudar,
  sehingga kolom cari melebar mengisi ruangnya ke KANAN; latar jadi hampir pekat (bg 94%) dan jarak atas/bawah merapat (16 -> 8 dp).
  Kembali ke atas = kebalikannya.
- Belum dikompilasi/diuji di perangkat. Perlu dicek: apakah posisi menempel pas di bawah status bar (bergantung `contentPadding` shell),
  dan apakah "melebar ke kanan" yang dimaksud = menyerap tombol filter (kalau mau sampai tepi layar, kurangi gutter kanan saat menempel).
