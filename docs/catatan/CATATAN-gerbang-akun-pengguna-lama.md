# Gerbang akun untuk pengguna lama (20 Des 2026)

Belum dikompilasi dan belum dicoba di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.

- Masalah: halaman "buat akun Guest atau login" hanya ada di onboarding pemasangan baru. Pengguna lama yang belum login
  (dulu boleh tanpa akun) langsung masuk Beranda.
- Sekarang: `WelcomeGate` punya fase `AccountGate`. Muncul bila TIDAK login Google (`isFirebaseSignedIn()`) DAN belum ada profil Guest
  (`guestProfileStore.name == null`). Kalau sudah login atau sudah punya profil Guest, tidak muncul sama sekali.
- Pilihan: "Buat akun guest" (isi nama wajib + foto opsional, memakai `ProfilePage` onboarding, lalu `guestProfileStore.save`) atau
  "Masuk dengan Google" (`accountAuthModel.signIn`; sinkron/cek cadangan jalan otomatis lewat pendengar login di `MusicVerseApp`).
- Dicek di dua jalur pengguna lama: peluncuran biasa (fase Loading) dan habis pembaruan (sesudah Warm).
- Pengguna baru tidak terpengaruh: onboarding sudah membuat Guest atau login sebelum sampai ke sini.
- Berkas: `welcome/AccountGatePage.kt` (baru), `welcome/WelcomeScreen.kt` (fase `AccountGate`), `strings.xml` (+ `values-id`) `gate_*`.
- Catatan: pengguna yang login lalu keluar (tanpa profil Guest) akan melihat halaman ini lagi saat aplikasi dibuka.
