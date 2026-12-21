# Catatan Termux: deploy worker, pasang project, rollback

Ditulis 2026-11-26. Semua perintah tinggal copy-paste satu per satu di Termux.
Jangan pernah menempel token atau key asli ke chat/screenshot. Sensor dulu.

## Persiapan sekali saja
```
termux-setup-storage
pkg install unzip nodejs gh -y
```

## 1. Deploy worker Cloudflare (`dashboard-worker.js`)

1. Simpan `dashboard-worker.js` dari chat ke folder Download.
2. Di Termux:
```
cd ~/mv-worker
ls ~/storage/downloads | grep dashboard
cp ~/storage/downloads/dashboard-worker.js index.js
ls
```
   Kalau nama file ada embel-embel seperti `(1)`, sesuaikan nama di perintah `cp`. Harus ada `index.js` dan `deploy.sh`.
3. Isi token Cloudflare baru (template **Edit Cloudflare Workers**), lalu deploy:
```
export CF_API_TOKEN=TOKEN_BARU
bash deploy.sh
```
4. Saat diminta, isi `B2_KEY_ID` lalu `B2_APP_KEY`. Ketikan tidak kelihatan, itu normal. Harus diisi lagi tiap deploy.
5. Tes. Harus muncul `401` dan `unauthorized`:
```
curl -i https://musicverse-b2-backup.zaxeon5.workers.dev/v1/avatar
```
   Kalau muncul `404 not_found`, berarti masih versi lama: ulangi langkah 2 dan 3.

### Yang dilakukan worker versi ini
- Avatar disimpan sebagai `avatars/{uid}/current` dengan nama unduhan `avatar.jpg/png/gif/webp`.
- Ganti foto: versi lama di B2 dibuang, hanya versi terbaru yang tersisa.
- "Pakai foto Google": semua versi dan penanda `(hidden)` dibuang.
- Hapus akun: semua versi di `backups/{uid}/` dan `avatars/{uid}/` dibuang.
- Kunci aplikasi B2 harus **Read and Write**. Kalau Read-only, hapus versi gagal diam-diam.

## 2. Cek hasil di Backblaze B2

1. Ganti foto profil dua kali. Buka **Browse Files > musicverse-backups > avatars > (uid)**. Harus ada satu baris saja, tanpa `(hidden)`.
2. Tekan "Pakai foto Google". Folder `avatars` harus kosong.
3. Cadangan: Bucket Settings > Lifecycle > **Keep only the last version of the file**.
4. Catatan: `backups/{uid}/latest.json` adalah cadangan data app (bukan foto). Foto ada di folder `avatars`.

## 3. Pasang project Android dari zip

```
unzip -o ~/storage/downloads/musicverse-android-6_1_1-avatar-sync-backup-fix.zip -d /LOKASI/PROJECT/ANDROID
```
Ganti `/LOKASI/PROJECT/ANDROID` dengan folder root project (isinya ada `androidApp/` dan `gradle.properties`). Kalau project ada di GitHub, extract di tempat lain lalu upload isinya ke repo dengan path yang sama, lalu build seperti biasa.

Isi pembaruan zip ini (belum dikompilasi, build dulu):
- Backup foto selalu mengikuti foto lokal, ada penanda "tertunda" kalau unggah/hapus gagal (`CATATAN-foto-profil-cloud.md`).
- Layar "Memuat konfigurasi" saat install baru dan tiap update (`CATATAN-memuat-konfigurasi.md`).
- Downgrade lewat rollback build (`CATATAN-downgrade-versi.md`).

## 4. Downgrade (rollback) versi

Android menolak APK dengan versionCode yang tidak lebih tinggi. Jalan keluarnya: bangun sumber lama dengan versionCode dinaikkan.

1. Masuk ke repo sumber, cari commit/tag versi lama, dan cek build-nya mendukung kode versi dari CI:
```
cd /LOKASI/REPO/SUMBER
git log --oneline | head -20
git show COMMIT_ATAU_TAG:androidApp/build.gradle.kts | grep MV_VERSION_CODE
```
   Kalau `grep` kosong, versi itu belum mendukung rollback otomatis.
2. Login `gh` sekali (`gh auth login`), lalu jalankan rollback:
```
gh workflow run apk.yml -f ref=COMMIT_ATAU_TAG
```
   Opsional: `-f version_name=6.0.2 -f version_code=6010001`. Kalau `version_code` kosong, otomatis kode rilis tertinggi + 1.
3. Pantau dan lihat hasilnya:
```
gh run watch
gh release list --repo zaxeonking/musicverse | head -5
```
4. Pasang APK dari rilis bertag `v<versi>-r<kode>` yang baru. Langsung menimpa versi sekarang, data aman.
5. Sebelum rollback, cadangkan dulu di Pengaturan > Cadangan. Tanda tangan (keystore) harus sama, kalau beda tetap ditolak Android.

## 5. Kalau ada masalah

| Gejala | Penyebab / solusi |
|---|---|
| `curl` tes worker muncul `404 not_found` | Masih worker lama. Ulangi deploy (bagian 1). |
| Deploy gagal soal token | Token Cloudflare salah/kedaluwarsa. Buat baru dari template Edit Cloudflare Workers. |
| B2 masih menampilkan `current (hidden)` atau banyak versi | Worker lama masih jalan, atau kunci B2 Read-only. Deploy ulang dan cek izin kunci. |
| Foto di app tidak ikut berubah di HP lain | Foto cloud tidak menimpa foto lokal yang sudah ada (belum ada rekonsiliasi antar-HP). |
| Rollback ditolak saat dipasang | Tanda tangan beda, atau versionCode tidak lebih tinggi. Cek kode di log CI (`ROLLBACK: ... versionCode`). |
| Layar "Memuat konfigurasi" mau dilihat lagi | Hapus kunci `musicverse:prepared-version:v1` di penyimpanan app. |
