# Pembukaan pertama (pemasangan baru / habis pembaruan) tidak patah-patah - 2026-11-27
DITULIS, belum dikompilasi/dicoba di perangkat (sandbox tanpa Gradle/SDK/HP).

**Penyebab (dari membaca kode):**
- Komposisi pertama isi aplikasi baru mulai di tahap `Warm`, yaitu SESUDAH layar Menyiapkan selesai. Waktunya jatuh
  tepat saat splash memudar (3,4-4,3 dtk) dan penutup dibuka, padahal kode masih interpreter/JIT (profil AOT belum
  dikompilasi di APK yang dipasang manual).
- `Warm` hanya `delay(1200)` buta: penutup dibuka walau komposisi masih berjalan.
- Kerjaan latar tertunda (`DEFERRED_STARTUP_MS` = 4,5 dtk: WorkManager, cek podcast, jadwal) mulai di tengah pemanasan.

**Perubahan**
- `welcome/WelcomeScreen.kt` (`WelcomeGate`):
  - Isi aplikasi mulai dikomposisi di balik penutup begitu font + konfigurasi siap dan animasi masuk Menyiapkan selesai
    (`EARLY_CONTENT_DELAY_MS` 700 ms), tidak menunggu tahap Warm.
  - `Warm` kini adaptif (`awaitFramesCalm`): penutup dibuka setelah thread utama tenang 500 ms berturut-turut (tanpa
    frame > 40 ms). Minimum 600 ms, maksimum 4 dtk (HP lambat tidak macet).
  - Fase `Ready` memanggil `startup.revealSettled()` 600 ms sesudah penutup mulai memudar.
- `welcome/StartupProgress.kt`: `revealed` + `revealSettled()`.
- `MusicVerseApp.kt`: kerjaan latar yang ditunda menunggu `startup.revealed` (maks. 20 dtk, `REVEAL_WAIT_MAX_MS`) sesudah
  `DEFERRED_STARTUP_MS`. Peluncuran biasa (tanpa layar Menyiapkan) tidak berubah: `revealed` menyala 600 ms sesudah masuk.

**Belum diselesaikan (butuh HP):** profil AOT di `baseline-prof.txt` masih tebakan wildcard. Ganti dengan profil hasil ukur
(`macrobenchmark/README.md`), lalu bandingkan `timeToInitialDisplayMs` dan jank P90/P99 sebelum/sesudah.
Angka (700/600/500/40/4000 ms) tebakan; sesuaikan bila di perangkat terasa terlalu cepat/lama.
