# Firebase project lock — Aurely

Project yang dipakai untuk seluruh integrasi akun Aurely adalah **`aurely-id`**.

## Identitas project

- Project ID: `aurely-id`
- Project number: `841689535787`
- Auth domain: `aurely-id.firebaseapp.com`
- Web app ID: `1:841689535787:web:33c2224c0cf4dd4bc1a16e`
- Android production package: `id.my.aurely.app`
- Android debug/preview package: `id.my.aurely.app.dev`

## File konfigurasi Android

- `androidApp/google-services.json` — production (`id.my.aurely.app`)
- `androidApp/src/debug/google-services.json` — debug (`id.my.aurely.app.dev`)

Keduanya berasal dari arsip konfigurasi `aurely google .zip` dan harus memiliki `project_id` = `aurely-id`.

Jangan menggunakan file JSON terpisah yang menunjuk `aurely-id`. Jangan mencampur API key, OAuth client, app ID, atau konfigurasi dari project tersebut.

## Komponen backend

- Firebase Authentication: Google Sign-In dan sesi akun.
- Cloud Firestore: profil dan sinkronisasi data akun.
- Cloudflare R2: backup/file, diakses melalui Cloudflare Worker yang memverifikasi Firebase ID token.
- Supabase Guest/Share: tetap dipakai untuk berbagi playlist tanpa akun.

Supabase Account Auth/Sync belum boleh dihapus sebelum implementasi Firebase Auth + Firestore selesai dan lolos pengujian Android serta Web.

## Checklist Console

1. Pastikan provider Google aktif di Firebase Authentication project `aurely-id`.
2. Pastikan OAuth Android untuk kedua package memakai SHA-1/SHA-256 sertifikat yang sesuai (debug dan release).
3. Pastikan domain web Aurely yang benar, `aurely.my.id`, ditambahkan ke Authorized domains.
4. Buat database Firestore pada project `aurely-id` dan terapkan rules yang membatasi dokumen berdasarkan `request.auth.uid`.
5. Deploy Cloudflare Worker R2 dengan `FIREBASE_PROJECT_ID=aurely-id`; bucket R2 dan secret Worker dikonfigurasi di Cloudflare, bukan di APK.

Catatan: file konfigurasi klien Firebase bukan kredensial Admin. Jangan pernah memasukkan service-account JSON atau Admin SDK private key ke Android/Web.
