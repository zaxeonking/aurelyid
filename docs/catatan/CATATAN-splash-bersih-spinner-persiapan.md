# Splash bersih + spinner "Orbit EQ" sesudahnya (pemasangan baru / habis pembaruan) - 2026-11-29
DITULIS, belum dikompilasi/dicoba di perangkat (sandbox tanpa Android SDK/HP).

**Masalah:** waktu pasang baru / habis update, database dibuat + dimigrasi, data lama diimpor, unduhan direkonsiliasi,
sinkron akun Firebase dimulai, dan layar Menyiapkan disusun, semuanya BERSAMAAN dengan animasi splash -> splash patah-patah.

**Alur baru (hanya pasang baru / habis update):**
splash bersih (tanpa apa pun di baliknya) -> spinner +-3 dtk (semua pemuatan di sini) -> [Selamat Datang bila pasang baru
-> spinner sebentar untuk pemanasan] -> aplikasi. Peluncuran biasa TIDAK berubah.

**Perubahan**
- `welcome/BootFlags.kt` (baru): penanda versi yang sudah disiapkan di SharedPreferences `musicverse_boot` (dibaca sinkron,
  tanpa database). Menggantikan `musicverse:prepared-version:v1` di KeyValueStore -> pengguna lama melihat spinner sekali.
  Dikecualikan dari backup/transfer perangkat (`res/xml/backup_rules.xml`, `data_extraction_rules.xml`).
- `MusicVerseApp.kt`: `firstOpenForVersion`; isi `onCreate` sesudah pemasangan crash handler dipindah ke `startAppWork()`.
  Pada pasang baru/update, `startAppWork()` menunggu `startup.splashDone` (maks. `SPLASH_WAIT_MAX_MS` 6 dtk, untuk proses
  tanpa layar, mis. dihidupkan tombol media).
- `splash/MvSplash.kt`: `MvSplashGate(deferContent, onFinished)`. `deferContent` = isi baru disusun 2 frame sebelum splash
  keluar (isinya cuma spinner ringan). `onFinished` dipanggil setelah splash hilang.
- `welcome/StartupProgress.kt`: `splashDone` + `splashSettled()`.
- `welcome/WelcomeScreen.kt` (`WelcomeGate`): fase `Loading -> Boot -> [Welcome] -> Warm -> Ready`. Boot: minimal
  `BOOT_MIN_MS` 3 dtk, menunggu font + konfigurasi + peluncuran (maks. 12 dtk); isi aplikasi dikomposisi di balik spinner
  700 ms setelah data siap. Layar Menyiapkan lama (`PreparingScreen`, `PreparingVisuals.kt`) dihapus.
- `welcome/BootLoader.kt` (baru) + `res/drawable/mv_boot_spinner.xml` (baru): spinner "Orbit EQ" = cincin komet yang
  memanjang-memendek, dua busur dalam berputar berlawanan, satelit mengorbit, dan 4 batang logo berdenyut seperti
  equalizer di atas halo bernapas. Berupa AnimatedVectorDrawable (berjalan di RenderThread, minSdk 26) -> tetap mulus walau
  thread utama sibuk menyusun aplikasi. Warna = aksen tema (setTint). "Kurangi gerakan" = bingkai diam.

**Dicek di HP:** pasang baru, update versi, putar layar saat spinner, mode "Kurangi gerakan", buka dari notifikasi/tombol
media saat belum pernah dibuka. Angka (3000/700/400/6000 ms) tebakan; sesuaikan bila terasa terlalu cepat/lama.
