# Cadangan otomatis + dua slot cloud (6.1.1) - 2026-11-26
DITULIS, belum dikompilasi / belum diuji (permintaan: tanpa build & tes). Worker perlu DEPLOY ULANG.

## Worker (cloudflare/dashboard-worker.js)
- Dua objek per akun: `backups/{uid}/latest.json` dan `backups/{uid}/previous.json`.
- POST: sebelum menimpa, `rotateIfDue` menyalin latest -> previous, HANYA bila previous belum ada atau latest sudah berumur >= 12 jam (`ROTATE_MIN_MS`). Jadi beberapa unggahan beruntun (mis. data rusak diunggah dua kali) tidak menghapus salinan lama yang baik. Gagal menyalin = POST gagal (latest tidak ditimpa).
- GET `/v1/backup?slot=previous` = unduh slot sebelumnya. GET `/v1/backup/info` = `{latest:{createdAt,size}|null, previous:...}`.
- DELETE `/v1/backup` menghapus kedua slot. `/v1/account-data` sudah menghapus seluruh prefiks `backups/{uid}/` (kedua slot ikut).
- `head()` kini membaca `x-amz-meta-createdat`.

## Aplikasi
- BARU `backup/AutoBackup.kt`: `AutoBackup` (pilihan Mati/Harian/Mingguan, bawaan Harian; prefs sendiri `mv_auto_backup`, tidak ikut dicadangkan) + `AutoBackupWorker`.
  - Jadwal WorkManager periodik 24 jam / 7 hari, syarat internet + baterai tidak lemah, tunda awal 1 jam. Dipasang/dibatalkan lewat listener login Firebase dan saat pilihan diganti.
  - Isi sama dengan unggahan terakhir (sidik FNV dari kunci+nilai, tanpa waktu buat) = tidak diunggah. Unggah MANUAL juga mencatat sidik (`recordUploaded`).
  - Data HP jauh lebih sedikit daripada cloud (`isMuchSmallerThanCloud`, sama dengan pengaman tombol manual) = dilewati, status "dilewati" + SATU notifikasi (kanal `mv_backup`) sampai unggahan berikutnya berhasil.
  - Gagal jaringan = coba lagi maks. 3x lalu tunggu putaran berikutnya.
- `CloudBackupGateway.download(previous)` + `info()`; `CloudBackupClient.get(slot)` + `info()`. `parseIsoUtc` (shared) kini publik.
- `BackupModel`: `cloudInfo`/`refreshCloudInfo()`, `cloudRestorePrevious()`, `auto: AutoBackupControl?`.
- `BackupScreen`: tombol "Pulihkan cadangan sebelumnya" (hanya bila slot itu ada), baris waktu dua slot, kartu "Cadangan otomatis" (chip Mati/Harian/Mingguan + status terakhir + penjelasan).
- Hapus akun: `onBeforeDelete` juga membatalkan jadwal cadangan otomatis.
- String baru EN + ID; `backup_cloud_hint` diperbarui (dua slot).

## Catatan / belum
- Klien baru dengan Worker lama: tombol "sebelumnya" tidak muncul (`info()` gagal = null); cadangan biasa tetap jalan.
- Notifikasi butuh izin POST_NOTIFICATIONS (sudah dipakai notifikasi lain); bila ditolak, status tetap terlihat di layar Cadangan.
