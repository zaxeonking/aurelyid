# Listen Together — cover Public Rooms

## Perubahan
- Ringkasan room publik sekarang menyertakan cover dari lagu yang sedang diputar host (`track.cover`).
- Durable Object direktori menyimpan kolom `cover`; tabel lama ditingkatkan dengan `ALTER TABLE` yang aman bila kolom sudah ada.
- Direktori hanya menerima URL HTTPS dengan hostname dan tanpa userinfo; URL dibatasi 2048 karakter.
- Endpoint daftar room mengembalikan `cover` bila tersedia.
- Klien Android membaca `cover` dan meneruskannya ke baris room.
- Baris Public Rooms menampilkan gambar cover dengan `RemoteImage`; placeholder blob/inisial tetap menjadi fallback ketika URL kosong atau gambar gagal dimuat.

## Verifikasi
- `cd cloudflare/together && npm test`: 64 tes lulus, 0 gagal.
- Build Kotlin Android belum dapat dijalankan di lingkungan ini: project tidak menyertakan `gradlew` dan executable `gradle` tidak tersedia.
- Worker belum di-deploy ke Cloudflare. Perubahan baru aktif setelah deploy Worker dan build aplikasi Android.
