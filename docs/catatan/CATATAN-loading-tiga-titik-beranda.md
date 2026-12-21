# Loading Beranda: skeleton diganti tiga titik (15 Des 2026)
DITULIS, belum dikompilasi/dicoba di perangkat (sandbox tanpa Gradle). Uji di build release/preview.

## Masalah
Skeleton Beranda (terutama Speed dial) membuat lag parah. Penyebab: tiap `MvSkeleton` membuat `rememberInfiniteTransition` sendiri dan
menggambar `Brush.horizontalGradient` baru tiap frame. Speed dial saja 9 kotak, seluruh Beranda ~25 animasi tak berujung sekaligus.

## Perubahan
- BARU `designsystem/MvLoadingDots.kt`: `MvLoadingDots` (tiga titik aksen, membesar-mengecil bergelombang kiri ke kanan, 1,1 dtk, mengikuti
  indikator "mengetik" di rekaman) dan `MvLoadingDotsBlock` (titik di tengah baris dengan tinggi tetap). SATU animasi per indikator, nilainya
  hanya dibaca di tahap gambar. Kurangi-gerakan = tiga titik diam. TalkBack membaca "Memuat…" (`search_loading`).
- `ui/home/HomeScreen.kt`: `SpeedDialSkeleton` (120 dp) dan `HomeLoadingSkeleton` (240 dp) kini memakai titik; semua pemanggil tak berubah.
- `ui/home/HomeShelfSection.kt`: `ShelfSkeleton` memakai titik (200 dp untuk Feature/Magazine, 140 dp lainnya).

## Tidak disentuh
`MvSkeleton` / `MediaCardSkeleton` / `FeatureSkeleton` tetap ada dan dipakai layar lain (Cari, Artis, Podcast, Pustaka remote), yang masih
membuat satu animasi per kotak. Bila layar itu juga lag, langkah termurah: jadikan fase kilau satu `State` bersama (lewat CompositionLocal) alih-alih
satu transisi per kotak, atau pakai `MvLoadingDotsBlock` di sana juga.

## Perlu dicek di HP
Beranda saat pertama dibuka (loading penuh) dan saat Speed dial dimuat belakangan: titik berdenyut mulus, tinggi blok tak membuat daftar melompat jauh.
Tinggi 120/240/200/140 dp adalah tebakan, setel bila lompatannya terasa.
