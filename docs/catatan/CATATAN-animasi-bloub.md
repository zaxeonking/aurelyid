# Animasi Bloub (maskot dari video siklus bloub)

Status: DITULIS, belum dikompilasi/dijalankan (sandbox tanpa Gradle). Uji di perangkat: `./gradlew :androidApp:assembleDebug`.

Berkas baru: `designsystem/Bloub.kt` (`Bloub(mood, size, body, eye)`, `BloubMood` = Idle / Alert / Notify / Morph).
Murni `Canvas` (tanpa video/Lottie), satu animasi tak berujung per instans, dibaca hanya di fase gambar. Kurangi gerak = pose diam.

Dipasang di:
- `MvLoadingDots`: tiga titik tinta, satu aktif bergerak kiri-kanan (ukuran/penempatan sama dengan sebelumnya, 11 pemanggil tidak berubah).
- `MvEmptyState`: Bloub berkedip menggantikan ikon (galat = tanda seru). Parameter `icon` dipertahankan tapi tidak dipakai.
- `ErrorBoundary`: tanda seru di atas pesan. `MvConnectionBanner`: tanda seru (offline) / awan (koneksi lemah), 20 dp.
- `MvNoticePill` (dipakai `MvToastPill` + `NoticeBar`): Bloub putih bertitik biru di depan teks.
- `HelloPage`: maskot utama (`MascotHero`) TETAP dipakai; Bloub kecil (Idle, berkedip + mengambang) ditaruh di pojok kanan atas, ruang kosong di samping kepala maskot. (Versi awal sempat mengganti maskot dengan Bloub Morph; dibatalkan.)

Sengaja TIDAK diubah: logo splash (batang aksen diatur `SplashSpec`/jam splash, bagian identitas merek) dan `MvSpinner` (terlalu kecil, 16-24 dp).
Catatan: bentuk dan gerak digambar ulang dari tangkapan video, jadi bukan salinan piksel; atur angka di `Bloub.kt` (CLOUD, eyes, periodMs) bila ingin lebih mirip.

## Pembuka splash: Bloub ala lampu Pixar (18 Des 2026)
Belum dikompilasi/diuji di perangkat. Berkas baru `splash/SplashBloub.kt` (`BloubIntro.draw`), diubah `MvSplashCombo.kt`, `MvSplash.kt`, `designsystem/Bloub.kt` (helper `bloubCloud`/`bloubEyes` internal).
Urutan (jam splash, ms):
- 0-850 Bloub melompat masuk dari kanan (3 lompatan 300/260/290 ms, makin kecil, gepeng saat mendarat).
- 850-1650 bingung: mata celingak-celinguk, kepala miring, tanda tanya, kedip.
- 1650-2150 jongkok lalu meluncur ke ATAS sambil memanjang sampai keluar layar.
- Logo merek terbentuk (animasi lama, tidak diubah) mulai di 1900 (`ComboSpec.LOGO_START_MS`), isi penuh sekitar 3000-3400.
- 3000-3450 Bloub jatuh dari atas layar ke tepi atas logo (memanjang, makin cepat); 3450-3970 mendarat: pantul besar, pantul kecil, lalu duduk bernapas + kedip.
- Penutup lingkaran tidak berubah: warna Bloub ikut berbalik dengan banjir aksen dan memudar bersama logo/nama.
`INTRO_MS` = 4300; `MIN_VISIBLE_COMBO_MS` = 4600 (Legacy tetap 3400; "Kurangi gerakan" tetap 500 ms tanpa Bloub).
Posisi duduk = tepi atas kotak logo (`tileCenter.y - TILE_SIZE/2`), Bloub 96 dp. Ubah waktu jatuh di `BloubIntro.FALL_START_MS`.

## Penguatan: padding negatif `gutter - 8.dp` (18 Des 2026)
Laporan crash `IllegalArgumentException: Padding must be non-negative` (stack terobfuskasi, layar penyebab belum dipastikan).
Kode Bloub tidak memakai padding hitungan. Kandidat yang ditemukan: `padding(horizontal = gutter - 8.dp)` bernilai minus bila `contentPadding` awal < 8 dp.
Dijepit `(gutter - 8.dp).coerceAtLeast(0.dp)` di `DownloadedSection`, `LocalFolderSection`, `BrowseScreen` (3), `ArtistPanelSection` (2), `PodcastPanelSection`. BELUM terkonfirmasi sebagai penyebab; bila masih crash, kirim layar/langkahnya atau berkas mapping R8.

## Workflow APK: simpan mapping R8 + build tanpa R8 (18 Des 2026)
`.github/workflows/apk.yml`: artifact baru `musicverse-r8-mapping` (mapping.txt, 30 hari) supaya crash terobfuskasi bisa di-retrace;
input `minify` pada Run workflow (isi `false` = build tanpa R8, stack crash terbaca langsung). Mapping hanya cocok dengan APK dari build yang sama.

## Bug: Video kosong sesudah ketuk pil Video (18 Des 2026)
Belum dikompilasi/diuji di perangkat. Gejala: dari Audio ketuk pil Video -> panggung kosong padahal video berputar; muncul sesudah mini player -> pemutar penuh.
Dugaan penyebab (dari membaca kode, belum dibuktikan di perangkat): `VideoCoverSurface` memberi `alpha(0)` pada TextureView sampai `holder.shown` (bingkai pertama). TextureView baru
dibuatkan SurfaceTexture saat pertama digambar dan simpul beralpha 0 tidak digambar -> tak ada surface -> tak ada bingkai pertama -> `shown` tetap false (deadlock).
Saat dibuka ulang `shown` sudah true, jadi jalan. Perbaikan: alpha minimum 0,02 (`MIN_TEXTURE_ALPHA`) di `ui/image/VideoCoverView.kt`.
Toast diagnosis `showDebug` di VideoMode.kt sudah dihapus (18 Des 2026).

## Bloub ikut tema + Easter egg (18 Des 2026)
Belum dikompilasi/diuji di perangkat. Diubah: `designsystem/Bloub.kt`, `MvContent.kt` (MvEmptyState), `welcome/HelloPage.kt`, `MvTopNotice.kt`.
- Warna: badan bawaan = `MvTheme.colors.accent` (sebelumnya ink); titik notifikasi dan cincin orbit/konfeti diturunkan dari aksen (geser rona, `BloubPalette`),
  bukan biru/pelangi tetap. Parameter baru `accent` mengubah dasar palet. Pil notifikasi: aksen dicerahkan 55% ke putih (latar pil selalu gelap).
  Tidak diubah: splash (warna ink/bg + banjir aksen sendiri), galat (`danger`), banner koneksi (`coral`).
- Easter egg (`playful = true`: MvEmptyState non-galat dan HelloPage; mati saat Kurangi gerakan): ketuk 1x lompat, 2x kedip sebelah, 3x pusing (mata spiral),
  5x mata hati + hati melayang, 8x konfeti; tahan lama = tidur (Zzz, 5 dtk), ketuk saat tidur = kaget.
- Tanpa ketukan (hanya `playful`, ukuran >= 28 dp): topi Santa 15-26 Des, topi pesta 30 Des-2 Jan, hati 13-15 Feb, bendera 14-17 Agu;
  mata setengah mengantuk pukul 00.00-04.59. Tanggal dibaca sekali per proses.
- Dipasang juga di header Beranda (`ui/home/HomeHeader.kt`): Bloub 32 dp, `playful`, di samping nama aplikasi (baris judul). Ambang topi musiman diturunkan ke 28 dp supaya terlihat di ukuran ini.
- Bloub dipasang di tempat lain (18 Des 2026; belum dikompilasi/diuji): kartu profil tamu di `SettingsHubScreen` (menggantikan logo; tanpa ketukan),
  layar `AccountGoogleLoginScreen` (66 dp, egg penuh), lencana `AppBadge` di `UpdateBanner` (mood Notify; tanpa ketukan),
  `RemoteMessageBlock` (RemoteUi.kt: login diperlukan / kosong / tidak cocok = awan, galat jaringan = tanda seru), status folder lokal kosong
  (`LocalFolderSection.PlainStatus`), dan popover lonceng Beranda. Parameter baru `tappable = false` untuk Bloub di dalam kartu yang bisa diketuk
  (topi musiman tetap tampil). Empty state lain sudah memakai `MvEmptyState` (otomatis ber-Bloub). `MvLogoMark` dan impornya tidak dihapus.
