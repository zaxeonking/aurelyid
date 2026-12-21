# R2: hapus total data akun (25 Nov 2026)

Lanjutan 6.1.0 bagian 16 (Hapus akun). Sebelumnya snapshot R2 tidak ikut terhapus.

## Yang berubah
- `cloudflare/b2-backup-worker/src/purge.js` (baru) + `src/index.js`: endpoint `DELETE /v1/account-data`. uid diambil dari ID token Firebase yang diverifikasi;
  Worker menghapus semua objek berawalan `backups/{uid}/` dan `avatars/{uid}/` (list berhalaman 1000, idempoten, uid dengan '/' ditolak).
  Tes: `npm test` di folder Worker (bucket palsu, kursor berbasis kunci) LOLOS. Worker sendiri belum dijalankan (butuh `npm install` jose/wrangler + deploy).
- `androidApp/.../firebase/CloudDataEraser.kt` (baru): HttpURLConnection `DELETE {BACKUP_API_URL}/v1/account-data` dengan `Authorization: Bearer <ID token>`.
- `AccountAuthModel.deleteAccount`: urutan baru = reauth Google -> ID token segar (`getIdToken(true)`) -> hapus R2 -> hapus `users/{uid}` -> `user.delete()`.
  R2 gagal = berhenti dengan popup galat yang sama, tidak ada yang terhapus sebagian di sisi akun; bisa diulang.
- `MusicVerseApp`: `eraseCloudData = CloudDataEraser(BuildConfig.BACKUP_API_URL)::erase`.
- `build.gradle.kts` + `gradle.properties`: `BACKUP_API_URL` (kosong = langkah R2 dilewati, aman bila Worker belum di-deploy).
- strings (en/in): teks konfirmasi hapus akun menyebut backup cloud.

## Yang harus dilakukan pemilik
1. Deploy Worker (lihat docs/firebase-r2/MIGRATION-PLAN.md), set `ALLOWED_ORIGINS` (termasuk https://musicverseid.vercel.app untuk web).
2. Isi `BACKUP_API_URL` di gradle.properties (Android) dan `VITE_BACKUP_API_URL` di Vercel (web).
3. Uji: tanpa token = 401; token user A tidak bisa menghapus data user B; hapus akun -> objek `backups/{uid}/` hilang; ulangi = sukses (deleted: 0).

## Belum
- Data Supabase lama (Account Sync V1/V2: tabel mv_*) tidak ikut terhapus: tahap berikutnya (Edge Function `delete-account` sudah ada di proyek web, perlu dihubungkan dengan akun lama).
- Belum dikompilasi/diuji di perangkat (tidak ada Gradle/SDK di sini).

---
# Integrasi R2 (Stage 7): Cadangan cloud di aplikasi

Berkas baru: `shared/.../data/storage/CloudBackupEnvelope.kt` (+ `CloudBackupEnvelopeTest`, 5 tes; algoritma tanggal sudah dicocokkan dengan Python/datetime pada 20.000 nilai acak),
`androidApp/.../firebase/CloudBackup.kt` (`CloudBackupClient` HttpURLConnection, `FirebaseCloudBackupGateway`), `CloudDataEraser.kt`.
Diubah: `BackupModel.kt` (+`CloudBackupGateway`, `cloudUpload(force)`, `cloudRestore()`, `cloudConflict`), `BackupScreen.kt` (kartu "Cadangan cloud" + dialog bentrok),
`MusicVerseApp.kt` (wiring), `strings.xml` en/in (13 string `backup_cloud_*`), `build.gradle.kts`/`gradle.properties` (`BACKUP_API_URL`).

Aturan (revisi 25 Nov 2026, permintaan pemilik):
- Cadangan cloud HANYA untuk pengguna yang sudah masuk (Google). Belum masuk = kedua tombol NONAKTIF dan ada keterangan "Masuk dengan Google ... untuk memakai cadangan cloud".
  Dijaga tiga lapis: tombol nonaktif (`enabled = !busy && loggedIn`), `BackupModel` menolak bila `loggedIn` false, dan Worker menolak tanpa token (401).
  `loggedIn` = `MusicVerseApp.accountLoggedIn` (turunan `accountAuthModel.ui.session != null`).
- Cadangkan = GANTI: satu cadangan per akun (`backups/{uid}/latest.json`); bila sudah ada, yang lama tertimpa oleh yang baru. Tidak ada If-Match / dialog bentrok / pencatatan ETag.
- Peringatan data sedikit: sebelum mengganti, aplikasi mengunduh cadangan cloud dan membandingkan isi (playlist tersimpan + playlist saya + putaran riwayat). Bila cloud berisi dan isi HP < separuhnya (termasuk kosong), muncul popup
  "Data di HP ini masih sedikit" dengan jumlahnya: [Pulihkan dulu] (rekomendasi, gabung) / [Tetap ganti] / [Batal]. Aturan: `isMuchSmallerThanCloud` (tes di CloudBackupEnvelopeTest). Cloud kosong atau gagal diunduh = tidak mengganti diam-diam (pesan galat).
- Pulihkan dari cloud = GABUNG (jalur `restoreBackup` yang sama dengan berkas): data lokal tidak diganti/dihapus.
- Hapus akun menghapus cadangan cloud.
Galat: 401 = masuk dulu; 413 = terlalu besar (10 MB); lain = pesan gagal + kode HTTP.

Belum dikompilasi dan tidak ada tes untuk gateway/klien HTTP (butuh Gradle/perangkat). Uji manual setelah Worker di-deploy:
1. Belum login: tombol cloud abu-abu + keterangan.  2. Login -> Cadangkan -> "tersimpan (N KB)" -> `backups/<uid>/latest.json` ada di R2.
3. Cadangkan lagi setelah mengubah playlist -> berkas yang sama terganti (cek waktu di R2).  4. Pulihkan -> ringkasan gabung.  5. Logout: tombol kembali nonaktif.  6. Hapus akun -> objek hilang.
