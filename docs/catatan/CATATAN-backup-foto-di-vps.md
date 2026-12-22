# Cadangan cloud + foto profil pindah ke VPS (6.0.7)

Sebelumnya `/v1/backup`, `/v1/avatar`, `/v1/account*`, `/v1/passkey/*` dilayani Cloudflare Worker (`cloudflare/dashboard-worker.js`).
Plan gratis Workers dibatasi 10 ms CPU per request, jadi rute yang sama sekarang dijalankan server VPS (api.aurely.my.id).

- `cloudflare/together/node/backup-worker.js` = salinan `dashboard-worker.js` (tanpa dependensi). `server.js` memanggil `fetch(request, env)`-nya
  untuk rute di atas. Penyimpanan tetap Backblaze B2 lewat S3 API; kode Android/web tidak berubah selain `BACKUP_API_URL`.
- Aktif hanya bila `B2_ENDPOINT`, `B2_BUCKET`, `B2_KEY_ID`, `B2_APP_KEY` ada di `/etc/together.env`. Kosong = rute nonaktif (log: "cadangan cloud nonaktif").
- Hapus akun / passkey memakai service account Firebase yang sama dengan push (`/etc/together-fcm.json`, atau `FIREBASE_SERVICE_ACCOUNT[_FILE]`).
- Token diverifikasi terhadap `FIREBASE_PROJECT_ID=aurely-id`. Token proyek lama ditolak (401).
- nginx: rute ini punya `location` sendiri (badan maks. 11 MB, rate limit). Bagian lain tetap 400 KB.
- Perbaikan: unggah foto profil tidak lagi ikut memutar slot cadangan (di Worker lama ada sisa baris `rotateIfDue` di cabang avatar).
- Tes: `node/test/backup.test.js` (token Firebase dan B2 dipalsukan, tanpa jaringan).
- Objek B2 dikunci per uid (`backups/{uid}/`, `avatars/{uid}/`). Akun hasil `pindah-firebase.mjs` mempertahankan uid, jadi datanya tetap nyambung.
- Backup VPS ke B2 (harian, `/var/lib/together`): `pasang-backup-b2.sh`, memakai bucket dan kunci TERPISAH dari bucket ini.

## Bersih-bersih 6.0.8
- Nama yang tampil di luar app: nama berkas unduhan bawaan, judul laporan error/debug, judul cast UPnP, nama klien scrobble, teks kebijakan privasi.
- Sengaja TIDAK diubah: package `id.my.aurely.*`, kunci data `aurely:*` / `mv:*` (mengubahnya menghapus data pengguna), nama tema, URL repo.
- Folder `supabase/` dan `docs/supabase/` dihapus (riwayat ada di git). `send-artist-release.mjs` pindah ke `docs/push/` dan memakai push VPS.
