# Catatan: performa dan animasi mulus (meniru pola Auralys)

Belum dikompilasi dan belum dilihat di perangkat (tidak ada Gradle/SDK di lingkungan ini). Jalankan `./gradlew :androidApp:assembleRelease` lalu cek di HP, dengan build release/preview, bukan debug.

**Hasil bedah Auralys 4.3.6:** Baseline Profile + ProfileInstaller, Compose terbaru (prefetch daftar malas), Coil 3 dengan cache memori+disk, animasi lewat `graphicsLayer`, R8.

**Sudah ada di MusicVerse (tidak diubah):** `graphicsLayer` (132 pemakaian), `derivedStateOf` untuk pembacaan posisi gulir, `key` di hampir semua daftar, R8.

**Perubahan**
- `androidApp/src/main/baseline-prof.txt` (baru) + dependensi `androidx.profileinstaller` 1.4.1: profil AOT untuk kode aplikasi, Compose, Coil. Ini tebakan berpola; ganti dengan profil hasil ukur (macrobenchmark) bila sempat.
- `contentType` ditambahkan ke 33 `items`/`itemsIndexed` (Beranda, Cari, Pustaka, Unduhan, Riwayat, Lirik): Compose memakai ulang komposisi antar item sejenis saat gulir.
- `LyricsPanel`: daftar baris lirik kini punya `key` (indeks) dan `contentType`.
- `MusicVerseApp.newImageLoader`: cache memori 25% dan cache disk 256 MB (`cacheDir/image_cache`) dibuat eksplisit.

## Modul macrobenchmark (baru)
- `macrobenchmark/` (modul `com.android.test`, ditambah ke `settings.gradle.kts`): `BaselineProfileGenerator` (perjalanan ke semua tab dan halaman sekunder, menghasilkan profil hasil ukur) dan `JankBenchmark` (start dingin + gulir, tanpa vs dengan profil).
- `androidApp/src/preview/AndroidManifest.xml`: `<profileable android:shell="true"/>` hanya untuk build preview.
- Katalog: plugin `android-test`, `androidx.benchmark:benchmark-macro-junit4` 1.4.1, `uiautomator` 2.3.0, `test-ext-junit` 1.2.1 (semua [I], belum diverifikasi lewat build).
- Cara pakai: `macrobenchmark/README.md`. Pemilih elemen berbasis teks/content-description (EN+ID); halaman yang tak ketemu dilewati.

## Laporan crash tanpa adb (HyperOS force close)
- `RedactingCrashHandler` kini menulis laporan (perangkat, ROM, stack trace maks. 6000 karakter) ke `filesDir/last-crash.txt`.
- `MusicVerseApp.deliverLastCrashReport()`: saat aplikasi dibuka lagi, isi file disalin ke papan klip + Toast "Laporan crash disalin. Tempel ke chat.", lalu file dihapus.
- Tidak menangkap crash native (SIGSEGV) atau ANR; keduanya tidak lewat handler ini.

**Pembaruan:** crash kini langsung memunculkan notifikasi dari app ("Aplikasi berhenti tiba-tiba", tombol "Salin error"), semua perangkat, teks tanpa menyebut merek/ROM (string `crash_*` EN + ID). Tombol atau ketukan notifikasi menghidupkan proses lagi dan `MusicVerseApp.deliverLastCrashReport()` menyalin laporan ke papan klip. Berkas baru: `CrashNotifier.kt`, `CrashCopyReceiver.kt` (+ receiver di manifest). Butuh izin notifikasi aktif; tanpa itu notifikasi tidak tampil, tapi salinan otomatis saat app dibuka lagi tetap jalan.

**Live Update dikeraskan (Android 16 / HyperOS 3):** `LoadingLiveUpdate.post` dan `LiveUpdate.applyProgress` sebelumnya hanya menangkap pengecualian di `notify()`; `ProgressStyle`/`setRequestPromotedOngoing` berjalan di luar try dan dipanggil dari Handler utama + kolektor status pemutar, jadi satu pengecualian = aplikasi berhenti saat lagu mulai memuat. Kini semuanya dalam try/catch `Throwable`; gagal sekali = Live Update dimatikan sisa proses (`LiveUpdate.markBroken/usable`), notifikasi media biasa tetap jalan. Jalur ini hanya aktif di API 36+, cocok dengan gejala (jalan di ROM Android < 16, crash di HyperOS 3). DITULIS, belum dicoba di perangkat.

**Perbaikan NoSuchMethodError Live Update (Xiaomi 25080RABDG, API 36, ROM BP2A.250605.031.A3):** build Android 16 awal tidak punya `Notification.Builder.setRequestPromotedOngoing`, jadi `SDK_INT >= 36` tidak menjamin API ada. `LiveUpdate.supported` kini juga memeriksa lewat refleksi (di-cache) keberadaan `setRequestPromotedOngoing`, `setShortCriticalText`, dan `Notification.ProgressStyle`; bila tidak ada, Live Update mati dan notifikasi biasa dipakai. `AndroidDownloadNotifier` memakai `LiveUpdate.usable` (bukan `supported`) agar bar progres biasa tetap terpasang saat Live Update mati. DITULIS, belum dikompilasi dan belum dicoba di perangkat.

**Live Update dimatikan total:** `LiveUpdate.ENABLED = false` (saklar di `notify/LiveUpdate.kt`). `supported`/`usable` selalu false, jadi `applyProgress` tidak pernah menyentuh `ProgressStyle`/`setRequestPromotedOngoing`/`setShortCriticalText`; notifikasi unduhan dan "memuat lagu" memakai notifikasi biasa (bar progres). Pengecekan API lewat refleksi dan try/catch tetap ada bila saklar dinyalakan lagi. DITULIS, belum dikompilasi dan belum dicoba di perangkat.

**Disamakan dengan Auralys 4.3.6:** izin `POST_PROMOTED_NOTIFICATIONS` dihapus dari manifest (Live Update mati, izin tak terpakai); `minSdk` 23 -> 26 (`gradle/libs.versions.toml`; perangkat API 23-25 tidak lagi didukung). Tidak disalin: `IslandAccessibilityService` dan pengenalan lagu/mikrofon milik Auralys (fitur terpisah, perlu keputusan). DITULIS, belum dikompilasi dan belum dicoba di perangkat.
