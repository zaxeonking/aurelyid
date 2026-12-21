# Passkey untuk hapus akun (26 Nov 2026)

Hapus akun tidak lagi memunculkan pemilih akun Google bila akun punya passkey: cukup sidik jari / wajah / PIN HP.
Akun tanpa passkey, Worker belum siap, atau passkey tidak ada di HP itu = alur Google lama (tidak berubah).

## Alur
1. **Buat passkey** (Akun > "Buat passkey", sekali saja): login Google baru dulu (Worker menolak bila `auth_time` > 10 menit, supaya orang yang
   hanya memegang HP terbuka tidak bisa mendaftarkan passkey miliknya) -> Worker beri opsi -> sheet sistem -> kunci publik disimpan di B2 `passkeys/{uid}/...`.
2. **Hapus akun**: status passkey -> opsi tanda tangan (`userVerification: required`) -> sidik jari/wajah/PIN -> Worker periksa tanda tangan -> tiket 5 menit.
3. App hapus Firestore (sync, share, profil) -> `DELETE /v1/account` + tiket -> Worker hapus data B2, akun Firebase Auth (service account), lalu passkey.
   Tidak ada yang terhapus sebelum tanda tangan sah. Tiap langkah aman diulang; Auth sudah hilang = `USER_NOT_FOUND` dianggap sukses.

## Yang berubah
- `cloudflare/dashboard-worker.js`: modul passkey (CBOR kecil, ES256, DER -> raw, challenge/tiket HMAC tanpa status) + rute
  `GET /v1/passkey/status`, `POST /v1/passkey/register/options`, `POST /v1/passkey/register`, `POST /v1/passkey/delete/options`,
  `POST /v1/passkey/delete/verify`, `DELETE /v1/account` (header `X-Delete-Ticket`). `/v1/account-data` lama ikut menghapus `passkeys/{uid}/`.
  `verifyFirebaseToken` kini turunan `verifyFirebaseClaims` (butuh `auth_time`, `email`).
- `cloudflare/test-passkey.mjs`: 16 tes (authenticator tiruan, B2/JWKS/Google palsu). Jalankan `node cloudflare/test-passkey.mjs`: LOLOS.
- Android: `firebase/PasskeyClient.kt` (HTTP Worker), `firebase/PasskeyCredentials.kt` (Credential Manager), `AccountAuthModel`
  (`registerPasskey`, `refreshPasskeyStatus`, `deleteAccount` dua jalur, `reauthenticateWithGoogle` diekstrak dari kode lama), `AccountSyncScreen`
  (baris Passkey + teks dialog hapus), `MusicVerseApp` (wiring `passkey = PasskeyClient(BACKUP_API_URL)`), strings en/in.
- `web/public/.well-known/assetlinks.json`: relasi `delegate_permission/common.get_login_creds` ditambahkan (wajib untuk passkey; `handle_all_urls` tetap).

## Yang harus dilakukan pemilik
1. **Service account**: Google Cloud Console > IAM > buat service account di proyek Firebase dengan peran *Firebase Authentication Admin*
   (izin `firebaseauth.users.delete`), buat kunci JSON. Di Worker: Settings > Variables and Secrets > Secret `FIREBASE_SERVICE_ACCOUNT` = isi JSON itu.
2. **Variabel `PASSKEY_ORIGINS`** (pisah koma). Format: `android:apk-key-hash:` + SHA-256 sertifikat penandatangan dalam base64url tanpa `=`.
   Rilis (dari assetlinks): `android:apk-key-hash:CsiLLG3wJBbW1ZUphls5SLKlhRrGxRK2gJzAjjDhUbI`
   Hash lain: `echo "AA:BB:..." | tr -d ':' | xxd -r -p | base64 | tr '+/' '-_' | tr -d '='`.
   **Build debug** punya kunci lain: tambahkan hash debug ke `PASSKEY_ORIGINS` DAN sidik jari debug ke `assetlinks.json` bila ingin menguji dari debug.
3. Opsional: `PASSKEY_RP_ID` (bawaan `musicverseid.vercel.app`), `PASSKEY_SECRET` (bawaan memakai `B2_APP_KEY`).
4. Tempel Worker baru, deploy; deploy ulang web (assetlinks). Google menyimpan assetlinks di cache, perubahan bisa tertunda.
5. Uji di HP (API 28+; minSdk 26 tetap jalan, passkey gagal = jatuh ke Google):
   Akun > Buat passkey (pilih akun Google) -> "Passkey berhasil dibuat" -> Hapus akun -> hanya sheet sidik jari/PIN -> akun, data B2, dan Auth hilang.
   Uji juga: tutup sheet = batal tanpa pesan; hapus passkey dari Pengelola Sandi Google lalu Hapus akun = jatuh ke pemilih akun Google.

## Catatan
- Passkey terikat ke domain `musicverseid.vercel.app`: pindah domain = semua pengguna daftar ulang passkey.
- RP ID dan origin dicek Worker; hanya ES256; `attestation: none`.
- Kode Android belum dikompilasi/diuji di perangkat (tidak ada Gradle/SDK di sini); Worker diuji lewat Node.

## Buat passkey tanpa pemilih akun bila bisa (27 Nov 2026, belum dikompilasi/diuji di HP)
Dulu "Buat passkey" SELALU membuka pemilih akun Google (supaya `auth_time` Worker <= 10 menit). Sekarang `ensureRecentGoogleLogin`:
1. Login Google <= 7 menit lalu (`getIdToken(false).authTimestamp`): langsung ke sheet passkey, tanpa Google sama sekali.
2. Selain itu, login ulang diam-diam: `GetGoogleIdOption` `filterByAuthorizedAccounts(true)` + `autoSelectEnabled(true)`. Satu akun yang
   sudah pernah dipakai di app = dipilih otomatis (hanya kilasan "Masuk sebagai ..." dari sistem), lalu sheet passkey.
3. Gagal (tidak ada akun tersimpan, >1 akun, akun lain / user mismatch, auto-select sedang dijeda sistem setelah logout): pemilih akun seperti dulu.
   Menutup kilasan auto-select = batal tanpa pesan.
- Worker TIDAK diubah (tetap `auth_time` <= 10 menit). Keamanan: pendaftaran passkey wajib sidik jari/wajah/PIN (Worker cek flag UV),
  jadi orang yang hanya memegang HP terbuka tetap butuh kunci layar.
- Batas 7 menit (bukan 10) menyisakan 3 menit untuk sheet passkey + kirim ke Worker.
- Teks petunjuk `account_passkey_hint` (en/in) disesuaikan.
