# Catatan: animasi ganti lagu di mini/penuh/lirik, Canvas tetap memutar di lirik, Canvas terbang mini <-> penuh (18 Des 2026)

Status: DITULIS, belum dikompilasi dan belum dicoba di perangkat (sandbox tanpa Gradle/SDK). Jalankan
`./gradlew :androidApp:assembleDebug`, lalu cek di HP.

## Yang diminta dan yang diubah

1. **Animasi sampul ganti lagu (geser berderet seperti di rekaman) di mini player, pemutar penuh, dan lirik**
   - `ui/player/CoverSwap.kt` (BARU): `CoverSwap` dipindah dari `FullPlayer.kt` jadi komponen bersama + `CoverSlide` (arah geser global).
   - Mini player: `miniPlayerCover` di `AppRoot.kt` dibungkus `CoverSwap`, jadi kartu mini, gelembung/disc ikut menggeser sampul.
   - Lirik: sampul 48 dp di baris judul lirik dan di `FullInfoRow` (lirik layar penuh) memakai `thumbCover` yang dibungkus `CoverSwap`.
   - Arah (maju dari kanan, mundur dari kiri) kini diset di `rememberShellPlayer` (`ShellPlayer.kt`): tombol Berikutnya/Sebelumnya di mini
     player, pemutar penuh, dan geser sampul semuanya searah. Sebelumnya hanya pemutar penuh yang tahu arah. Sebelumnya > 3 dtk
     hanya mengulang lagu, jadi tidak menandai mundur. Sebab lain (otomatis lanjut, pilih antrean) = maju.
   - Isi tiap kunci lagu kini diteruskan lewat state per kunci: isi yang berubah belakangan (Canvas baru ketemu) ikut memperbarui
     sampul yang sudah tampil, tanpa menyentuh sampul yang sedang keluar.

2. **Video/Canvas tetap memutar di lirik**
   - Dulu sampul besar (tempat Canvas) dilepas begitu lirik terbuka, dan sampul 48 dp hanya gambar diam. Sekarang `thumbCover`
     memuat `MovingCoverLayer` (video mode Video bila ada, selain itu Canvas), jadi klip terus berputar di thumbnail lirik, juga di lirik layar penuh.
   - Thumbnail memakai `videoBackdrop` (sampul diam polos) supaya pil Audio | Video tidak ikut tergambar di 48 dp.

3. **Animasi Canvas mini -> penuh (dan sebaliknya)**
   - Sebab: Canvas di pemutar penuh digelar sebagai lapisan lebar TERPISAH (`AnimatedCoverStage` di `FlagshipCover`) yang muncul
     lewat `fpItem` setelah sampul sampai, menunggu menetap 700 ms, dan dibuat dari awal. Yang terbang dari mini hanya gambar diam,
     jadi urutannya: Canvas (mini) -> gambar diam terbang -> Canvas muncul mendadak.
   - Sekarang Canvas ada DI DALAM kotak sampul yang terbang (`FlagshipCover` -> `CoverSwap` -> `MovingCoverLayer`): ia ikut terbang,
     mengecil/membesar bersama sampul, dan bergeser bersama sampulnya sendiri saat ganti lagu. Lagu yang sudah tampil saat pemutar
     dibuka memulai dekoder tanpa menunggu menetap (`openedWith`). Lagu baru dari ganti lagu tetap menunggu menetap.
   - Saat menutup, Canvas mini yang dibuat ulang langsung jalan (`miniCanvasInstant` di `AppRoot.kt`), bukan gambar diam 700 ms dulu.
   - Bingkai Canvas kini dipangkas persegi seperti sampul diamnya (dulu lebar layar x 56% tinggi): potongan tengah, jadi 9:16 sedikit
     lebih terpotong di kiri-kanan, tetapi tidak ada loncatan ukuran saat terbang.

4. **Bug Canvas lagu sebelumnya**: `rememberAnimatedCover` (`AnimatedCoverView.kt`) sempat mengembalikan Canvas lagu SEBELUMNYA selama satu
   frame setelah lagu berganti. Hasil sekarang dicap kunci lagunya dan dibuang bila bukan milik lagu sekarang.

## Perlu dicek di HP
- Arah dan rasa geser di mini player (kartu dan gelembung), terutama saat menekan Berikutnya berkali-kali cepat.
- Canvas saat buka/tutup pemutar: kedipan satu-dua frame saat dekoder mini diganti dekoder sampul terbang masih mungkin. Dekoder
  belum dibagi antar-tampilan (itu perlu refactor `CanvasVideoSession`); bila masih terasa, itu langkah berikutnya.
- Dua dekoder sebentar (~250 ms) saat pindah pemutar penuh <-> lirik.
- Mode Video (klip/podcast): jalurnya TIDAK diubah, kecuali thumbnail lirik yang kini menampilkan video bila ada.

## Susulan: kedip aksen saat pemutar penuh menutup jadi mini player (18 Des 2026)
Belum dikompilasi/dicoba di perangkat.

Gejala (rekaman): saat menutup, kotak morph tampil abu-abu/cokelat tua pucat, lalu kartu mini muncul lagi dengan warna sampul (cokelat
jingga) = aksen berkedip. Dua penyebab:
1. Kotak morph (`MvAppShell`) memakai `raised` abu-abu tema sebagai warna kartu, sedangkan kartu mini asli berwarna dari sampul. Begitu
   kartu asli disembunyikan (serah-terima, progres > 0,002) warna melompat.
2. `MvMiniPlayer` memulai `coverHex` dari null, jadi tiap kartu dibuat ulang ia mulai dari aksen tema lalu animasi 260 ms ke warna sampul.

Perbaikan:
- `PlayerSheetState.miniFill` (baru): kartu mini melapor warna latarnya (`MvMiniPlayer(onFill)` -> `MiniDock`); kotak morph memakainya sebagai
  warna awal + kilau putih/hitam yang sama dengan kartu + garis tepi putih 16% (bukan aksen tema). Dibersihkan saat MiniDock dilepas.
- `cachedCoverAccent(url)` (baru, `CoverAccentSync.kt`): warna awal kartu mini dibaca dari cache saat komposisi pertama; lagu belum di cache
  mempertahankan warna lagu sebelumnya sampai warna baru tiba (tidak lewat aksen tema).
Cek di HP: warna kotak morph tepat sama dengan kartu saat buka DAN tutup, termasuk lagu yang baru pertama diputar (belum ada cache).
