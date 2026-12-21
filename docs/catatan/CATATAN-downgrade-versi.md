# Downgrade versi (rollback) - 2026-11-26
DITULIS, belum dijalankan di GitHub Actions / belum dikompilasi.

Masalah: Android menolak memasang APK dengan versionCode yang TIDAK lebih tinggi dari yang terpasang (INSTALL_FAILED_VERSION_DOWNGRADE). Aplikasi biasa tidak bisa melewatinya.
Jalan keluar tanpa uninstall (data aman): bangun sumber/nama versi lama dengan versionCode yang DINAIKKAN. Bagi Android itu "pembaruan".

## CI (`.github/workflows/apk.yml`, Run workflow manual)
- `ref`: tag/branch/commit sumber lama yang dibangun. Kosong = build biasa (tidak berubah).
- `version_name`: opsional, bawaan = isi `VERSION` pada ref itu.
- `version_code`: opsional. Kosong = OTOMATIS: kode tertinggi dari semua rilis di repo rilis + 1.
- Tag rilis rollback = `v<versi>-r<kode>` (pra-rilis), tidak menimpa rilis asli `v<versi>`.
- Syarat: build.gradle pada `ref` harus membaca `MV_VERSION_NAME` / `MV_VERSION_CODE` (cek: `git show <ref>:androidApp/build.gradle.kts | grep MV_VERSION_CODE`).
- Rilis berikutnya tetap normal: 6.1.1 = 6010100 > kode rollback (6010001).

## App
- `shared/.../update/AppUpdate.kt`: `versionCodeFor(nama)` (rumus sama dengan CI) dan `canInstallOver(kodeTerpasang, versiBaru)`.
- Setelah rollback (mis. terpasang 6.0.2 berkode 6010001), rilis 6.1.0 (kode 6010000) bernama lebih baru tapi TIDAK bisa dipasang: tidak lagi ditawarkan di layar Pembaruan, banner, maupun notifikasi (`UpdateModel`, `UpdateCheckWorker`, `ApkUpdater.installedVersionCode`). Penawaran muncul lagi saat ada rilis berkode lebih tinggi (6.1.1).
- Tes: `AppUpdateTest` (+2).

## Batas
- Data: versi lama membuka database buatan versi baru. Bila skema database berbeda, bisa gagal dibuka. Cadangkan dulu (Pengaturan > Cadangan) sebelum rollback.
- Rollback ke versi dengan tanda tangan berbeda tetap ditolak Android (keystore harus sama).
