# Listen Together — pekerjaan lanjutan dari v21

## Yang benar-benar tersedia di basis v21
- Halaman room sudah memiliki kode room, berbagi tautan/kode, daftar anggota, kontrol host, dan antrean lagu untuk tamu.
- Protokol room sudah mendukung chat room pada tingkat controller/server, tetapi layar RoomPage yang terlihat di video referensi (daftar pesan + kolom kirim) belum terpasang di halaman ini.
- Lobi saat ini masih mengirim `rooms = emptyList()`; Worker hanya menyediakan create, WebSocket room, dan health. Belum ada direktori room publik maupun chat publik.
- Undangan saat ini berbagi tautan/kode; belum ada QR code yang dirender.

## Perubahan dalam paket ini
- Menambahkan `androidApp/src/main/res/values-id/strings.xml` untuk label utama Listen Together dan lobi agar perangkat berbahasa Indonesia tidak lagi menampilkan label Inggris pada area tersebut.

## Pekerjaan server yang masih wajib sebelum daftar room publik dan obrolan publik benar-benar hidup
1. Menambahkan direktori room publik yang punya penyimpanan/TTL dan dibersihkan ketika room tutup atau host hilang.
2. Memperluas pembuatan room dengan metadata publik (judul/visibilitas) dan mengirim heartbeat metadata saat host mengubah lagu/room.
3. Menambahkan endpoint daftar room publik dengan validasi, pembatasan laju, dan tanpa membocorkan host token atau data anggota privat.
4. Menambahkan Durable Object terpisah untuk public chat, autentikasi akun/tamu, batas pesan, moderasi dasar, dan retensi pesan terbatas.
5. Menambahkan klien Android untuk polling/refresh daftar room dan koneksi chat publik, lalu mengikat state ke TogetherLobby.
6. Menambahkan UI chat room, invite sheet dengan QR yang benar-benar mengarah ke deep link MusicVerse, serta menghubungkan tombol invite ke sheet.

## Batas pengerjaan
Perubahan ini belum mengubah Worker produksi dan belum mengklaim endpoint publik tersedia. Setelah kode server selesai, Worker tetap perlu dideploy ke Cloudflare dan URL Worker harus cocok dengan `TOGETHER_API_URL` di build aplikasi. Tidak ada build/test dijalankan.

## Checkpoint v23 — Identitas Room (parsial)
Lihat `CATATAN-listen-together-identitas-room-v23.md`. Nama dan deskripsi room kini mengalir dari Android ke Worker, masuk ke snapshot RoomLogic, dan diteruskan ke public directory. Cover lagu sudah dipisahkan dari cover room. Picker dan penyimpanan cover custom belum dibuat; tahap A belum selesai. Backend tests: 69 lulus. Android build belum dapat dijalankan karena wrapper Gradle tidak ada dalam ZIP dan Gradle tidak tersedia di lingkungan.

> Pembaruan 20 Des 2026: koneksi chat publik di klien Android sudah ada (transport, model, panel di lobi dan room). Lihat `CATATAN-chat-tautan-balasan-publik-v2.md`.
