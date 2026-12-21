# Foto profil kustom ikut tersinkron (Worker B2)

- Worker `dashboard-worker.js`: endpoint baru `/v1/avatar` (GET/PUT/DELETE). Objek: `avatars/{uid}/current` (satu foto per akun).
  Jenis gambar dicek dari isi berkas (JPEG/PNG/GIF/WebP), maks. 6 MB (`MAX_AVATAR_BYTES` opsional). Hapus akun sudah ikut menghapusnya
  lewat `/v1/account-data` (prefix `avatars/{uid}/`). Tes: `cloudflare/b2-backup-worker/test/dashboard-worker.test.mjs` (35 lolos).
- Android: `firebase/AvatarCloud.kt` (baru), `ProfileAvatarStore` (+`importBytes`, `localCopy`), `MusicVerseApp.profileAvatarCloud`, `AccountSyncScreen`.
  - Ganti foto -> disimpan lokal -> diunggah. Gagal unggah tidak menggagalkan ganti foto (ada catatan "belum tersinkron").
  - Masuk di HP baru / pasang ulang tanpa foto lokal -> foto cloud diunduh otomatis.
  - "Pakai foto Google" -> foto cloud dihapus.
  - Backup SELALU mengikuti foto lokal: ganti foto lagi -> backup lama ditimpa foto baru; kembali ke Google -> backup dihapus.
    Bila unggah/hapus gagal (offline/token habis), penanda tertunda (`profile_avatar_cloud_pending:{uid}` = put/delete) disimpan di
    kv dan dicoba lagi saat layar Akun dibuka (`reconcile`). Selama ada penanda, foto cloud TIDAK ditarik, jadi backup lama
    tidak bisa menghidupkan foto lama.
- Batas: bila sudah ada foto lokal, foto cloud tidak menimpa (belum ada rekonsiliasi antar-HP). Belum dikompilasi di Gradle.

## Kartu akun di laci menu
- `HomeHeader.kt` (`HomeMenuDrawer`): kartu akun (foto + nama + email, atau "Sign-in / Sign-up") tepat di atas "Tutorial", hanya bila fitur Pengaturan aktif. Ketuk = buka Pengaturan > Akun.
- `SettingsHubScreen.kt`: `MusicVerseAccountEntry` dari `private` jadi `internal` supaya kartu yang sama dipakai di dua tempat.

## Startup lebih mulus (splash tidak patah-patah)
Penyebab: semua kerjaan latar (jadwal WorkManager, cek podcast/pembaruan, migrasi playlist, dst.) berjalan di THREAD UTAMA persis saat animasi splash dan transisi masuk; komposisi pertama aplikasi juga dimulai 2 frame setelah splash tampil, menimpa animasi logo/huruf. Pemasangan baru paling parah (database dibuat, kode belum dikompilasi AOT).
- `splash/MvSplash.kt`: komposisi aplikasi baru dimulai setelah intro selesai (`SplashSpec.CONTENT_START_MS` = 1700 ms), bukan 2 frame setelah mulai.
- `MusicVerseApp.kt`: kerjaan latar non-kritis ditunda `DEFERRED_STARTUP_MS` (4,5 dtk) dan dijalankan di `Dispatchers.Default`; `accountCloudSyncScheduler.start()` juga di thread latar. Restore sesi akun & unduhan tetap langsung.
- `MusicVerseApp` kini `Configuration.Provider` dan `AndroidManifest.xml` mematikan `WorkManagerInitializer` (inisialisasi saat pertama dipakai, di thread latar), jadi database WorkManager tidak dibuat sebelum frame pertama.
- Belum dikompilasi/dicoba di perangkat. Pakai build release/preview, bukan debug.
