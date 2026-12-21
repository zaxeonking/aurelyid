# MusicVerse Listen Together — v25 Invitation QR

Basis: `MusicVerse-listen-together-v24-room-cover-no-r2.zip`.

## Perubahan v25
- Menambahkan tombol **Show QR code** pada kartu kode room.
- QR dibuat lokal di Android menggunakan ZXing Core; tidak memakai generator QR online atau layanan eksternal.
- QR berisi tautan HTTPS MusicVerse `/t/<kode>` yang sudah dikenali parser tautan Listen Together pada `MainActivity`.
- Dialog QR menyediakan salin tautan undangan. Tombol salin kode dan bagikan tautan yang sudah ada tetap dipertahankan.
- QR menggunakan kode room, bukan host token. Host token tidak dimasukkan ke QR, tautan, teks share, direktori, atau pesan anggota.
- Private room memakai mekanisme undangan kode yang sama; kode bersifat rahasia/capability dan tidak masuk direktori publik.
- Chat dinonaktifkan secara paksa pada RoomLogic, termasuk untuk room lama yang dipulihkan dari snapshot. Pesan chat/reaksi ditolak `chat_off`; Public Chat tetap Coming Soon; Room Page menampilkan placeholder “Room chat · Coming Soon” (bukan fitur chat aktif).
- Menambahkan tes otomatis untuk memastikan chat tetap nonaktif. Tes belum dijalankan sesuai instruksi untuk menunda seluruh pengujian sampai rangkaian implementasi selesai.

## Audit fitur yang sudah ada pada basis v24 (dipertahankan, bukan dibuat ulang)
- Room members, role host/guest, daftar permintaan join, persetujuan host, kick, transfer host.
- Penutupan room oleh host, grace period host terputus, room expiration, pembersihan room.
- Now Playing, state sequence, sinkronisasi jam, koreksi drift, reconnect, antrean host, saran lagu anggota.
- Validasi protokol, pembatasan laju, host token hash, token host baru saat transfer, validasi Firebase ID token bila dikonfigurasi, accounts-only, daftar blokir.
- Public directory hanya memuat room publik; metadata direktori tidak memuat host token atau daftar anggota.

## Catatan batasan yang belum terverifikasi
- Link HTTPS `/t/<kode>` bergantung pada deployment situs MusicVerse dan Android App Links; source proyek ini hanya memuat parser Android dan dokumentasi integrasi situs, bukan source situs web terpisah.
- Kode room adalah capability undangan. Siapa pun yang memiliki kode dapat mencoba masuk sesuai kebijakan approval/accounts-only room.
- ZXing dependency dan UI QR belum dikompilasi pada Android. Tidak ada build atau test dijalankan pada checkpoint ini sesuai permintaan pemilik.
- Tahap A/B dan seluruh integrasi belum boleh dinyatakan final sebelum tes akhir.

## Urutan berikutnya
1. Lanjut audit/integrasi Tahap C: anggota dan manajemen room.
2. Lanjut audit/integrasi Tahap D: sinkronisasi musik dan antrean.
3. Lanjut audit/integrasi Tahap E: keamanan, reconnect, cleanup, dan kompatibilitas.
4. Pastikan semua UI chat tetap Coming Soon.
5. Baru jalankan seluruh test, Android build, validasi Worker, lalu siapkan ZIP final.
