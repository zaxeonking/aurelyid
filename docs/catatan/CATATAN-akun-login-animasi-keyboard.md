# Catatan: animasi halaman login & akun + ganti nama langsung keyboard (26 Nov 2026)

Belum dikompilasi dan belum dilihat di perangkat. Jalankan `./gradlew :androidApp:assembleDebug`.

## Layar masuk (`AccountGoogleLoginScreen.kt`)
- Bumi naik 80 dp dari bawah + memudar masuk (900 ms) saat layar dibuka.
- Logo muncul "pop" (`mvPopIn(0.7f)`), lalu melayang naik-turun 8 dp dan cincin aksennya berdenyut (2,6 s bolak-balik).
- Judul, subjudul, tombol Google, teks izin, teks syarat, "Jelajahi tanpa akun" masuk bergantian (`mvIn(1..6)`).
- Isi tombol Google (G + teks <-> spinner "Menghubungkan") berganti memudar (`AnimatedContent`).
- Kurangi gerakan: semua diam (Bumi langsung tampil, logo tidak melayang).

## Halaman Akun (`AccountScreen.kt`)
- Login -> profil (dan keluar -> login) berganti memudar 320 ms (`Crossfade` pada `session == null`), bukan potong mendadak.
- Foto profil pop-in, nama/email/tombol foto/kartu username/Sign out/passkey/Remove account masuk bergantian (`mvIn(1..7)`).
- Kartu username: mode lihat <-> ganti berganti memudar + skala 0,96 -> 1, tinggi kartu ikut beranimasi (`animateContentSize`).
- Tombol kapsul: teks <-> spinner berganti memudar; tombol Simpan menampilkan spinner saat menyimpan.

## Ganti username
- Ketuk "Ganti" -> kolom langsung fokus dan keyboard muncul otomatis (`FocusRequester` + `keyboard.show()`), kursor di akhir nama.
- Kolom isi halaman pakai `imePadding()` dan kartu username memakai `BringIntoViewRequester`: tiap tinggi keyboard berubah selama
  mengedit, kartu digulir supaya tepat di atas keyboard (aplikasi edge-to-edge, jadi `adjustResize` saja tidak cukup).
- Keyboard: huruf besar tiap kata, tombol "Selesai" = Simpan. Simpan/Batal menutup keyboard.
- Nama besar di atas baru berubah setelah tersimpan (dulu ikut berubah tiap ketikan).

**Perlu dicek di HP:** bila bilah bawah aplikasi (dock/mini player) ikut naik bersama keyboard dan menutupi kartu, tambahkan
tinggi dock ke jarak `bringIntoView` (mis. `Rect` dengan bawah + tinggi dock).
