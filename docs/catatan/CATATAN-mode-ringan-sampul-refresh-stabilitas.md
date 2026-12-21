# Catatan: aplikasi dibuat lebih ringan (19 Des 2026)

DITULIS dari membaca kode, BELUM dikompilasi / dijalankan / diukur (sandbox tanpa Gradle & perangkat).
Uji di build preview/release (bukan debug): `./gradlew :androidApp:assembleRelease`.

## Temuan (dibanding Mochy)
1. Layar DIPAKSA ke refresh rate tertinggi (120 Hz) selalu, tanpa saklar (`MvRefreshRate`). Mochy memberi saklar dan hanya memakainya saat perlu.
   Di 120 Hz semua animasi, blur kaca, dan gulir bekerja ~2x lebih banyak per detik dibanding 60 Hz.
2. Sampul bergerak (video/Canvas via ExoPlayer) SELALU menyala dan tidak bisa dimatikan (hanya mati bila "kurangi gerakan"), jadi decode video
   jalan terus di HP menengah. Itu beban GPU/CPU/data terbesar yang tidak ada di Mochy.
3. Tidak ada stability config Compose (Mochy punya `compose_compiler_config.conf`). Tipe `List/Map` dan semua model dari `:shared`
   (modul tanpa plugin Compose) dianggap tidak stabil, jadi objek baru-tapi-sama dari StateFlow ikut membangunkan ulang komposisi anak.

## Yang diubah
- `designsystem/MvPerf.kt`: dua saklar baru `movingCovers` dan `highRefresh`, disimpan di prefs `mv_perf`.
  Nilai awal = `strongDevice` (HP kuat: aktif; selain itu: mati). Pengguna lama di HP lemah ikut jadi mati sampai menyalakannya sendiri.
- `ui/image/AnimatedCoverView.kt`: `rememberAnimatedCover` hanya aktif bila `MvPerf.movingCovers`.
  Mati = tidak ada pencarian klip, tidak ada ExoPlayer sampul, tidak ada prefetch video.
- `designsystem/MvRefreshRate.kt`: hanya meminta mode tertinggi bila `MvPerf.highRefresh` dan bukan mode hemat daya;
  selain itu permintaan dilepas (sistem memilih laju adaptif).
- `ui/settings/ThemeScreen.kt` (Tema > Gerak): dua baris saklar "Moving covers" dan "High refresh rate". Refresh rate berlaku langsung.
- `res/values/strings.xml` + `values-id/strings.xml`: 4 string baru.
- `androidApp/compose_compiler_config.conf` (BARU) + `stabilityConfigurationFiles` di `build.gradle.kts`.

## Perlu dicek di HP
- Pasang build baru di HP yang tadinya berat: sampul bergerak dan 120 Hz kini mati dari awal; bandingkan rasa gulir dengan Mochy.
- Pasang di HP kuat: kedua saklar harus tetap menyala seperti sebelumnya.
- Bila ada galat kompilasi: kemungkinan di `ThemeScreen.kt` (nama ikon `ThemeIcons.*` sudah dipakai baris lain, jadi seharusnya aman).
- Stability config: bila ada UI yang tidak mau diperbarui (jarang), hapus baris `com.musicverse.shared.**` dari `compose_compiler_config.conf`.

## Kandidat berikutnya bila masih berat (belum disentuh)
- `.shadow(8..24.dp)` di kartu Beranda/Cari (17 titik) dan `CoverImage` pudar-silang 500 ms.
- Aturan R8 terlalu lebar: `-keep class coil3.** { *; }`, `-keepnames class io.ktor.** { *; }`, `-keep class app.cash.sqldelight.** { *; }`
  menahan R8 membuang kode. Perlu uji release setelah dipersempit.
- Kuromoji (kamus ipadic) besar di APK dan memori saat lirik Jepang dibuka; `Tokenizer()` dibuat `lazy` pada pemanggil pertama.
- Baseline profile masih tulisan tangan (26 baris); ganti dengan hasil `macrobenchmark/BaselineProfileGenerator`.

## Tambahan: pengerasan keamanan kecil (19 Des 2026)
- `update/ApkUpdater.startDownload`: unduhan APK hanya dimulai bila alamat `https://github.com/<UPDATE_REPO>/releases/download/...`.
  Sebelumnya host https mana pun dari JSON rilis diterima. Belum dikompilasi; `parseLatestRelease` dan tesnya tidak diubah.

## Tambahan 2: crash/keandalan, Firestore, worker, R8 (19 Des 2026)
- `PlaybackMachine.kt`: dua `currentTrack!!` (timer ResolveRetry dan jalur NetworkWait.Resolve) diganti aman (tanpa lagu aktif = tidak ada efek).
- `AccountScreen.kt`: `ui.session!!` -> `ui.session ?: return` (sebelumnya sudah ada guard di atasnya; ini hanya menutup celah balapan).
- `firestore.rules`: di bawah `users/{uid}/...` hanya `syncPlaylists` dan `syncMeta` yang boleh dibaca/ditulis (+ `shares` lewat aturannya sendiri);
  dokumen maks. 60 field (profil 40). PUBLIKASIKAN ulang di Firebase Console/CLI dan UJI sinkron akun setelahnya.
- `cloudflare/together`: binding Rate Limiting global `CREATE_LIMITER` (3 room/menit/IP) + pemakaian di `router.js`; Map per-isolate lama tetap jadi cadangan.
- `androidApp/proguard-rules.pro`: keep penuh `coil3.**`, `app.cash.sqldelight.**`, `com.musicverse.shared.db.**` dibuang (cara mengembalikan ada di komentar).
