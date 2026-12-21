# Jelajah: kolom cari menempel di atas, melebar ke kanan, disentuh = gulir mulus ke atas

- `SearchInput` dipecah (`SearchInputPart`): `Field` (kolom cari) jadi `stickyHeader(key = "input")` di SearchScreen; `Rest` (tombol kirim, chip Lagu/Artis,
  riwayat, galat) tetap item biasa (`input-rest`).
- Saat menempel (`listState.firstVisibleItemIndex >= 1`): jarak kanan menciut gutter -> 6 dp (melebar ke kanan, 280 ms), latar hampir pekat (94%),
  jarak atas 0 -> 8 dp.
- Sentuhan pada kolom saat menempel memanggil `listState.animateScrollToItem(0)` (sentuhan tidak ditelan, jadi kolom tetap fokus/keyboard terbuka).
- Belum dikompilasi/diuji di perangkat. Angka 6 dp bisa diganti di `stuckEnd` (0.dp = sampai tepi layar).

- Gulir ke atas (ketuk tab lagi / ketuk kolom cari yang menempel) kini lewat `smoothScrollToTop()` (designsystem/MvSmoothScroll.kt): satu gerak
  tween FastOutSlowIn 320-650 ms sesuai jarak, bukan `animateScrollToItem(0)` yang kasar kalau jauh. Dipakai di Beranda, Jelajah, Pustaka, Unduhan.

# Laci menu Beranda: tahan lalu geser (seperti bilah bawah)

- Tahan ~160 ms pada butir laci lalu geser: butir di bawah jari membesar 5% (pegas) + kapsul menyala + aksen, getar tipis tiap pindah butir; lepas di atas butir = buka butir itu.
- Geser sebelum tertahan = gulir biasa (laci bisa tergulir di layar kecil); ketuk biasa tetap jalan.
- Kode: `drawerScrubGesture` / `DrawerScrub` di ui/home/HomeHeader.kt. Belum dikompilasi/diuji di perangkat.

# Logo = pulang ke Beranda

- `MvLogoMark(onClick)`: logo di header HP (`MvMobileHeader.onHome`), laci menu Beranda, dan logo bilah samping (layar lebar) kini diketuk = ke Beranda
  (`nav.navigate(AppRoute.Home)`; di laci juga menutup laci). Belum dikompilasi/diuji di perangkat.

# Antrean: seret langsung dari pegangan, baris yang diseret di depan

- Pegangan 6 titik memakai `detectDragGestures` (bukan `...AfterLongPress`): sentuh lalu geser langsung menyeret, tanpa tahan dulu; getar tipis saat mulai.
- Baris yang diseret/baru dilepas diberi `zIndex(10f)` supaya tidak tergambar di belakang baris tetangga. Belum dikompilasi/diuji di perangkat.

# Banner Beranda berputar

- Pager banner memakai halaman maya (1.000.000, indeks asli = halaman % count): di slide terakhir geser manual ke kanan menyambung ke slide pertama
  (dan ke kiri dari slide pertama ke terakhir); gulir otomatis di slide terakhir ikut meluncur maju ke slide pertama, juga setelah disentuh
  (dulu berhenti). Titik pilih memilih salinan slide di putaran yang sama. Belum dikompilasi/diuji di perangkat.
