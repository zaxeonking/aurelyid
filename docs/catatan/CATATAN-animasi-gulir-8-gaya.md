# Animasi gulir 8 gaya (referensi video "Scroll Styles")

BELUM dikompilasi / dicoba di HP (sandbox tanpa Gradle). Jalankan `./gradlew :androidApp:assembleDebug`, uji di build preview/release.

Berkas baru: `designsystem/MvScrollFx.kt`. Semua dihitung di fase gambar (graphicsLayer/drawBehind), mati bila "kurangi gerakan".
Elemen yang SUDAH terlihat saat halaman dibuka tampil penuh (tidak ada efek muncul saat buka halaman); efek hanya untuk isi yang masuk dari bawah karena digulir.

| # | Gaya | API | Dipasang di |
|---|------|-----|-------------|
| 1 | Fade up | `mvFadeUp()` | Beranda (blok umum), baris lagu di halaman playlist/album/artis remote |
| 2 | Parallax | `mvParallax({ listState.mvScrollPx() })` | Sampul hero halaman playlist/album/artis remote (sampul di bawah judul, memudar saat digulir) |
| 3 | Sticky | `mvStickyBar(progress, bg, line)` + `pinOnScroll` (sudah ada) | Tombol kembali menempel sudah ada di semua halaman; `mvStickyBar` tersedia, belum dipasang |
| 4 | Horizontal | `mvDriftX(direction)` | Rak (Shelf) di Beranda, arah silih berganti |
| 5 | Scale in | `mvScaleIn()` | Blok artis favorit di Beranda |
| 6 | Text reveal | `MvWordReveal(...)` | Tersedia, belum dipasang (belum ada teks panjang yang masuk dari bawah dan cocok) |
| 7 | Stagger | `mvStagger(index)` | Kartu "Sering kamu dengar" (kolom kedua menyusul) |
| 8 | Progress bar | `MvScrollProgressBar { state.mvProgress() }` | Halaman playlist/album/artis remote, Kebijakan/Syarat (Legal) |

File diubah: `RemotePlaylistDetail.kt`, `HomeScreen.kt`, `HomeSections.kt`, `LegalScreen.kt` (+ `MvScrollFx.kt` baru).
Hal yang perlu dicek di perangkat: tumpang tindih sampul vs judul saat parallax, performa Beranda (satu `onGloballyPositioned` per blok),
progress bar tidak menutup bilah status.
