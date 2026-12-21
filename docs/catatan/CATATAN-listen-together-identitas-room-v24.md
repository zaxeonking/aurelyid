# Listen Together — v24 cover identitas room (tanpa R2)

Basis: `MusicVerse-listen-together-v23-identitas-room-checkpoint.zip`.

## Perubahan
- Form Create Room Android kini menyediakan pemilih gambar dari galeri (`image/*`).
- Gambar didekode dengan subsampling, diperkecil maksimum 720 px, lalu dikompresi JPEG; target 220 KiB dan batas akhir 230.400 byte.
- Cover dikirim bersama request create sebagai Base64; tidak menggunakan Cloudflare R2 atau layanan storage eksternal.
- Batas body create Worker dinaikkan menjadi 320 KiB untuk mengakomodasi gambar terkompresi.
- Worker memvalidasi Base64 dan ukuran cover sebelum membuat room.
- Durable Object menyimpan cover sebagai BLOB pada tabel SQLite `room_cover`, terpisah dari snapshot metadata dan status lagu.
- URL cover room disimpan dalam snapshot metadata dan dipublikasikan pada direktori hanya untuk room publik.
- Endpoint `GET /v1/together/cover?code=...` mengambil cover dari Durable Object; endpoint hanya menerima GET dan kode room valid.
- Kartu room publik memakai URL cover identitas. Cover tidak berasal dari track/lagu yang sedang diputar.
- Room privat tetap tidak dimasukkan ke direktori publik; kode room menjadi capability untuk mengambil cover privat.
- Batas baca response create Android dinaikkan agar tidak memotong response ketika ukuran payload request besar.

## Pengujian
- `cd cloudflare/together && npm test`: 73 tes lulus, 0 gagal.
- Tes baru mencakup persistensi URL cover pada snapshot, pengiriman cover saat create, route cover, validasi Base64, dan batas ukuran.
- Worker belum dijalankan pada runtime Cloudflare sungguhan dan belum dideploy.
- Android build belum dijalankan: proyek ZIP tidak menyertakan `gradlew` dan lingkungan ini tidak menyediakan `gradle`.
- Belum dilakukan uji perangkat nyata/antarperangkat; alur picker Android dan pembacaan BLOB DO masih perlu verifikasi runtime.

## Batasan/keamanan
- Cover JPEG maksimum 230.400 byte; aplikasi melakukan resize/kompresi sebelum upload.
- Upload hanya terjadi sebagai bagian request pembuatan room; belum ada fitur mengganti cover setelah room dibuat.
- Endpoint cover menggunakan kode room sebagai capability. Kode room privat harus diperlakukan sebagai rahasia undangan.
- SQL BLOB tersimpan terpisah dari snapshot agar metadata room tidak membengkak. `deleteAll()` room tetap menghapus tabel cover ketika room ditutup.

## Status Tahap A
- [x] Nama room.
- [x] Deskripsi room.
- [x] Pilih cover galeri.
- [x] Preview visual cover sebelum dibuat.
- [x] Persistensi metadata dan cover pada backend source.
- [x] Cover independen dari lagu.
- [x] Public/private pada alur create tetap dipertahankan.
- [ ] Verifikasi Android build.
- [ ] Uji Worker pada Cloudflare runtime/deploy.
- [ ] Uji antarperangkat untuk memastikan cover terlihat dari klien lain.
- [ ] Uji private room end-to-end.

Tahap A belum boleh dinyatakan final sampai tiga verifikasi runtime di atas selesai.

## Berikutnya
1. Jalankan Android build pada lingkungan pengguna (Code on the Go/Termux atau Codespaces).
2. Jalankan Worker lokal/deploy staging dan tes create room dengan gambar.
3. Verifikasi cover room publik dan privat dari perangkat kedua.
4. Setelah lulus, lanjut Tahap B (QR Code dan Invitation) sesuai urutan proyek.
