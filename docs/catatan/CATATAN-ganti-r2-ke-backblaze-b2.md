# Ganti R2 -> Backblaze B2 (25 Nov 2026)

Alasan: R2 butuh kartu untuk verifikasi. B2 (10 GB gratis) dan Cloudflare Workers free tidak butuh kartu.

## Yang berubah
- `cloudflare/r2-backup-worker/` DIHAPUS, diganti `cloudflare/b2-backup-worker/` (nama Worker: `musicverse-b2-backup`).
  - `src/b2.js` baru: adapter S3 API ke B2 (head/get/put/delete/list) yang meniru binding R2.
  - `src/index.js`: `env.BACKUPS` -> adapter B2. Endpoint, token Firebase, validasi, batas 10 MB: sama.
  - `wrangler.toml`: tanpa `r2_buckets`; var `B2_ENDPOINT`, `B2_BUCKET`, `ALLOWED_ORIGINS`.
  - Secret (jangan di file): `B2_KEY_ID`, `B2_APP_KEY` lewat `wrangler secret put`.
- Kode Android dan web TIDAK diubah: keduanya hanya memanggil `BACKUP_API_URL` / `VITE_BACKUP_API_URL`.
- Nama berkas lama (`CATATAN-r2-hapus-total.md`, folder `docs/firebase-r2`) dibiarkan agar riwayat tidak putus.

## Belum
- Belum di-deploy/diuji (sandbox tanpa internet). Lihat `cloudflare/b2-backup-worker/README.md`.
