# MusicVerse — Firebase, Firestore, R2, Supabase

## Keputusan arsitektur

- Firebase Authentication: Google Sign-In dan identitas akun.
- Cloud Firestore: data aktif yang sering berubah dan sinkronisasi Android/Web.
- Cloudflare R2: backup snapshot JSON dan aset besar; bukan database live.
- Supabase Guest/Share: tetap dipakai untuk playlist sharing tanpa akun.
- Supabase Account Auth + Account Sync: dihentikan hanya setelah pengganti Firebase/Firestore sudah terintegrasi dan lolos uji. Jangan menghapus project/database Supabase dari dashboard selama masa cutover.

## R2 backup Worker (fondasi)

`cloudflare/b2-backup-worker` menyediakan endpoint privat:

- `POST /v1/backup`: simpan snapshot JSON pengguna.
- `GET /v1/backup`: ambil snapshot milik pengguna yang sedang login.
- `DELETE /v1/backup`: hapus snapshot pengguna.

Worker memvalidasi Firebase ID token menggunakan Google Secure Token JWKS. Object key ditentukan server sebagai `backups/{uid}/latest.json`; klien tidak bisa menentukan UID atau path. Bucket harus private dan hanya diakses melalui Worker.

Payload minimum:

```json
{
  "format": "musicverse-backup",
  "schemaVersion": 1,
  "createdAt": "2026-11-25T00:00:00.000Z",
  "payload": {
    "settings": {},
    "library": {},
    "playlists": []
  }
}
```

Jangan masukkan password, token provider, refresh token, Firebase ID token, atau kredensial rahasia ke backup. Gunakan versi snapshot dan validasi skema sebelum restore. Restore harus menjadi operasi eksplisit/terkonfirmasi dan tidak boleh otomatis menimpa data cloud yang lebih baru.

## Setup Cloudflare

1. Buat private R2 bucket bernama `musicverse-backups` (atau ubah `bucket_name` di `wrangler.toml`).
2. Dari folder Worker jalankan `npm install`.
3. Set `FIREBASE_PROJECT_ID=musicverse-app` dan `MAX_BACKUP_BYTES` sesuai kebutuhan.
4. Isi secret/variable `ALLOWED_ORIGINS` dengan origin web resmi dan origin lokal pengembangan yang memang dipakai.
5. Jalankan `npx wrangler login`, lalu `npm run deploy`.
6. Uji tanpa token (harus 401), token user A, dan token user B. Pastikan user A tidak bisa membaca backup user B.
7. Simpan URL Worker di konfigurasi Android/Web. Jangan menaruh R2 Access Key/Secret di aplikasi.

## Catatan keamanan dan konsistensi

- R2 credentials tidak diperlukan di klien; binding R2 hanya ada di Worker.
- JWT harus berasal dari project `musicverse-app` (issuer dan audience diperiksa).
- Snapshot memiliki batas ukuran 10 MiB secara default.
- `If-Match` dapat dipakai untuk optimistic concurrency. Jika ETag berubah, klien harus fetch ulang dan menyelesaikan konflik; jangan blind overwrite.
- Tambahkan Cloudflare rate limiting/WAF sebelum produksi.
- Pertimbangkan backup terjadwal, retensi versi, dan enkripsi sisi klien jika snapshot berisi data yang sangat sensitif.

## Status integrasi Android (Stage 7, 25 Nov 2026)

- Layar Pengaturan > Cadangan punya kartu "Cadangan cloud" (muncul bila `BACKUP_API_URL` terisi): Cadangkan ke cloud / Pulihkan dari cloud.
- Pembungkus: `{format:"musicverse-backup", schemaVersion, createdAt(ISO), payload:<berkas cadangan>}` (`CloudBackupEnvelope.kt`); payload = berkas cadangan yang sama dengan ekspor berkas.
- Hanya untuk pengguna login (tombol nonaktif bila belum masuk). Cadangkan = ganti: cadangan lama tertimpa yang baru (satu per akun). Pulihkan = gabung, tidak menimpa data lokal.
- Hapus akun menghapus semua objek R2 akun lewat `DELETE /v1/account-data`.
- Belum: deploy Worker, uji end-to-end, klien web, sinkron foto profil ke R2 (prefix `avatars/{uid}/` sudah ikut terhapus).

## Status tahap awal

Worker R2 dan kontrak backup sudah disiapkan. Belum ada integrasi client Android/Web, belum ada deployment Worker, dan belum ada migrasi Supabase Auth ke Firebase pada tahap ini. Supabase Account Auth/Sync sengaja belum dihapus agar aplikasi tidak kehilangan login/sinkronisasi sebelum Firebase Auth + Firestore siap. File konfigurasi Android dari arsip `musicverse google .zip` cocok dengan project `musicverse-app`; file `google-services(1).json` terpisah ternyata menunjuk project lama `musicverse-id`, jadi jangan gunakan file terpisah itu.
