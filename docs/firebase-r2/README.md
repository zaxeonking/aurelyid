# Firebase + Cloudflare R2 migration

Firebase project yang digunakan adalah **`musicverse-app`**. Lihat [FIREBASE-PROJECT-LOCK.md](./FIREBASE-PROJECT-LOCK.md) untuk project ID, package Android, penempatan JSON, dan checklist Console.

## Android config

- Production: `androidApp/google-services.json`
- Debug/preview: `androidApp/src/debug/google-services.json`

Kedua file berasal dari arsip konfigurasi yang diberikan dan harus tetap menunjuk `musicverse-app`. File JSON terpisah yang menunjuk `musicverse-id` tidak digunakan.

## Pembagian backend

- Firebase Authentication: login Google dan sesi akun.
- Cloud Firestore: data akun dan sinkronisasi aktif.
- Cloudflare R2: backup dan file, melalui Worker terautentikasi.
- Supabase Guest/Share: berbagi playlist tanpa akun, tetap dipertahankan.

## Status migrasi

Worker R2 dan kontrak backup sudah disiapkan. Penempatan konfigurasi Android untuk production/debug sudah dirapikan. Integrasi Firebase Auth + Firestore ke client Android/Web, deployment Worker, dan pengujian end-to-end masih merupakan pekerjaan berikutnya. Supabase Account Auth/Sync sengaja belum dihapus agar login dan sinkronisasi yang sedang berjalan tidak rusak sebelum pengganti Firebase siap.
